package com.tracker.finance;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.shared.errors.*;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true"})
@AutoConfigureMockMvc @Testcontainers @Import(PlatformIT.ProbeController.class)
class PlatformIT {
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b")
            .withDatabaseName("synthetic_platform").withUsername("synthetic").withPassword("synthetic");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",DATABASE::getJdbcUrl); registry.add("spring.datasource.username",DATABASE::getUsername); registry.add("spring.datasource.password",DATABASE::getPassword);
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    @Autowired CommandExecutor commands;
    @Autowired OutboxWriter outbox;
    @Autowired AuditWriter audit;
    @Autowired JobStore jobs;
    @Autowired MockMvc mvc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.tracker.finance.modules.identity.application.IdentityService identity;
    private UUID actorFixture() {
        UUID id=UUID.randomUUID();
        jdbc.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,status,email_verified_at) values (?,?,?,?,?,current_timestamp,'ACTIVE',current_timestamp)",id,id+"@example.invalid",id.toString(),"Platform fixture","unusable");
        return id;
    }
    @BeforeEach void reset() {
        jdbc.execute("truncate command_receipts,outbox_events,jobs,rate_limit_windows,platform_audit,private_objects");
        jdbc.execute("create table if not exists test_effects(id uuid primary key)"); jdbc.execute("truncate test_effects");
    }
    private CommandExecutor.Intent intent() {
        return new CommandExecutor.Intent(actorFixture(),UUID.randomUUID(),"CREATE_TEST",null,CommandExecutor.fingerprint("POST","/test","synthetic".getBytes()));
    }
    private ResourceReference effect(UUID id) { jdbc.update("insert into test_effects values (?)",id); return new ResourceReference("TEST",id); }
    private int count(String trustedTable) { return jdbc.queryForObject("select count(*) from "+trustedTable,Integer.class); }
    @Test void migrationsStartOnEmptyDatabaseAndValidateOnRestart() {
        Flyway flyway=Flyway.configure().dataSource(DATABASE.getJdbcUrl(),DATABASE.getUsername(),DATABASE.getPassword()).load();
        flyway.validate(); assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(flyway.info().current().getVersion().toString()).isEqualTo("21");
    }
    @Test void unknownExistingSchemaIsNeverAutomaticallyAdopted() {
        jdbc.execute("create schema unknown_legacy"); jdbc.execute("create table unknown_legacy.unreviewed(id integer)");
        Flyway unknown=Flyway.configure().dataSource(DATABASE.getJdbcUrl(),DATABASE.getUsername(),DATABASE.getPassword()).schemas("unknown_legacy").baselineOnMigrate(false).load();
        assertThatThrownBy(unknown::migrate).isInstanceOf(org.flywaydb.core.api.FlywayException.class);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema='unknown_legacy'",Integer.class)).isEqualTo(1);
    }
    @Test void concurrentRetriesCommitOnlyOneEffectAndAlwaysAuthorize() throws Exception {
        CommandExecutor.Intent intent=intent(); UUID id=UUID.randomUUID(); AtomicInteger authorizations=new AtomicInteger();
        try(ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<CommandExecutor.Result>> results=new ArrayList<>();
            for(int i=0;i<10;i++) results.add(pool.submit(()->commands.execute(intent,authorizations::incrementAndGet,()->effect(id))));
            int originals=0;
            for(var future:results) { var result=future.get(20,TimeUnit.SECONDS); assertThat(result.resource().id()).isEqualTo(id); if(!result.replay()) originals++; }
            assertThat(originals).isEqualTo(1);
        }
        assertThat(authorizations).hasValue(10); assertThat(count("test_effects")).isEqualTo(1); assertThat(count("command_receipts")).isEqualTo(1);
    }
    @Test void changedIntentConflictsAndRevokedAccessCannotReplay() {
        var intent=intent(); commands.execute(intent,()->{},()->effect(UUID.randomUUID()));
        var altered=new CommandExecutor.Intent(intent.actor(),intent.key(),intent.operation(),null,CommandExecutor.fingerprint("POST","/test","changed".getBytes()));
        assertThatThrownBy(()->commands.execute(altered,()->{},()->effect(UUID.randomUUID()))).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
        assertThatThrownBy(()->commands.execute(intent,()->{throw new PlatformException(403,"ACTION_FORBIDDEN","Access changed.");},()->effect(UUID.randomUUID()))).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(403));
        assertThat(count("test_effects")).isEqualTo(1);
    }
    @Test void commandScopeCannotChangeAndCommandsCannotNestTransactions() {
        var original=intent();commands.execute(original,()->{},()->effect(UUID.randomUUID()));
        for(var changed:List.of(new CommandExecutor.Intent(original.actor(),original.key(),"OTHER",null,original.digest()),
                new CommandExecutor.Intent(original.actor(),original.key(),original.operation(),UUID.randomUUID(),original.digest())))
            assertThatThrownBy(()->commands.execute(changed,()->{},()->effect(UUID.randomUUID()))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->new TransactionTemplate(manager).executeWithoutResult(s->commands.execute(intent(),()->{},()->effect(UUID.randomUUID())))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->new CommandExecutor.Intent(UUID.randomUUID(),UUID.randomUUID(),"TEST",null,"not-a-digest")).isInstanceOf(IllegalArgumentException.class);
        assertThat(count("test_effects")).isEqualTo(1);
    }
    @Test void realDatabaseDeadlockRetriesOnlyTheAtomicCommandBoundary() throws Exception {
        jdbc.execute("create table if not exists test_locks(id integer primary key)");
        jdbc.execute("insert into test_locks values (1),(2) on conflict do nothing");
        CountDownLatch firstLocks=new CountDownLatch(2);AtomicInteger calls=new AtomicInteger();
        try(ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures=new ArrayList<>();
            for(int first=1;first<=2;first++) {
                int a=first,b=3-first;var intent=intent();AtomicInteger attempts=new AtomicInteger();
                futures.add(pool.submit(()->commands.execute(intent,()->{},()->{
                    calls.incrementAndGet();int attempt=attempts.incrementAndGet();
                    jdbc.queryForList("select id from test_locks where id=? for update",a);
                    if(attempt==1) {firstLocks.countDown();try{if(!firstLocks.await(10,TimeUnit.SECONDS)) throw new AssertionError("concurrent lock not reached");}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException();}}
                    jdbc.queryForList("select id from test_locks where id=? for update",b);
                    return effect(UUID.randomUUID());
                })));
            }
            for(var future:futures) future.get(20,TimeUnit.SECONDS);
        }
        assertThat(calls).hasValue(3);assertThat(count("test_effects")).isEqualTo(2);assertThat(count("command_receipts")).isEqualTo(2);
    }
    @Test void crashBeforeCommitRollsBackReceiptEffectOutboxAndAuditThenRetryWorks() {
        var intent=intent(); UUID id=UUID.randomUUID();
        assertThatThrownBy(()->commands.execute(intent,()->{},()->{
            var result=effect(id); outbox.append("TEST_EVENT",id,1,id); audit.append(intent.actor(),"CREATED",result,UUID.randomUUID());
            throw new IllegalStateException("simulated process failure before commit");
        })).isInstanceOf(IllegalStateException.class);
        for(String table:List.of("test_effects","command_receipts","outbox_events","platform_audit")) assertThat(count(table)).isZero();
        commands.execute(intent,()->{},()->{var result=effect(id);outbox.append("TEST_EVENT",id,1,id);return result;});
        assertThat(count("test_effects")).isEqualTo(1); assertThat(count("outbox_events")).isEqualTo(1);
    }
    @Test void lostResponseReplaysAcrossExecutorInstancesWithoutRecreatingDeletedEffect() {
        var intent=intent(); var resource=commands.execute(intent,()->{},()->effect(UUID.randomUUID())).resource();
        jdbc.update("delete from test_effects where id=?",resource.id());
        var restarted=new com.tracker.finance.modules.platform.infrastructure.JdbcCommandExecutor(jdbc,manager);
        assertThat(restarted.execute(intent,()->{},()->{throw new AssertionError("must not recreate");}).resource()).isEqualTo(resource);
        assertThat(count("test_effects")).isZero(); // Resource resolver returns authorized 410; minimal receipt remains.
    }
    @Test void outboxDispatchIsAtomicAndDeduplicated() {
        UUID id=UUID.randomUUID(); new TransactionTemplate(manager).executeWithoutResult(s->outbox.append("TEST_EVENT",id,1,id));
        assertThat(jobs.dispatchOutbox(Map.of())).isZero();
        assertThat(jobs.dispatchOutbox(Map.of("TEST_EVENT",JobStore.Weight.LIGHT))).isEqualTo(1);
        assertThat(jobs.dispatchOutbox(Map.of("TEST_EVENT",JobStore.Weight.LIGHT))).isZero();
        assertThat(count("jobs")).isEqualTo(1);
        assertThatThrownBy(()->outbox.append("TEST_EVENT",id,2,id)).isInstanceOf(IllegalStateException.class);
    }
    @Test void onlyDispatchableEventsAgeTheQueueAndReadingMetricsPreservesFutureEvents() {
        var metrics = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        try {
            new PlatformMaintenance(null, null, jdbc, metrics, Set.of("TEST_EVENT"));
            new TransactionTemplate(manager).executeWithoutResult(s -> {
                for (String type : List.of("LEDGER_POSTED", "TEST_EVENT")) {
                    UUID id = UUID.randomUUID();
                    outbox.append(type, id, 1, id);
                }
            });
            jdbc.update("update outbox_events set created_at=clock_timestamp()-interval '10 minutes'");
            var oldest = metrics.get("platform.outbox.oldest.seconds").gauge();
            var retained = metrics.get("platform.outbox.unrouted").gauge();
            assertThat(oldest.value()).isGreaterThan(300);
            assertThat(retained.value()).isEqualTo(1);
            assertThat(jobs.dispatchOutbox(Map.of("TEST_EVENT", JobStore.Weight.LIGHT))).isOne();
            assertThat(oldest.value()).isZero();
            assertThat(retained.value()).isEqualTo(1);
            assertThat(jobs.dispatchOutbox(Map.of("LEDGER_POSTED", JobStore.Weight.LIGHT))).isOne();
            assertThat(retained.value()).isZero();
        } finally {
            metrics.close();
        }
    }
    private void enqueue() { new TransactionTemplate(manager).executeWithoutResult(s->jobs.enqueue("TEST_JOB",JobStore.Weight.LIGHT,UUID.randomUUID(),UUID.randomUUID())); }
    @Test void expiredLeaseIsReclaimedAndStaleWorkerCannotCommitOrRenew() {
        enqueue(); var first=jobs.claim("TEST_JOB").orElseThrow(); assertThat(jobs.claim("TEST_JOB")).isEmpty();
        jdbc.update("update jobs set lease_expires_at=clock_timestamp()-interval '1 second' where id=?",first.id());
        var next=jobs.claim("TEST_JOB").orElseThrow(); assertThat(next.token()).isNotEqualTo(first.token());
        assertThat(jobs.renew(first)).isFalse(); assertThat(jobs.complete(first)).isFalse();
        assertThatThrownBy(()->new TransactionTemplate(manager).executeWithoutResult(s->jobs.requireOwned(first))).isInstanceOf(PlatformException.class);
        assertThat(jobs.renew(next)).isTrue(); assertThat(jobs.complete(next)).isTrue();
    }
    @Test void transientFailureBacksOffAndFiveCrashesBecomeReviewableFailure() {
        enqueue(); var first=jobs.claim("TEST_JOB").orElseThrow(); assertThat(jobs.fail(first,true,"PROVIDER_TIMEOUT")).isTrue();
        assertThat(jobs.claim("TEST_JOB")).isEmpty();
        for(int attempt=2;attempt<=5;attempt++) {
            jdbc.update("update jobs set available_at=clock_timestamp()-interval '1 second',lease_expires_at=case when state='RUNNING' then clock_timestamp()-interval '1 second' else null end");
            assertThat(jobs.claim("TEST_JOB").orElseThrow().attempt()).isEqualTo(attempt);
        }
        jdbc.update("update jobs set lease_expires_at=clock_timestamp()-interval '1 second'"); assertThat(jobs.claim("TEST_JOB")).isEmpty();
        assertThat(jobs.failures(10)).hasSize(1); assertThat(jobs.failures(10).getFirst().errorCode()).isEqualTo("LEASE_EXHAUSTED");
    }
    @Test void permanentJobFailureDoesNotRetry() {
        enqueue(); jobs.fail(jobs.claim("TEST_JOB").orElseThrow(),false,"AUTHORIZATION_REVOKED"); assertThat(jobs.claim("TEST_JOB")).isEmpty();
        assertThat(jobs.failures(10).getFirst().attempts()).isEqualTo(1);
    }
    @Test void workerPoolAllowsOnlyOneHeavyAndTwoLightJobs() throws Exception {
        new TransactionTemplate(manager).executeWithoutResult(s->{
            for(int i=0;i<4;i++) jobs.enqueue("LIGHT_TEST",JobStore.Weight.LIGHT,UUID.randomUUID(),UUID.randomUUID());
            for(int i=0;i<2;i++) jobs.enqueue("HEAVY_TEST",JobStore.Weight.HEAVY,UUID.randomUUID(),UUID.randomUUID());
        });
        CountDownLatch started=new CountDownLatch(3),release=new CountDownLatch(1),finished=new CountDownLatch(3);
        List<JobHandler> handlers=new ArrayList<>();
        for(JobStore.Weight weight:JobStore.Weight.values()) handlers.add(new JobHandler(){
            public String type(){return weight.name()+"_TEST";} public JobStore.Weight weight(){return weight;}
            public void handle(UUID reference,JobStore.Lease lease) throws Exception {started.countDown();try{release.await(10,TimeUnit.SECONDS);}finally{finished.countDown();}}
        });
        try(JobRunner runner=new JobRunner(jobs,handlers,new io.micrometer.core.instrument.simple.SimpleMeterRegistry())) {
            runner.tick();runner.tick();assertThat(started.await(5,TimeUnit.SECONDS)).isTrue();runner.tick();
            assertThat(jdbc.queryForObject("select count(*) from jobs where state='RUNNING' and weight='HEAVY'",Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from jobs where state='RUNNING' and weight='LIGHT'",Integer.class)).isEqualTo(2);
            release.countDown();assertThat(finished.await(5,TimeUnit.SECONDS)).isTrue();
        } finally {release.countDown();}
    }
    @Test void durableRateCounterIsAtomicPseudonymousAndExpires() throws Exception {
        Clock now=Clock.fixed(Instant.parse("2024-02-29T12:00:01Z"),ZoneOffset.UTC);
        RateLimiter limiter=new com.tracker.finance.modules.platform.infrastructure.JdbcRateLimiter(jdbc,now,new byte[32]); AtomicInteger allowed=new AtomicInteger();
        try(ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> results=new ArrayList<>();
            for(int i=0;i<12;i++) results.add(pool.submit(()->{if(limiter.acquire("LOGIN","private@example.invalid",3,Duration.ofMinutes(15)).allowed()) allowed.incrementAndGet();}));
            for(var future:results) future.get(10,TimeUnit.SECONDS);
        }
        assertThat(allowed).hasValue(3);
        assertThat(jdbc.queryForObject("select scope_digest from rate_limit_windows",String.class)).matches("[a-f0-9]{64}");
        assertThat(new com.tracker.finance.modules.platform.infrastructure.JdbcRateLimiter(jdbc,Clock.offset(now,Duration.ofMinutes(16)),new byte[32]).expire(100)).isEqualTo(1);
    }
    @Test void failedEmailDoesNotUndoBusinessCommitAndQuotaReservesEssentialCapacity() {
        commands.execute(intent(),()->{},()->effect(UUID.randomUUID())); AtomicInteger attempts=new AtomicInteger();
        EmailSender sender=new QuotaEmailSender(message->{attempts.incrementAndGet();throw PlatformException.unavailable("MAIL_UNCERTAIN");},new com.tracker.finance.modules.platform.infrastructure.JdbcRateLimiter(jdbc,Clock.systemUTC(),new byte[32]),3,1);
        for(boolean essential:new boolean[]{false,false,true,true,true}) assertThatThrownBy(()->sender.send(new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic","No private data",essential))).isInstanceOf(PlatformException.class);
        assertThat(attempts).hasValue(3); assertThat(count("test_effects")).isEqualTo(1);
    }
    @Test void passwordRecoveryKeepsReservedAttemptsButCannotExceedTheTotal() {
        var attempts=new AtomicInteger();
        var rates=new JdbcRateLimiter(jdbc,Clock.systemUTC(),new byte[32]);
        EmailSender sender=new QuotaEmailSender(m->"sent-"+attempts.incrementAndGet(),rates,3,1,1);
        var mail=new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Test","Test",true);
        sender.send(mail); sender.send(mail);
        assertThatThrownBy(()->sender.send(mail)).isInstanceOf(PlatformException.class);
        assertThat(sender.sendRecovery(mail)).isEqualTo("sent-3");
        assertThatThrownBy(()->sender.sendRecovery(mail)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->new QuotaEmailSender(sender,rates,90,40,51)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new QuotaEmailSender(sender,rates,250,40,20)).isNotNull();
    }
    @Test void ratePoliciesRejectUnboundedOrInvalidConfiguration() {
        var limiter=new JdbcRateLimiter(jdbc,Clock.systemUTC(),new byte[32]);
        assertThatThrownBy(()->new JdbcRateLimiter(jdbc,Clock.systemUTC(),new byte[16])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->limiter.acquire("TEST",null,1,Duration.ofMinutes(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->limiter.acquire("TEST","x".repeat(1001),1,Duration.ofMinutes(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->limiter.acquire("TEST","subject",0,Duration.ofMinutes(1))).isInstanceOf(IllegalArgumentException.class);
        for(Duration window:List.of(Duration.ZERO,Duration.ofDays(2))) assertThatThrownBy(()->limiter.acquire("TEST","subject",1,window)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->limiter.expire(1001)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void encryptedObjectOwnershipTamperExpiryQuotaAndFailureRecovery() {
        Map<String,byte[]> blobs=new ConcurrentHashMap<>();
        BlobTransport transport=new BlobTransport() {
            public void put(String key,byte[] bytes){blobs.put(key,bytes);}
            public byte[] get(String key,int max){return blobs.get(key);}
            public void delete(String key){blobs.remove(key);}
        };
        ObjectCipher cipher=new ObjectCipher("v1",Map.of("v1",new byte[32]));
        Clock now=Clock.fixed(Instant.parse("2024-02-29T12:00:00Z"),ZoneOffset.UTC);
        PrivateObjectStore store=new EncryptedObjectStore(transport,cipher,jdbc,manager,now,100,100);
        UUID owner=actorFixture(),id=store.put(owner,PrivateObjectStore.Purpose.IMPORT,"synthetic financial content".getBytes(),Duration.ofHours(1));
        assertThat(new String(store.read(owner,PrivateObjectStore.Purpose.IMPORT,id))).isEqualTo("synthetic financial content");
        assertThatThrownBy(()->store.read(UUID.randomUUID(),PrivateObjectStore.Purpose.IMPORT,id)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(404));
        assertThatThrownBy(()->store.put(owner,PrivateObjectStore.Purpose.EXPORT,new byte[100],Duration.ofHours(1))).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("STORAGE_CAPACITY"));
        byte[] encrypted=blobs.values().iterator().next(); encrypted[encrypted.length-1]^=1;
        assertThatThrownBy(()->store.read(owner,PrivateObjectStore.Purpose.IMPORT,id)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.code()).isEqualTo("OBJECT_AUTHENTICATION_FAILED"));
        PrivateObjectStore expired=new EncryptedObjectStore(transport,cipher,jdbc,manager,Clock.offset(now,Duration.ofHours(2)),100,100);
        assertThatThrownBy(()->expired.read(owner,PrivateObjectStore.Purpose.IMPORT,id)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(410));
        assertThat(expired.expire(10)).isEqualTo(1); assertThat(blobs).isEmpty();
    }
    @Test void storageFailureKeepsCleanupMetadataAndCommittedCommands() {
        commands.execute(intent(),()->{},()->effect(UUID.randomUUID()));
        BlobTransport failed=new BlobTransport() {
            public void put(String k,byte[] b){throw PlatformException.unavailable("STORAGE_UNAVAILABLE");}
            public byte[] get(String k,int m){throw new AssertionError();} public void delete(String k){}
        };
        var store=new EncryptedObjectStore(failed,new ObjectCipher("v1",Map.of("v1",new byte[32])),jdbc,manager,Clock.systemUTC(),100,100);
        assertThatThrownBy(()->store.put(actorFixture(),PrivateObjectStore.Purpose.EXPORT,new byte[5],Duration.ofHours(1))).isInstanceOf(PlatformException.class);
        assertThat(count("test_effects")).isEqualTo(1); assertThat(count("private_objects")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select state from private_objects",String.class)).isEqualTo("PENDING");
    }
    @Test void storageDeletionFailuresStayPrivateAndRetryWithoutLosingMetadata() {
        var deleteFails=new java.util.concurrent.atomic.AtomicBoolean(true);var blobs=new HashMap<String,byte[]>();
        BlobTransport transport=new BlobTransport(){
            public void put(String key,byte[] bytes){blobs.put(key,bytes);}public byte[] get(String key,int max){return blobs.get(key);}
            public void delete(String key){if(deleteFails.get())throw PlatformException.unavailable("STORAGE_UNAVAILABLE");blobs.remove(key);}
        };
        var store=new EncryptedObjectStore(transport,new ObjectCipher("v1",Map.of("v1",new byte[32])),jdbc,manager,Clock.systemUTC(),100,100);
        UUID owner=actorFixture(),id=store.put(owner,PrivateObjectStore.Purpose.EXPORT,new byte[10],Duration.ofHours(1));
        assertThatThrownBy(()->store.delete(owner,PrivateObjectStore.Purpose.EXPORT,id)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->store.read(owner,PrivateObjectStore.Purpose.EXPORT,id)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(410));
        assertThat(count("private_objects")).isEqualTo(1);deleteFails.set(false);assertThat(store.expire(10)).isEqualTo(1);assertThat(blobs).isEmpty();
        assertThatThrownBy(()->store.read(owner,PrivateObjectStore.Purpose.EXPORT,id)).isInstanceOfSatisfying(PlatformException.class,e->assertThat(e.status()).isEqualTo(404));
    }
    @Test void invalidObjectLimitsAndProviderCallsInsideTransactionsAreRejected() {
        BlobTransport transport=org.mockito.Mockito.mock(BlobTransport.class);ObjectCipher cipher=new ObjectCipher("v1",Map.of("v1",new byte[32]));
        for(int[] limits:new int[][]{{0,100},{33554433,33554433},{100,99}})
            assertThatThrownBy(()->new EncryptedObjectStore(transport,cipher,jdbc,manager,Clock.systemUTC(),limits[0],limits[1])).isInstanceOf(IllegalArgumentException.class);
        var store=new EncryptedObjectStore(transport,cipher,jdbc,manager,Clock.systemUTC(),100,100);UUID owner=actorFixture();
        assertThatThrownBy(()->store.put(null,PrivateObjectStore.Purpose.IMPORT,new byte[10],Duration.ofHours(1))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->store.put(owner,null,new byte[10],Duration.ofHours(1))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->store.put(owner,PrivateObjectStore.Purpose.IMPORT,new byte[101],Duration.ofHours(1))).isInstanceOf(PlatformException.class);
        for(Duration life:List.of(Duration.ZERO,Duration.ofSeconds(-1),Duration.ofHours(25))) assertThatThrownBy(()->store.put(owner,PrivateObjectStore.Purpose.IMPORT,new byte[10],life)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->store.expire(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->store.expire(101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new TransactionTemplate(manager).executeWithoutResult(s->store.put(owner,PrivateObjectStore.Purpose.IMPORT,new byte[10],Duration.ofHours(1)))).isInstanceOf(IllegalStateException.class);
        EmailSender email=new QuotaEmailSender(org.mockito.Mockito.mock(EmailSender.class),org.mockito.Mockito.mock(RateLimiter.class),90,40);
        assertThatThrownBy(()->new TransactionTemplate(manager).executeWithoutResult(s->email.send(new EmailSender.Message(UUID.randomUUID(),"fixture@example.invalid","Synthetic","Synthetic",true)))).isInstanceOf(IllegalStateException.class);
        org.mockito.Mockito.verifyNoInteractions(transport);
    }
    @Test void serviceInfoIsPublicHonestAndRequestIdsAreSanitized() throws Exception {
        String request=UUID.randomUUID().toString();
        mvc.perform(get("/api/v1/service-info").header("X-Request-ID",request)).andExpect(status().isOk()).andExpect(header().string("X-Request-ID",request))
                .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.registrationOpen").value(false)).andExpect(jsonPath("$.capabilities[0]").value("SERVICE_INFO"))
                .andExpect(jsonPath("$.supportedFrontendVersions[0]").value("0.18.0"))
                .andExpect(jsonPath("$.supportedFrontendVersions[1]").value("0.17.0"));
        var response=mvc.perform(get("/api/v1/service-info").header("X-Request-ID","invalid")).andReturn().getResponse();
        assertThat(UUID.fromString(response.getHeader("X-Request-ID"))).isNotNull();
    }
    @RestController @TargetApi static class ProbeController {
        record Body(Money amount) {}
        @PostMapping("/api/v1/_test") Body body(@RequestBody Body body) {return body;}
        @GetMapping("/api/v1/_test-error") String error(){throw new IllegalStateException("password=must-never-appear");}
    }
    @Test @WithMockUser void targetJsonRejectsNumericMoneyUnknownFieldsAndOversizedBodies() throws Exception {
        mvc.perform(post("/api/v1/_test").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Origin","http://localhost:4173").contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"1.20\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.amount").value("1.20"));
        for(String body:List.of("{\"amount\":1.2}","{\"amount\":\"1.20\",\"ownerId\":\"injected\"}","{\"amount\":\"1\"}{}"))
            mvc.perform(post("/api/v1/_test").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Origin","http://localhost:4173").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest()).andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mvc.perform(post("/api/v1/_test").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Origin","http://localhost:4173").contentType(MediaType.APPLICATION_JSON).content("x".repeat(524289))).andExpect(status().is(413));
        mvc.perform(get("/api/v1/_test-error")).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("must-never-appear"))));
    }
}
