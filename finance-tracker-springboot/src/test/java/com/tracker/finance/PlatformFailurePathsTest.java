package com.tracker.finance;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class PlatformFailurePathsTest {
    @Test void essentialHandlersAreClaimedBeforeDigestWhenBothLightSlotsAreBusy()throws Exception{
        JobStore store=mock(JobStore.class);CountDownLatch release=new CountDownLatch(1);CountDownLatch started=new CountDownLatch(2);
        java.util.function.BiFunction<String,Integer,JobHandler> handler=(type,priority)->new JobHandler(){
            public String type(){return type;}public JobStore.Weight weight(){return JobStore.Weight.LIGHT;}public int priority(){return priority;}
            public void handle(UUID id,JobStore.Lease lease)throws Exception{started.countDown();release.await();}
        };
        when(store.claim(anyString())).thenAnswer(a->Optional.of(new JobStore.Lease(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1)));
        try(var runner=new JobRunner(store,List.of(handler.apply("NOTIFICATION_DIGEST",100),handler.apply("IDENTITY_MAIL",-100),handler.apply("INVITATION_MAIL",-100)),new SimpleMeterRegistry())){
            runner.tick();assertThat(started.await(5,TimeUnit.SECONDS)).isTrue();verify(store).claim("IDENTITY_MAIL");verify(store).claim("INVITATION_MAIL");verify(store,never()).claim("NOTIFICATION_DIGEST");release.countDown();
        }finally{release.countDown();}
    }
    @Test void mailMessagesRejectHeaderInjectionAndUnboundedContent() {
        UUID id=UUID.randomUUID();
        for(Object[] invalid:new Object[][]{
                {null,"fixture@example.invalid","Synthetic","text"},
                {id,null,"Synthetic","text"},{id,"not-an-address","Synthetic","text"},
                {id,"x".repeat(255)+"@example.invalid","Synthetic","text"},
                {id,"fixture@example.invalid",null,"text"},{id,"fixture@example.invalid"," ","text"},
                {id,"fixture@example.invalid","x".repeat(201),"text"},
                {id,"fixture@example.invalid","header\rinjection","text"},{id,"fixture@example.invalid","header\ninjection","text"},
                {id,"fixture@example.invalid","Synthetic",null},{id,"fixture@example.invalid","Synthetic","x".repeat(32001)}})
            assertThatThrownBy(()->new EmailSender.Message((UUID)invalid[0],(String)invalid[1],(String)invalid[2],(String)invalid[3],true)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new EmailSender.Message(id,"fixture@example.invalid","private subject","private body",true).toString()).doesNotContain("private","fixture");
    }
    @Test void retriesFollowTheDocumentedBoundedBackoffPolicy() {
        int[] minutes={1,5,15,60};
        for(int attempt=1;attempt<=4;attempt++) assertThat(JdbcJobStore.retryDelay(attempt).toSeconds()).isBetween(minutes[attempt-1]*60L,minutes[attempt-1]*60L+15);
    }
    @Test void zeroSignedAmountsAndDatabasePrecisionHaveExplicitBoundaries() {
        assertThat(Money.parse("0").input(true,false).decimal()).isEqualTo("0.00");
        assertThat(Money.parse("1.20").negate().decimal()).isEqualTo("-1.20");
        assertThatThrownBy(()->Money.parse(null)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->new Money(new BigDecimal("100000000000000000.00"))).isInstanceOf(PlatformException.class);
    }
    @Test void keyRotationNeverSilentlyFallsBackAndCorruptHeadersAreRejected() {
        assertThatThrownBy(()->new ObjectCipher("v1",Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new ObjectCipher("v1",Map.of("v1",new byte[16]))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new ObjectCipher("bad/key",Map.of("bad/key",new byte[32]))).isInstanceOf(IllegalArgumentException.class);
        ObjectCipher cipher=new ObjectCipher("v1",Map.of("v1",new byte[32]));
        byte[] envelope=cipher.encrypt("v1","owner",new byte[10]);
        assertThatThrownBy(()->cipher.decrypt("removed-version","owner",envelope)).isInstanceOf(PlatformException.class);
        envelope[0]^=1;assertThatThrownBy(()->cipher.decrypt("v1","owner",envelope)).isInstanceOf(PlatformException.class);
    }
    private JobHandler handler(java.util.function.Consumer<UUID> body) {
        return new JobHandler() {
            public String type(){return "TEST";} public JobStore.Weight weight(){return JobStore.Weight.LIGHT;}
            public void handle(UUID reference,JobStore.Lease lease){body.accept(reference);}
        };
    }
    @Test void workersDistinguishPermanentRetryableAndUncertainFailures() throws Exception {
        for(int status:new int[]{400,429,503,0}) {
            JobStore store=mock(JobStore.class);var lease=new JobStore.Lease(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1);
            when(store.claim("TEST")).thenReturn(Optional.of(lease));CountDownLatch failed=new CountDownLatch(1);
            doAnswer(call->{failed.countDown();return true;}).when(store).fail(any(),anyBoolean(),anyString());
            var metrics=new SimpleMeterRegistry();
            try(JobRunner runner=new JobRunner(store,List.of(handler(id->{if(status==0)throw new IllegalStateException("private provider body");throw new PlatformException(status,"SAFE_CODE","safe guidance");})),metrics)) {
                runner.tick();assertThat(failed.await(5,TimeUnit.SECONDS)).isTrue();
                verify(store).fail(eq(lease),eq(status!=400),eq(status==400?"HANDLER_REJECTED":"HANDLER_UNAVAILABLE"));
                verify(store,never()).complete(any());
            }
        }
    }
    @Test void unavailableDispatchAndLostFailureAcknowledgementRemainRecoverable() throws Exception {
        JobStore store=mock(JobStore.class);var metrics=new SimpleMeterRegistry();
        when(store.dispatchOutbox(anyMap())).thenThrow(new IllegalStateException());
        try(JobRunner runner=new JobRunner(store,List.of(handler(id->{})),metrics)) {
            runner.tick();verify(store,never()).claim(anyString());assertThat(metrics.counter("platform.dispatch.failures").count()).isEqualTo(1);
        }
        reset(store);when(store.claim("TEST")).thenThrow(new IllegalStateException());
        try(JobRunner runner=new JobRunner(store,List.of(handler(id->{})),metrics)){runner.tick();}
        reset(store);var lease=new JobStore.Lease(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1);
        when(store.claim("TEST")).thenReturn(Optional.of(lease));when(store.complete(lease)).thenThrow(new IllegalStateException());
        CountDownLatch attempted=new CountDownLatch(1);doAnswer(call->{attempted.countDown();throw new IllegalStateException();}).when(store).fail(any(),anyBoolean(),anyString());
        try(JobRunner runner=new JobRunner(store,List.of(handler(id->{})),metrics)){runner.tick();assertThat(attempted.await(5,TimeUnit.SECONDS)).isTrue();}
        // The store never acknowledged completion; a real PostgreSQL lease will expire and be reclaimed.
        verify(store).fail(lease,true,"HANDLER_UNAVAILABLE");
    }
    @Test void duplicateHandlersAreRejectedAndClosedRunnersCannotClaim() {
        JobStore store=mock(JobStore.class);JobHandler handler=handler(id->{});
        assertThatThrownBy(()->new JobRunner(store,List.of(handler,handler),new SimpleMeterRegistry())).isInstanceOf(IllegalArgumentException.class);
        JobRunner runner=new JobRunner(store,List.of(),new SimpleMeterRegistry());runner.close();runner.tick();verifyNoInteractions(store);
    }
    @Test void mailQuotasValidateConfigurationAndOptionalMailCanBeDisabled() {
        RateLimiter rates=mock(RateLimiter.class);EmailSender transport=mock(EmailSender.class);
        for(int[] caps:new int[][]{{0,0},{10001,40},{90,-1},{90,90}})
            assertThatThrownBy(()->new QuotaEmailSender(transport,rates,caps[0],caps[1])).isInstanceOf(IllegalArgumentException.class);
        EmailSender sender=new QuotaEmailSender(transport,rates,90,0);
        var message=new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic","Synthetic",false);
        assertThatThrownBy(()->sender.send(message)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("MAIL_QUOTA"));
        verifyNoInteractions(transport,rates);
    }
    @Test void smtpExceptionsCannotExposeRecipientOrProviderResponse() {
        JavaMailSender transport=mock(JavaMailSender.class);
        doThrow(new MailSendException("private provider body")).when(transport).send(any(org.springframework.mail.SimpleMailMessage.class));
        EmailSender sender=new SmtpEmailSender(transport,"local@example.invalid");
        assertThatThrownBy(()->sender.send(new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic","Synthetic",true)))
                .isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.getMessage()).doesNotContain("private provider body"));
    }
    @Test void resendRejectsInvalidAcknowledgementsAndClassifiesProviderStatusSafely() {
        for(int status:new int[]{200,401,429}) {
            var builder=RestClient.builder().baseUrl("http://localhost");var server=MockRestServiceServer.bindTo(builder).build();
            server.expect(requestTo("http://localhost/emails")).andRespond(withStatus(HttpStatusCode.valueOf(status)).contentType(MediaType.APPLICATION_JSON).body(status==200?"{\"id\":\"invalid/id\"}":"private details"));
            EmailSender sender=new ResendEmailSender(builder.build(),"local@example.invalid");
            assertThatThrownBy(()->sender.send(new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic","Synthetic",true)))
                    .isInstanceOfSatisfying(PlatformException.class,e->{assertThat(e.code()).isEqualTo(status==200?"MAIL_UNCERTAIN":status==401?"MAIL_REJECTED":"MAIL_RATE_LIMITED");assertThat(e.getMessage()).doesNotContain("private details");});
            server.verify();
        }
    }
}
