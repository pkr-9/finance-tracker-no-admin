package com.tracker.finance;
import com.tracker.finance.modules.platform.application.EmailSender;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.shared.errors.PlatformException;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class ProviderIT {
    @Container static final GenericContainer<?> MAIL=new GenericContainer<>("axllent/mailpit@sha256:030f06031ce5c60913ac9363da1ab0d4be6fd2a78147dd0e1ca0fcac665d6b34").withExposedPorts(1025,8025);
    @Container static final GenericContainer<?> S3=new GenericContainer<>("adobe/s3mock@sha256:cd49108c0094bc3f420b24bff354073032a9ec1a6f4cc89f8e8f483a308cf99e")
            .withEnv("initialBuckets","synthetic").withExposedPorts(9090).withStartupTimeout(Duration.ofMinutes(2));
    @Test void smtpIsCapturedLocallyWithoutSendingToRealRecipients() throws Exception {
        JavaMailSenderImpl client=new JavaMailSenderImpl();client.setHost(MAIL.getHost());client.setPort(MAIL.getMappedPort(1025));
        client.getJavaMailProperties().put("mail.smtp.connectiontimeout","3000");client.getJavaMailProperties().put("mail.smtp.timeout","10000");client.getJavaMailProperties().put("mail.smtp.writetimeout","10000");
        EmailSender sender=new SmtpEmailSender(client,"local@example.invalid");
        sender.send(new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic provider test","Only fictional content",true));
        HttpResponse<String> response=HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://"+MAIL.getHost()+":"+MAIL.getMappedPort(8025)+"/api/v1/messages")).timeout(Duration.ofSeconds(5)).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200); assertThat(response.body()).contains("Synthetic provider test");
    }
    @Test void s3StoresOnlyCiphertextAndSupportsBoundedReadAndDeletion() {
        try(S3Client client=S3Client.builder().endpointOverride(URI.create("http://"+S3.getHost()+":"+S3.getMappedPort(9090))).region(Region.US_EAST_1).forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("synthetic","synthetic")))
                .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(3)).socketTimeout(Duration.ofSeconds(10)))
                .overrideConfiguration(c->c.apiCallTimeout(Duration.ofSeconds(15))).build()) {
            BlobTransport transport=new S3BlobTransport(client,"synthetic");
            ObjectCipher cipher=new ObjectCipher("v1",Map.of("v1",new byte[32])); String key="temporary/"+UUID.randomUUID();
            byte[] encrypted=cipher.encrypt("v1","synthetic-owner/object/EXPORT/expiry","synthetic private content".getBytes());
            transport.put(key,encrypted); byte[] stored=transport.get(key,1024); assertThat(stored).isEqualTo(encrypted);
            assertThat(new String(stored)).doesNotContain("synthetic private content");
            assertThat(new String(cipher.decrypt("v1","synthetic-owner/object/EXPORT/expiry",stored))).isEqualTo("synthetic private content");
            assertThatThrownBy(()->transport.get(key,1)).isInstanceOf(PlatformException.class);
            transport.delete(key);transport.delete(key);
            assertThatThrownBy(()->transport.get(key,1024)).isInstanceOf(PlatformException.class);
        }
    }
    @Test void resendUsesStableIdempotencyHeaderAndHidesProviderErrorsWithoutAutomaticRetries() throws Exception {
        var server=com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        AtomicInteger calls=new AtomicInteger(); List<String> keys=new ArrayList<>();
        server.createContext("/emails",exchange->{
            keys.add(exchange.getRequestHeaders().getFirst("Idempotency-Key")); exchange.getRequestBody().readAllBytes();
            int call=calls.incrementAndGet();byte[] body=(call==1?"{\"id\":\"synthetic-provider-id\"}":"{\"error\":\"private provider credentials\"}").getBytes();
            exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(call==1?200:503,body.length); exchange.getResponseBody().write(body);exchange.close();
        });server.start();
        try {
            var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());factory.setReadTimeout(Duration.ofSeconds(2));
            EmailSender sender=new ResendEmailSender(RestClient.builder().baseUrl("http://127.0.0.1:"+server.getAddress().getPort()).requestFactory(factory).build(),"local@example.invalid");
            var message=new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic","Synthetic",true);
            assertThat(sender.send(message)).isEqualTo("synthetic-provider-id");
            assertThatThrownBy(()->sender.send(message)).isInstanceOfSatisfying(PlatformException.class,e->{assertThat(e.code()).isEqualTo("MAIL_UNCERTAIN");assertThat(e.getMessage()).doesNotContain("credentials");});
            assertThat(calls).hasValue(2);assertThat(keys).containsExactly(message.deliveryId().toString(),message.deliveryId().toString());
        } finally {server.stop(0);}
    }
}
