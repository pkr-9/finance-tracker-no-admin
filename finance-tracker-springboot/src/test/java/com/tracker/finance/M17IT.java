package com.tracker.finance;

import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.modules.notification.infrastructure.NotificationRetention;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.shared.identifiers.CursorCodec;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={"spring.config.location=classpath:application-test.yml", "spring.flyway.enabled=true"})
@Testcontainers @Import(M17IT.Providers.class)
class M17IT {
    static final String PASSWORD = "Synthetic preference phrase 41!", ORIGIN = "http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b")
            .withDatabaseName("notification_tests").withUsername("synthetic").withPassword("synthetic");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", DATABASE::getJdbcUrl);
        p.add("spring.datasource.username", DATABASE::getUsername);
        p.add("spring.datasource.password", DATABASE::getPassword);
        p.add("app.hmac-key-file", () -> {
            try {
                Path path = Path.of("target/notification-test-hmac.key");
                Files.createDirectories(path.getParent());
                Files.writeString(path, Base64.getEncoder().encodeToString(new byte[32]));
                return path.toAbsolutePath().toString();
            } catch (Exception ex) { throw new IllegalStateException(ex); }
        });
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary Clock testClock(){return new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return NOW.get();}};}
        @Bean TestSource source(){return new TestSource();}
        @Bean TestMail mail(){return new TestMail();}
        @Bean RateLimiter rates(JdbcTemplate db, Clock clock) { return new JdbcRateLimiter(db, clock, new byte[32]); }
        @Bean ObjectCipher cipher() { return new ObjectCipher("test", Map.of("test", new byte[32])); }
        @Bean CursorCodec cursors(Clock clock) { return new CursorCodec(new byte[32], clock); }
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper json;
    @Autowired IdentityPasswords passwords;
    @Autowired NotificationRetention retention;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;
    @Autowired com.tracker.finance.modules.notification.application.NoticeService notices;
    @Autowired com.tracker.finance.modules.notification.application.DigestService digest;
    @Autowired com.tracker.finance.modules.notification.application.NotificationArchive archive;
    @Autowired com.tracker.finance.modules.support.application.SupportStore support;
    @Autowired com.tracker.finance.modules.support.infrastructure.SupportRetention supportRetention;
    @Autowired JobStore jobs;
    @Autowired TestSource source;
    @Autowired TestMail mail;
    @Autowired Clock clock;
    static final java.util.concurrent.atomic.AtomicReference<Instant> NOW = new java.util.concurrent.atomic.AtomicReference<>(Instant.now());
    static final class TestSource implements com.tracker.finance.modules.notification.application.NoticeSource {
        final Map<UUID,Event> events=new java.util.concurrent.ConcurrentHashMap<>();
        public Set<String> types(){return Set.of("TEST_NOTICE");}
        public Optional<Event> resolve(String type,UUID reference){return Optional.ofNullable(events.get(reference));}
    }
    static final class TestMail implements EmailSender {
        final List<Message> sent=new java.util.concurrent.CopyOnWriteArrayList<>(); boolean uncertain; String provider="synthetic-provider";
        public String send(Message message){sent.add(message);if(uncertain)throw new IllegalStateException("synthetic uncertain acceptance");return provider;}
    }
    String hash;

    @BeforeEach void reset() {
        db.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit,private_objects cascade");
        NOW.set(Instant.now());source.events.clear();mail.sent.clear();mail.uncertain=false;mail.provider="synthetic-provider";
        if (hash == null) hash = passwords.encode(PASSWORD);
    }
    static final ThreadLocal<UUID> COMMAND=ThreadLocal.withInitial(UUID::randomUUID);
    class Browser {
        String forwarded;
        final UUID user = UUID.randomUUID();
        final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        Browser(String name, boolean verified) throws Exception {
            db.update("""
                    insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,email_verified_at,status)
                    values(?,?,?,?,?,now(),?,?)
                    """, user, name+"@example.invalid", name, "Synthetic adult", hash,
                    verified ? java.sql.Timestamp.from(Instant.now()) : null, verified ? "ACTIVE" : "PENDING_VERIFICATION");
            assertThat(write("POST", "/auth/login", Map.of("identifier", name+"@example.invalid", "password", PASSWORD), null).statusCode()).isEqualTo(200);
        }
        HttpResponse<String> request(String method, String path, Object body, String etag, String csrf, String origin) throws Exception {
            var builder = HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path)).timeout(Duration.ofSeconds(20));
            if (origin != null) builder.header("Origin", origin);
            if (forwarded != null) builder.header("X-Forwarded-For", forwarded);
            if (etag != null) builder.header("If-Match", etag);
            if (csrf != null) builder.header("X-CSRF-TOKEN", csrf);
            if (!method.equals("GET")) builder.header("Idempotency-Key", COMMAND.get().toString());
            if (body != null) builder.header("Content-Type", "application/json");
            return client.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
        }
        HttpResponse<String> get(String path) throws Exception { return request("GET", path, null, null, null, ORIGIN); }
        String csrf() throws Exception { return node(get("/auth/csrf")).get("token").asText(); }
        HttpResponse<String> write(String method, String path, Object body, String etag) throws Exception { return request(method, path, body, etag, csrf(), ORIGIN); }
        HttpResponse<String> patch(Object body, String etag) throws Exception { return write("PATCH", "/notification-preferences", body, etag); }
    }
    JsonNode node(HttpResponse<String> response) { return json.readTree(response.body()); }
    void code(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(status);
        assertThat(node(response).get("code").asText()).isEqualTo(code);
    }

    org.springframework.transaction.support.TransactionTemplate tx(){return new org.springframework.transaction.support.TransactionTemplate(manager);}
    int count(String table){return db.queryForObject("select count(*) from "+table,Integer.class);}
    UUID workspace(UUID owner,String kind){UUID id=UUID.randomUUID();tx().executeWithoutResult(s->{
        db.update("insert into workspaces(id,kind,owner_user_id,name,timezone) values(?,?,?,?,?)",id,kind,owner,"Synthetic area","Asia/Kolkata");
        db.update("insert into memberships(workspace_id,user_id,role,joined_at) values(?,?,'OWNER',?)",id,owner,java.sql.Timestamp.from(clock.instant().minusSeconds(60)));
    });return id;}
    void member(UUID w,UUID user,long seconds){db.update("insert into memberships(workspace_id,user_id,role,joined_at) values(?,?,'MEMBER',?)",w,user,java.sql.Timestamp.from(clock.instant().plusSeconds(seconds)));}
    UUID event(UUID workspace,UUID recipient,UUID actor){UUID ref=UUID.randomUUID();source.events.put(ref,new com.tracker.finance.modules.notification.application.NoticeSource.Event(ref,1,workspace,recipient,actor,clock.instant(),"A synthetic update is ready","/notifications"));return ref;}
    JobStore.Lease lease(String type,UUID ref){tx().executeWithoutResult(s->jobs.enqueue(type,JobStore.Weight.LIGHT,UUID.randomUUID(),ref));return jobs.claim(type).orElseThrow();}
    void fanout(UUID ref)throws Exception{var lease=lease("TEST_NOTICE",ref);notices.handler("TEST_NOTICE").handle(ref,lease);jobs.complete(lease);}
    void optIn(Browser b)throws Exception{var response=b.get("/notification-preferences");assertThat(b.patch(Map.of("emailDigest",true,"timezone","UTC","digestLocalTime","00:00"),response.headers().firstValue("ETag").orElseThrow()).statusCode()).isEqualTo(200);}
    UUID noticeId(UUID user){return db.queryForObject("select id from notifications where recipient_id=? order by sequence desc limit 1",UUID.class,user);}
    JobStore.Lease scheduled(){assertThat(digest.schedule()).isEqualTo(1);return jobs.claim("NOTIFICATION_DIGEST").orElseThrow();}

    @Test void noticesDeduplicateEnforceOwnershipAndReadReplays()throws Exception{
        var first=new Browser("first",true);var other=new Browser("other",true);UUID ref=event(null,first.user,null);fanout(ref);fanout(ref);
        assertThat(count("notifications")).isEqualTo(1);var list=first.get("/notifications");assertThat(list.statusCode()).isEqualTo(200);assertThat(node(list).get("items")).hasSize(1);
        assertThat(list.body()).doesNotContain("securityVersion","sourceReference","recipient","email","amount");UUID id=noticeId(first.user);
        assertThat(node(other.get("/notifications")).get("items")).isEmpty();code(other.write("POST","/notifications/"+id+"/read",Map.of(),null),404,"RESOURCE_NOT_FOUND");
        COMMAND.set(UUID.randomUUID());var read=first.write("POST","/notifications/"+id+"/read",Map.of(),null);assertThat(read.statusCode()).withFailMessage(read.body()).isEqualTo(200);
        assertThat(node(first.write("POST","/notifications/"+id+"/read",Map.of(),null)).get("readAt")).isEqualTo(node(read).get("readAt"));
        assertThat(node(first.get("/notifications?unreadOnly=true")).get("items")).isEmpty();assertThat(count("command_receipts")).isEqualTo(1);
        source.events.clear();code(first.write("POST","/notifications/"+id+"/read",Map.of(),null),404,"RESOURCE_NOT_FOUND");
        assertThat(archive.retained(first.user)).singleElement().satisfies(n->assertThat(n.path()).isNull());
    }
    @Test void cursorIsBoundToActorAndUnreadFilter()throws Exception{
        var first=new Browser("first",true);var other=new Browser("other",true);fanout(event(null,first.user,null));fanout(event(null,first.user,null));
        var page=node(first.get("/notifications?limit=1"));String cursor=page.get("nextCursor").asText();
        assertThat(node(first.get("/notifications?limit=1&cursor="+cursor)).get("items")).hasSize(1);
        assertThat(other.get("/notifications?limit=1&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(first.get("/notifications?unreadOnly=true&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(first.get("/notifications?limit=101").statusCode()).isEqualTo(400);
    }
    @Test void fanoutUsesEventMembershipAndSuppressesActorAndRejoinedMember()throws Exception{
        var owner=new Browser("owner",true);var member=new Browser("member",true);var late=new Browser("late",true);UUID w=workspace(owner.user,"HOUSEHOLD");member(w,member.user,-30);member(w,late.user,30);
        UUID ref=event(w,null,owner.user);fanout(ref);assertThat(count("notifications")).isEqualTo(1);UUID id=noticeId(member.user);
        assertThat(node(member.get("/notifications")).get("items")).hasSize(1);
        db.update("update memberships set status='REMOVED',version=version+1 where workspace_id=? and user_id=?",w,member.user);
        assertThat(node(member.get("/notifications")).get("items")).isEmpty();
        db.update("update memberships set status='ACTIVE',version=version+1,joined_at=now() where workspace_id=? and user_id=?",w,member.user);
        assertThat(node(member.get("/notifications")).get("items")).isEmpty();code(member.write("POST","/notifications/"+id+"/read",Map.of(),null),404,"RESOURCE_NOT_FOUND");
        assertThat(archive.retained(owner.user)).isEmpty();assertThat(archive.retained(member.user).getFirst().path()).isNull();
    }
    @Test void channelsAreIndependentAndOldOrRevokedSourcesAreSuppressed()throws Exception{
        var b=new Browser("reader",true);optIn(b);var preferences=b.get("/notification-preferences");assertThat(b.patch(Map.of("inAppOptional",false),preferences.headers().firstValue("ETag").orElseThrow()).statusCode()).isEqualTo(200);
        UUID ref=event(null,b.user,null);fanout(ref);assertThat(count("notifications")).isEqualTo(1);assertThat(node(b.get("/notifications")).get("items")).isEmpty();
        var delivery=scheduled();digest.handle(delivery.payloadReference(),delivery);assertThat(mail.sent).hasSize(1);assertThat(mail.sent.getFirst().essential()).isFalse();
        db.update("update notification_preferences set email_digest=false where user_id=?",b.user);fanout(event(null,b.user,null));assertThat(count("notifications")).isEqualTo(1);
        db.update("update notification_preferences set in_app_optional=true where user_id=?",b.user);
        UUID old=event(null,b.user,null);var e=source.events.get(old);source.events.put(old,new com.tracker.finance.modules.notification.application.NoticeSource.Event(old,1,null,b.user,null,clock.instant().minus(Duration.ofDays(31)),e.title(),e.path()));fanout(old);assertThat(count("notifications")).isEqualTo(1);
        db.update("update identity_users set security_version=security_version+1 where id=?",b.user);fanout(event(null,UUID.randomUUID(),null));assertThat(archive.retained(b.user).getFirst().path()).isNull();
    }
    @Test void digestRetriesUseStableDeliveryIdAndNeverClaimDelivered()throws Exception{
        var b=new Browser("reader",true);optIn(b);fanout(event(null,b.user,null));var first=scheduled();assertThat(digest.schedule()).isZero();
        mail.uncertain=true;assertThatThrownBy(()->digest.handle(first.payloadReference(),first)).isInstanceOf(IllegalStateException.class);assertThat(jobs.fail(first,true,"HANDLER_UNAVAILABLE")).isTrue();
        db.update("update jobs set available_at=now() where id=?",first.id());var retry=jobs.claim("NOTIFICATION_DIGEST").orElseThrow();mail.uncertain=false;digest.handle(retry.payloadReference(),retry);jobs.complete(retry);
        assertThat(mail.sent).hasSize(2);assertThat(mail.sent.get(0).deliveryId()).isEqualTo(mail.sent.get(1).deliveryId());
        assertThat(mail.sent.getFirst().text()).contains("http://localhost:4173/notifications").doesNotContain("token=","amount","password");
        assertThat(db.queryForObject("select state from notification_digests",String.class)).isEqualTo("ACCEPTED");assertThat(count("notification_delivery_attempts")).isEqualTo(2);
        digest.handle(retry.payloadReference(),lease("NOTIFICATION_DIGEST",retry.payloadReference()));assertThat(mail.sent).hasSize(2);
        fanout(event(null,b.user,null));db.update("update notification_preferences set timezone='Pacific/Kiritimati' where user_id=?",b.user);db.update("update notification_digest_clock set next_check_at=now() where user_id=?",b.user);assertThat(digest.schedule()).isZero();
        NOW.set(clock.instant().plus(Duration.ofHours(25)));assertThat(digest.schedule()).isEqualTo(1);
    }
    @Test void queuedDigestRechecksOptOutReadStateMembershipAndSecurity()throws Exception{
        for(String change:List.of("optout","read","membership","security","expired")){
            reset();var b=new Browser("reader",true);optIn(b);UUID w=workspace(b.user,"PERSONAL");fanout(event(w,null,null));var lease=scheduled();
            switch(change){case "optout"->db.update("update notification_preferences set email_digest=false");case "read"->db.update("update notifications set read_at=now()");case "membership"->db.update("update memberships set version=version+1");case "security"->db.update("update identity_users set security_version=security_version+1");case "expired"->NOW.set(clock.instant().plus(Duration.ofHours(25)));}
            digest.handle(lease.payloadReference(),lease);assertThat(mail.sent).isEmpty();assertThat(db.queryForObject("select state from notification_digests",String.class)).isEqualTo("SUPPRESSED");
        }
    }
    @Test void digestIsBoundedAndFinalFailureHasAttemptEvidence()throws Exception{
        var b=new Browser("reader",true);optIn(b);for(int i=0;i<25;i++)fanout(event(null,b.user,null));var lease=scheduled();assertThat(count("notification_digest_items")).isEqualTo(20);
        jobs.fail(lease,true,"HANDLER_UNAVAILABLE");db.update("update jobs set attempts=4,available_at=now() where id=?",lease.id());var last=jobs.claim("NOTIFICATION_DIGEST").orElseThrow();mail.uncertain=true;
        assertThatThrownBy(()->digest.handle(last.payloadReference(),last)).isInstanceOf(IllegalStateException.class);
        assertThat(db.queryForObject("select state from notification_digests",String.class)).isEqualTo("FAILED");
        assertThat(db.queryForObject("select state from notification_delivery_attempts",String.class)).isEqualTo("FAILED");
    }
    @Test void retentionClampsFutureCutoffsAndPurgesBoundedPrivateData()throws Exception{
        var b=new Browser("reader",true);optIn(b);fanout(event(null,b.user,null));fanout(event(null,b.user,null));scheduled();
        assertThat(retention.expireBefore(clock.instant().plus(Duration.ofDays(365)),100)).isZero();
        assertThatThrownBy(()->retention.purgePrivateData(b.user,100)).isInstanceOf(IllegalStateException.class);
        db.update("update identity_users set status='DELETING',security_version=security_version+1 where id=?",b.user);
        assertThat(retention.purgePrivateData(b.user,1)).isFalse();assertThat(retention.purgePrivateData(b.user,100)).isTrue();
        for(String table:List.of("notifications","notification_preferences","notification_digests","notification_digest_clock","notification_digest_items","notification_delivery_attempts"))assertThat(count(table)).isZero();
        assertThat(db.queryForObject("select count(*) from jobs where type='NOTIFICATION_DIGEST'",Integer.class)).isZero();
    }

    @Test void supportIsEncryptedBoundedAndAvailableWithoutLogin()throws Exception{
        var b=new Browser("reader",true);String message="Synthetic reproduction steps only";UUID correlation=UUID.randomUUID();
        var response=b.write("POST","/support-requests",Map.of("category","BUG","message",message,"requestId",correlation),null);assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);
        UUID id=UUID.fromString(node(response).get("id").asText());assertThat(db.queryForObject("select request_id from support_requests where id=?",UUID.class,id)).isEqualTo(correlation);
        assertThat(new String(db.queryForObject("select envelope from support_requests where id=?",byte[].class,id),java.nio.charset.StandardCharsets.UTF_8)).doesNotContain(message,"reader@example.invalid");
        assertThat(support.archive(b.user)).singleElement().satisfies(row->{assertThat(row.message()).isEqualTo(message);assertThat(row.contactEmail()).isEqualTo("reader@example.invalid");});
        assertThat(support.archive(UUID.randomUUID())).isEmpty();
        assertThat(b.request("POST","/support-requests",Map.of("category","BUG","message",message),null,null,ORIGIN).statusCode()).isEqualTo(403);
        assertThat(b.request("POST","/support-requests",Map.of("category","BUG","message",message),null,b.csrf(),"https://untrusted.invalid").statusCode()).isEqualTo(403);
        assertThat(b.write("POST","/support-requests",Map.of("category","BUG","message",message,"attachment","forbidden"),null).statusCode()).isEqualTo(400);
        assertThat(b.write("POST","/support-requests",Map.of("category","BUG","message","x".repeat(2001)),null).statusCode()).isEqualTo(400);
        assertThat(b.write("POST","/support-requests",Map.of("category","BUG","message","bad\u0001"),null).statusCode()).isEqualTo(400);
        b.write("POST","/auth/logout",Map.of(),null);
        var anonymous=b.write("POST","/support-requests",Map.of("category","ACCOUNT","message","Cannot sign in"),null);assertThat(anonymous.statusCode()).withFailMessage(anonymous.body()).isEqualTo(202);
        assertThat(db.queryForObject("select requester_id from support_requests where id=?",UUID.class,UUID.fromString(node(anonymous).get("id").asText()))).isNull();
    }
    @Test void supportActorContactAndApplicationLimitsAreDurable()throws Exception{
        var b=new Browser("reader",true);var input=Map.of("category","OTHER","message","Synthetic request");for(int i=0;i<3;i++)assertThat(b.write("POST","/support-requests",input,null).statusCode()).isEqualTo(202);
        var blocked=b.write("POST","/support-requests",input,null);assertThat(blocked.statusCode()).isEqualTo(429);assertThat(blocked.headers().firstValue("Retry-After")).isPresent();assertThat(count("support_requests")).isEqualTo(3);
        assertThat(db.queryForList("select scope_digest from rate_limit_windows",String.class)).allSatisfy(v->assertThat(v).matches("[0-9a-f]{64}"));
        db.update("delete from rate_limit_windows");b.write("POST","/auth/logout",Map.of(),null);
        for(int i=0;i<3;i++)assertThat(b.write("POST","/support-requests",Map.of("category","OTHER","message","Synthetic","contactEmail","reply@example.invalid"),null).statusCode()).isEqualTo(202);
        assertThat(b.write("POST","/support-requests",Map.of("category","OTHER","message","Synthetic","contactEmail","REPLY@example.invalid"),null).statusCode()).isEqualTo(429);
        db.update("delete from rate_limit_windows");db.update("insert into support_requests(id,category,key_version,envelope,created_at,expires_at) select gen_random_uuid(),'OTHER','test',decode('00','hex'),now(),now()+interval '90 days' from generate_series(1,500)");
        assertThat(b.write("POST","/support-requests",input,null).statusCode()).isEqualTo(503);
    }
    @Test void supportOperatorHasRestrictedAccessAuditedTransitionsAndRetention()throws Exception{
        var b=new Browser("reader",true);var response=b.write("POST","/support-requests",Map.of("category","BUG","message","Synthetic operator example"),null);UUID id=UUID.fromString(node(response).get("id").asText());
        db.execute("create role support_test login password 'synthetic-test-password'");db.execute("grant usage on schema public to support_test");db.execute("grant select on support_operator_queue to support_test");
        db.execute("grant select(id,state,expires_at),update(state) on support_requests to support_test");db.execute("grant insert(request_id,action) on support_operator_audit to support_test");db.execute("grant usage on sequence support_operator_audit_id_seq to support_test");
        var output=new java.io.ByteArrayOutputStream();var print=new java.io.PrintStream(output);var cipher=new ObjectCipher("test",Map.of("test",new byte[32]));
        try(var connection=java.sql.DriverManager.getConnection(DATABASE.getJdbcUrl(),"support_test","synthetic-test-password")){
            assertThatThrownBy(()->connection.createStatement().executeQuery("select * from identity_users")).isInstanceOf(java.sql.SQLException.class);
            assertThatThrownBy(()->connection.createStatement().executeQuery("select requester_id from support_requests")).isInstanceOf(java.sql.SQLException.class);
            com.tracker.finance.modules.support.infrastructure.SupportOperator.execute(connection,null,new String[]{"list"},print);assertThat(output.toString()).contains(id.toString(),"acknowledge by").doesNotContain("reader@example.invalid");output.reset();
            com.tracker.finance.modules.support.infrastructure.SupportOperator.execute(connection,cipher,new String[]{"show",id.toString()},print);assertThat(output.toString()).contains("Synthetic operator example");
            com.tracker.finance.modules.support.infrastructure.SupportOperator.execute(connection,null,new String[]{"ack",id.toString()},print);
            com.tracker.finance.modules.support.infrastructure.SupportOperator.execute(connection,null,new String[]{"resolve",id.toString()},print);
            assertThatThrownBy(()->com.tracker.finance.modules.support.infrastructure.SupportOperator.execute(connection,null,new String[]{"ack",id.toString()},print)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(db.queryForList("select action from support_operator_audit order by id",String.class)).containsExactly("VIEWED","ACKNOWLEDGED","RESOLVED");
        assertThat(db.queryForList("select operator_name::text from support_operator_audit",String.class)).containsOnly("support_test");
        assertThatThrownBy(()->db.update("update support_requests set state='OPEN' where id=?",id)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(supportRetention.expireBefore(clock.instant().plus(Duration.ofDays(400)),100)).isZero();NOW.set(clock.instant().plus(Duration.ofDays(31)));assertThat(supportRetention.expireBefore(clock.instant(),100)).isEqualTo(1);assertThat(count("support_operator_audit")).isZero();
        db.execute("drop owned by support_test");db.execute("drop role support_test");
    }
    @Test void privateSupportPurgeRequiresDeletingAndIsBounded()throws Exception{
        var b=new Browser("reader",true);for(int i=0;i<2;i++)b.write("POST","/support-requests",Map.of("category","PRIVACY","message","Synthetic request"),null);
        assertThatThrownBy(()->supportRetention.purgePrivateData(b.user,100)).isInstanceOf(IllegalStateException.class);
        db.update("update identity_users set status='DELETING' where id=?",b.user);assertThat(supportRetention.purgePrivateData(b.user,1)).isFalse();assertThat(supportRetention.purgePrivateData(b.user,100)).isTrue();assertThat(count("support_requests")).isZero();
        assertThatThrownBy(()->supportRetention.purgePrivateData(b.user,0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Autowired List<com.tracker.finance.modules.notification.application.NoticeSource> realSources;
    @Autowired com.tracker.finance.modules.freelance.infrastructure.InvoiceDueNotices invoiceDue;
    Optional<com.tracker.finance.modules.notification.application.NoticeSource.Event> resolve(String type,UUID id){return realSources.stream().filter(s->s.types().contains(type)).findFirst().orElseThrow().resolve(type,id);}
    UUID category(UUID w){UUID id=UUID.randomUUID();db.update("insert into categories(id,workspace_id,name,normalized_name,applicable_type) values(?,?,'Synthetic','synthetic','EXPENSE')",id,w);return id;}
    @Test void realSourceQueriesFailClosedForMissingRecords(){for(var adapter:realSources)for(String type:adapter.types())assertThat(adapter.resolve(type,UUID.randomUUID())).isEmpty();}
    @Test void budgetAndRecurringSourcesRecheckCurrentFinancialState()throws Exception{
        var b=new Browser("reader",true);UUID w=workspace(b.user,"PERSONAL"),c=category(w),budget=UUID.randomUUID(),crossing=UUID.randomUUID();
        db.update("insert into monthly_budgets(id,workspace_id,category_id,month_start,limit_amount,last_spent,created_by) values(?,?,?,current_date,100,90,?)".replace("current_date","date_trunc('month',current_date)::date"),budget,w,c,b.user);
        db.update("insert into budget_threshold_crossings(id,workspace_id,budget_id,month_start,threshold_percent,budget_version,category_id,limit_amount,spent_amount,cause) values(?,?,?,date_trunc('month',current_date)::date,80,1,?,100,90,'BUDGET_CREATED')",crossing,w,budget,c);
        assertThat(resolve("BUDGET_THRESHOLD_CROSSED",crossing)).isPresent();db.update("update monthly_budgets set last_spent=10 where id=?",budget);assertThat(resolve("BUDGET_THRESHOLD_CROSSED",crossing)).isEmpty();
        db.update("update monthly_budgets set last_spent=1,limit_amount=0 where id=?",budget);assertThat(resolve("BUDGET_THRESHOLD_CROSSED",crossing)).isPresent();db.update("update monthly_budgets set alerts_enabled=false where id=?",budget);assertThat(resolve("BUDGET_THRESHOLD_CROSSED",crossing)).isEmpty();
        UUID rule=UUID.randomUUID(),occurrence=UUID.randomUUID();tx().executeWithoutResult(status->{
            db.update("insert into recurring_rules(id,workspace_id,owner_user_id,name) values(?,?,?,'Synthetic')",rule,w,b.user);
            var dueDate=clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
            db.update("insert into recurring_revisions(rule_id,workspace_id,rule_version,valid_from,frequency,repeat_interval,start_date,timezone,template_kind,template,direction,expected_amount,category_id,title) values(?,?,1,?,'DAILY',1,?,'UTC','BASIC','{}','EXPENSE',10,?,'Private title not in a notice')",rule,w,dueDate,dueDate,c);
            db.update("insert into recurring_occurrences(id,workspace_id,rule_id,due_date,rule_version,notified_at) values(?,?,?,?,1,now())",occurrence,w,rule,dueDate);
        });
        assertThat(resolve("OCCURRENCE_DUE",occurrence).orElseThrow().title()).doesNotContain("Private title");
        db.update("update recurring_rules set state='PAUSED' where id=?",rule);assertThat(resolve("OCCURRENCE_DUE",occurrence)).isEmpty();db.update("update recurring_rules set state='ACTIVE' where id=?",rule);
        db.update("update recurring_occurrences set state='SKIPPED' where id=?",occurrence);assertThat(resolve("OCCURRENCE_DUE",occurrence)).isEmpty();
    }
    @Test void invoiceDueProducerIsAtomicDeduplicatedAndSuppressesSettledOrDraftRecords()throws Exception{
        var b=new Browser("reader",true);UUID w=workspace(b.user,"FREELANCE"),client=UUID.randomUUID(),invoice=UUID.randomUUID();
        db.update("insert into freelance_clients(id,workspace_id,name) values(?,?,'Private client')",client,w);
        db.update("insert into invoices(id,workspace_id,client_id,reference,issued_date,due_date,total,draft) values(?,?,?,'Private invoice',current_date,current_date,100,false)",invoice,w,client);
        assertThat(invoiceDue.emitDue()).isEqualTo(1);assertThat(invoiceDue.emitDue()).isZero();assertThat(resolve("INVOICE_DUE",invoice)).isPresent();
        var lease=lease("INVOICE_DUE",invoice);notices.handler("INVOICE_DUE").handle(invoice,lease);assertThat(node(b.get("/notifications")).get("items")).hasSize(1);
        assertThat(b.get("/notifications").body()).doesNotContain("Private invoice","Private client","100.00");
        db.update("insert into invoice_changes(id,workspace_id,invoice_id,version,action,effective_date,amount,actor_id) values(?,?,?,1,'ADJUSTMENT',current_date,-100,?)",UUID.randomUUID(),w,invoice,b.user);
        assertThat(resolve("INVOICE_DUE",invoice)).isEmpty();assertThat(node(b.get("/notifications")).get("items")).isEmpty();
        db.update("update invoices set draft=true where id=?",invoice);assertThat(resolve("INVOICE_DUE",invoice)).isEmpty();
    }
    @Test void sharedChangesCoalesceWithoutExposingFinancialDescriptions()throws Exception{
        var owner=new Browser("owner",true);var other=new Browser("other",true);UUID w=workspace(owner.user,"HOUSEHOLD");member(w,other.user,-60);UUID subject=UUID.randomUUID();
        for(int i=0;i<2;i++)db.update("insert into household_changes(id,workspace_id,actor_user_id,action,subject_id,reason) values(?,?,?,'SETTLEMENT_PROPOSED',?,'Private text')",UUID.randomUUID(),w,owner.user,subject);
        var event=resolve("HOUSEHOLD_CHANGED",subject).orElseThrow();assertThat(event.version()).isEqualTo(2);assertThat(event.title()).doesNotContain("Private text");
        var lease=lease("HOUSEHOLD_CHANGED",subject);notices.handler("HOUSEHOLD_CHANGED").handle(subject,lease);assertThat(count("notifications")).isEqualTo(1);
        for(String type:List.of("WORKSPACE_UPDATED","OWNER_TRANSFERRED")){
            db.update("insert into platform_audit(id,actor_id,action,resource_type,resource_id,request_id) values(?,?,?,'WORKSPACE',?,?)",UUID.randomUUID(),owner.user,type,w,UUID.randomUUID());assertThat(resolve(type,w)).isPresent();
        }
    }
    @Test void dataCompletionTriggerAndResolverRespectExportScopeAndExpiry()throws Exception{
        var b=new Browser("reader",true);UUID id=UUID.randomUUID();
        db.update("insert into exports(id,requester_id,kind,scopes,security_version,state,created_at,expires_at) select ?,id,'ACCOUNT','[]',security_version,'RUNNING',now(),now()+interval '24 hours' from identity_users where id=?",id,b.user);
        db.update("update exports set state='READY' where id=?",id);db.update("update exports set state='READY' where id=?",id);
        assertThat(db.queryForObject("select count(*) from outbox_events where event_type='EXPORT_FINISHED'",Integer.class)).isEqualTo(1);
        assertThat(resolve("EXPORT_FINISHED",id)).isPresent();var lease=lease("EXPORT_FINISHED",id);notices.handler("EXPORT_FINISHED").handle(id,lease);
        assertThat(node(b.get("/notifications")).get("items")).hasSize(1);db.update("update identity_users set security_version=security_version+1 where id=?",b.user);assertThat(resolve("EXPORT_FINISHED",id)).isEmpty();
        db.update("update identity_users set security_version=security_version-1 where id=?",b.user);NOW.set(clock.instant().plus(Duration.ofHours(25)));assertThat(resolve("EXPORT_FINISHED",id)).isEmpty();
    }

    @Test void schedulingWaitsForLocalTimeAndSkipsStaleCandidatesWithoutBlockingOthers()throws Exception{
        var b=new Browser("reader",true);optIn(b);NOW.set(clock.instant().atZone(ZoneOffset.UTC).toLocalDate().atTime(12,0).toInstant(ZoneOffset.UTC));
        db.update("update notification_preferences set digest_local_time='23:59' where user_id=?",b.user);assertThat(digest.schedule()).isZero();
        assertThat(db.queryForObject("select next_check_at from notification_digest_clock",java.sql.Timestamp.class).toInstant()).isEqualTo(clock.instant().atZone(ZoneOffset.UTC).toLocalDate().atTime(23,59).toInstant(ZoneOffset.UTC));
        db.update("update notification_preferences set digest_local_time='00:00' where user_id=?",b.user);db.update("update notification_digest_clock set next_check_at=?",java.sql.Timestamp.from(clock.instant()));
        assertThat(digest.schedule()).isZero();assertThat(db.queryForObject("select next_check_at from notification_digest_clock",java.sql.Timestamp.class).toInstant()).isEqualTo(clock.instant().plusSeconds(3600));
        UUID ref=event(null,b.user,null);fanout(ref);source.events.clear();db.update("update notification_digest_clock set next_check_at=?",java.sql.Timestamp.from(clock.instant()));assertThat(digest.schedule()).isZero();
        assertThat(db.queryForObject("select email_eligible from notifications",Boolean.class)).isFalse();
        NOW.set(clock.instant().atZone(ZoneOffset.UTC).toLocalDate().atTime(23,30).toInstant(ZoneOffset.UTC));assertThat(digest.schedule()).isZero();
        assertThat(db.queryForObject("select next_check_at from notification_digest_clock",java.sql.Timestamp.class).toInstant()).isEqualTo(clock.instant().plusSeconds(1800));
    }
    @Test void dailyReservationAnd24HourSpacingBothPreventSecondDigests()throws Exception{
        var b=new Browser("reader",true);optIn(b);fanout(event(null,b.user,null));var first=scheduled();jobs.complete(first);fanout(event(null,b.user,null));
        NOW.set(clock.instant().plus(Duration.ofHours(12)));db.update("update notification_digest_clock set next_check_at=?",java.sql.Timestamp.from(clock.instant()));assertThat(digest.schedule()).isZero();
        // Even if a schedule timestamp is lost, the immutable user/day reservation is a second guard.
        var date=db.queryForObject("select local_date from notification_digests",java.sql.Date.class).toLocalDate();NOW.set(date.atTime(23,59).toInstant(ZoneOffset.UTC));
        db.update("update notification_digest_clock set last_reserved_at=null,next_check_at=?",java.sql.Timestamp.from(clock.instant()));assertThat(digest.schedule()).isZero();assertThat(count("notification_digests")).isEqualTo(1);
    }
    @Test void removedIdentityAndUnsafeProviderDiagnosticsCannotLeakIntoDelivery()throws Exception{
        var b=new Browser("reader",true);optIn(b);fanout(event(null,b.user,null));var first=scheduled();mail.provider="secret diagnostic with recipient@example.invalid";digest.handle(first.payloadReference(),first);jobs.complete(first);
        assertThat(db.queryForObject("select provider_reference from notification_digests",String.class)).isNull();
        NOW.set(clock.instant().plus(Duration.ofHours(25)));fanout(event(null,b.user,null));var second=scheduled();db.update("update identity_users set status='DELETING' where id=?",b.user);digest.handle(second.payloadReference(),second);assertThat(mail.sent).hasSize(1);
        UUID missing=UUID.randomUUID();digest.handle(missing,lease("NOTIFICATION_DIGEST",missing));assertThat(mail.sent).hasSize(1);
    }
    @Test void retentionExpiresMetadataAndArchiveBoundsFailExplicitly()throws Exception{
        var b=new Browser("reader",true);optIn(b);fanout(event(null,b.user,null));var delivery=scheduled();digest.handle(delivery.payloadReference(),delivery);jobs.complete(delivery);
        assertThat(retention.expireBefore(clock.instant().minusSeconds(1),100)).isZero();NOW.set(clock.instant().plus(Duration.ofDays(91)));assertThat(retention.expireBefore(clock.instant(),100)).isEqualTo(2);assertThat(count("notification_delivery_attempts")).isZero();
        assertThat(supportRetention.purgePrivateData(UUID.randomUUID(),100)).isTrue();assertThat(supportRetention.expireBefore(clock.instant().minusSeconds(1),100)).isZero();assertThatThrownBy(()->supportRetention.expireBefore(clock.instant(),101)).isInstanceOf(IllegalArgumentException.class);
        db.update("insert into notifications(id,recipient_id,security_version,source_type,source_reference,source_version,in_app,email_eligible,created_at,expires_at) select gen_random_uuid(),?,1,'TEST_NOTICE',gen_random_uuid(),1,true,false,now(),now()+interval '90 days' from generate_series(1,10001)",b.user);
        assertThatThrownBy(()->archive.retained(b.user)).isInstanceOf(com.tracker.finance.shared.errors.PlatformException.class);
        db.update("insert into support_requests(id,requester_id,category,key_version,envelope,created_at,expires_at) select gen_random_uuid(),?,'OTHER','test',decode('00','hex'),now(),now()+interval '90 days' from generate_series(1,2001)",b.user);
        assertThatThrownBy(()->support.archive(b.user)).isInstanceOf(com.tracker.finance.shared.errors.PlatformException.class);
    }

    @Test void taxAndImportNoticesKeepCurrentStateAndRequesterScope()throws Exception{
        var b=new Browser("reader",true);UUID w=workspace(b.user,"FREELANCE"),plan=UUID.randomUUID(),due=UUID.randomUUID();
        db.update("insert into tax_plans(id,workspace_id,year) values(?,?,2026)",plan,w);
        db.update("insert into tax_planned_payments(id,workspace_id,plan_id,due_date,amount,notified_at) values(?,?,?,current_date,100,now())",due,w,plan);
        assertThat(resolve("TAX_PAYMENT_DUE",due)).isPresent();db.update("update tax_planned_payments set deleted=true where id=?",due);assertThat(resolve("TAX_PAYMENT_DUE",due)).isEmpty();
        UUID account=UUID.randomUUID(),job=UUID.randomUUID();db.update("insert into accounts(id,workspace_id,name,normalized_name,type,opening_date,created_by) values(?,?,'Synthetic','synthetic','BANK',current_date,?)",account,w,b.user);
        db.update("insert into imports(id,workspace_id,account_id,owner_user_id,file_digest,byte_count,state,delimiter,created_at,expires_at) values(?,?,?,?,?,10,'UPLOADED','COMMA',now(),now()+interval '24 hours')",job,w,account,b.user,"0".repeat(64));
        db.update("update imports set state='FAILED' where id=?",job);assertThat(resolve("IMPORT_FINISHED",job).orElseThrow().recipient()).isEqualTo(b.user);
        assertThat(db.queryForObject("select count(*) from outbox_events where event_type='IMPORT_FINISHED'",Integer.class)).isEqualTo(1);
        var lease=lease("IMPORT_FINISHED",job);notices.handler("IMPORT_FINISHED").handle(job,lease);assertThat(node(b.get("/notifications")).get("items")).hasSize(1);
        db.update("update imports set security_version=99 where id=?",job);assertThat(resolve("IMPORT_FINISHED",job)).isEmpty();
    }
    @Test void dependentAndInvitationSourcesUseOnlyAuthorizedHouseholdHistory()throws Exception{
        var b=new Browser("owner",true);var joining=new Browser("joining",true);UUID w=workspace(b.user,"HOUSEHOLD"),adult=UUID.randomUUID(),dependent=UUID.randomUUID();member(w,joining.user,-60);
        db.update("insert into participants(id,workspace_id,user_id,kind) values(?,?,?,'ADULT')",adult,w,b.user);
        db.update("insert into participants(id,workspace_id,kind,alias,responsible_participant_id) values(?,?,'DEPENDENT','Private child name',?)",dependent,w,adult);
        for(String type:List.of("DEPENDENT_CREATED","DEPENDENT_UPDATED","DEPENDENT_ARCHIVED")){
            db.update("insert into platform_audit(id,actor_id,action,resource_type,resource_id,request_id) values(?,?,?,'PARTICIPANT',?,?)",UUID.randomUUID(),b.user,type,dependent,UUID.randomUUID());
            assertThat(resolve(type,dependent).orElseThrow().title()).doesNotContain("Private child name");
        }
        UUID invitation=UUID.randomUUID();db.update("insert into participants(id,workspace_id,user_id,kind) values(?,?,?,'ADULT')",UUID.randomUUID(),w,joining.user);
        db.update("insert into invitations(id,workspace_id,invited_by,email_digest,key_version,token_digest,state,accepted_by,expires_at) values(?,?,?,?,'test',?,'ACCEPTED',?,now()+interval '1 day')",invitation,w,b.user,"0".repeat(64),"1".repeat(64),joining.user);
        db.update("insert into platform_audit(id,actor_id,action,resource_type,resource_id,request_id) values(?,?,'INVITATION_ACCEPTED','INVITATION',?,?)",UUID.randomUUID(),joining.user,invitation,UUID.randomUUID());
        assertThat(resolve("INVITATION_ACCEPTED",invitation)).isPresent();db.update("update invitations set state='REVOKED' where id=?",invitation);assertThat(resolve("INVITATION_ACCEPTED",invitation)).isEmpty();
    }

    @Test void supportIpLimitIgnoresForwardedHeadersAndKeepsFormattedText()throws Exception{
        var b=new Browser("reader",true);
        var formatted=b.write("POST","/support-requests",Map.of("category","OTHER","message","Line one\nLine two\r\n\tSteps","contactEmail",""),null);assertThat(formatted.statusCode()).isEqualTo(202);
        assertThat(support.archive(b.user).getFirst().message()).contains("\n","\t");
        b.write("POST","/auth/logout",Map.of(),null);db.update("delete from rate_limit_windows");
        for(int i=0;i<5;i++){b.forwarded="192.0.2."+(i+1);assertThat(b.write("POST","/support-requests",Map.of("category","BUG","message","Synthetic anonymous"),null).statusCode()).isEqualTo(202);}
        b.forwarded="198.51.100.99";assertThat(b.write("POST","/support-requests",Map.of("category","BUG","message","Synthetic anonymous"),null).statusCode()).isEqualTo(429);
        db.update("delete from rate_limit_windows where action<>'SUPPORT_APPLICATION'");db.update("update rate_limit_windows set count=200 where action='SUPPORT_APPLICATION'");
        assertThat(b.write("POST","/support-requests",Map.of("category","BUG","message","Synthetic anonymous"),null).statusCode()).isEqualTo(429);
    }

    @Test void noticeAndDigestWorkersCannotInvertPrivatePurgeLockOrder()throws Exception{
        var b=new Browser("reader",true);optIn(b);
        for(boolean email:List.of(false,true)){
            UUID ref=event(null,b.user,null);if(email)fanout(ref);
            var lease=email?scheduled():lease("TEST_NOTICE",ref);
            var pool=Executors.newSingleThreadExecutor();var future=new java.util.concurrent.atomic.AtomicReference<Future<?>>();
            try{
                tx().executeWithoutResult(status->{
                    db.queryForObject("select id from identity_users where id=? for update",UUID.class,b.user);
                    future.set(pool.submit(()->{if(email)digest.handle(lease.payloadReference(),lease);else notices.fanout("TEST_NOTICE",ref,lease);}));
                    org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(8)).until(()->db.queryForObject("select count(*) from pg_stat_activity where wait_event_type='Lock' and query like 'select id,security_version,normalized_email from identity_users%'",Integer.class)>0);
                    // A deleting identity can take the job lock while a worker awaits identity.
                    assertThat(db.queryForObject("select id from jobs where id=? for update nowait",UUID.class,lease.id())).isEqualTo(lease.id());
                });
                future.get().get(10,TimeUnit.SECONDS);assertThat(jobs.complete(lease)).isTrue();
            }finally{pool.shutdownNow();}
        }
        assertThat(mail.sent).hasSize(1);
    }
}
