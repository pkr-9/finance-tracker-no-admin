package com.tracker.finance;

import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.modules.privacy.application.*;
import com.tracker.finance.modules.privacy.infrastructure.*;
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
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true","app.privacy.enabled=true","app.privacy.startup-reconcile=false","management.server.port=0","management.endpoint.health.probes.enabled=true","management.endpoint.health.group.readiness.include=readinessState,db,privacyRecovery"})
@Testcontainers @Import(M18IT.Providers.class)
class M18IT {
 static final String PASSWORD="Synthetic privacy phrase 48!",ORIGIN="http://localhost:4173";
 static final java.util.concurrent.atomic.AtomicReference<Instant> NOW=new java.util.concurrent.atomic.AtomicReference<>(Instant.now());
 static final Map<String,byte[]> BLOBS=new ConcurrentHashMap<>();static volatile boolean FAIL_DELETE;static volatile CountDownLatch UPLOAD_STARTED,UPLOAD_CONTINUE;
 static final ThreadLocal<UUID> COMMAND=ThreadLocal.withInitial(UUID::randomUUID);
 @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("privacy_tests").withUsername("synthetic").withPassword("synthetic");
 @DynamicPropertySource static void properties(DynamicPropertyRegistry p){p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/privacy-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception e){throw new IllegalStateException(e);}});}
 static class TestManifest implements DeletionManifest {
  final Path root;final FileDeletionManifest delegate;boolean fail,failCompletion;
  TestManifest(JsonMapper json)throws Exception{root=Files.createDirectories(Path.of("target/m18-manifest-"+UUID.randomUUID()));Files.writeString(root.resolve("manifest-v1"),"finance-deletion-manifest-v1:NEW");delegate=new FileDeletionManifest(root,new ObjectCipher("test",Map.of("test",new byte[32])),json);}
  public Entry record(Entry e){if(fail||failCompletion&&e.completedAt()!=null)throw new IllegalStateException("Synthetic manifest unavailable");return delegate.record(e);}
  public List<Entry> entries(){if(fail)throw new IllegalStateException("Synthetic manifest unavailable");return delegate.entries();}
  public void expire(Instant now){delegate.expire(now);}
  void reset()throws Exception{fail=false;failCompletion=false;try(var files=Files.list(root)){for(Path file:files.toList())Files.delete(file);}Files.writeString(root.resolve("manifest-v1"),"finance-deletion-manifest-v1:NEW");}
 }
 static final class MutableClock extends Clock {private final ZoneId zone;MutableClock(ZoneId zone){this.zone=zone;}public ZoneId getZone(){return zone;}public Clock withZone(ZoneId next){return new MutableClock(next);}public Instant instant(){return NOW.get();}}
 @TestConfiguration(proxyBeanMethods=false) static class Providers {
  @Bean @Primary Clock privacyTestClock(){return new MutableClock(ZoneOffset.UTC);}
  @Bean RateLimiter rates(JdbcTemplate db,Clock clock){return new JdbcRateLimiter(db,clock,new byte[32]);}
  @Bean ObjectCipher cipher(){return new ObjectCipher("test",Map.of("test",new byte[32]));}
  @Bean CursorCodec cursors(Clock clock){return new CursorCodec(new byte[32],clock);}
  @Bean PrivateObjectStore objects(JdbcTemplate db,Clock clock,ObjectCipher cipher,org.springframework.transaction.PlatformTransactionManager manager){return new EncryptedObjectStore(new BlobTransport(){public void put(String key,byte[] bytes){if(UPLOAD_STARTED!=null){UPLOAD_STARTED.countDown();try{if(!UPLOAD_CONTINUE.await(30,TimeUnit.SECONDS))throw new IllegalStateException("Upload wait expired");}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}}BLOBS.put(key,bytes.clone());}public byte[] get(String key,int max){return BLOBS.get(key).clone();}public void delete(String key){if(FAIL_DELETE)throw new IllegalStateException("Synthetic object provider failure");BLOBS.remove(key);}},cipher,db,manager,clock,32*1024*1024,256*1024*1024);}
  @Bean EmailSender sender(){return message->{SENT.add(message);return "synthetic";};}
 }
 @LocalServerPort int port;@Autowired JdbcTemplate db;@Autowired JsonMapper json;@Autowired IdentityPasswords passwords;@Autowired Clock clock;
 @org.springframework.boot.test.web.server.LocalManagementPort int managementPort;
 @Autowired org.springframework.transaction.PlatformTransactionManager manager;@Autowired PrivacyStore store;@Autowired PrivacyWorker worker;@org.springframework.test.context.bean.override.convention.TestBean(name="deletionManifest",methodName="testManifest") DeletionManifest manifestStore;@Autowired PrivacyFence fence;
 TestManifest manifest;
 static DeletionManifest testManifest()throws Exception{return new TestManifest(JsonMapper.builder().findAndAddModules().build());}
 @Autowired com.tracker.finance.modules.dataexchange.application.ExportService exports;
 @Autowired PrivateObjectStore objects;@Autowired JobStore jobs;@Autowired com.tracker.finance.modules.identity.infrastructure.IdentityMail mail;
 static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
 String hash;
 @BeforeEach void reset()throws Exception{SENT.clear();manifest=(TestManifest)manifestStore;FAIL_DELETE=false;UPLOAD_STARTED=null;UPLOAD_CONTINUE=null;BLOBS.clear();db.execute("truncate privacy_deletions,workspace_closures,identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit,private_objects cascade");NOW.set(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));manifest.reset();fence.open();if(hash==null)hash=passwords.encode(PASSWORD);}
    class Browser {
        String forwarded;
        void recent()throws Exception {assertThat(write("POST","/auth/reauthentication",Map.of("password",PASSWORD),null).statusCode()).isEqualTo(200);}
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
        HttpResponse<String> write(String method, String path, Object body, String etag) throws Exception { COMMAND.set(UUID.randomUUID());return request(method, path, body, etag, csrf(), ORIGIN); }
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
        db.update("insert into participants(id,workspace_id,user_id,kind) values(?,?,?,'ADULT')",UUID.randomUUID(),id,owner);
    });return id;}
    void member(UUID w,UUID user,long seconds){db.update("insert into memberships(workspace_id,user_id,role,joined_at) values(?,?,'MEMBER',?)",w,user,java.sql.Timestamp.from(clock.instant().plusSeconds(seconds)));db.update("insert into participants(id,workspace_id,user_id,kind) values(?,?,?,'ADULT')",UUID.randomUUID(),w,user);}

 String token(){byte[] bytes=new byte[32];new java.security.SecureRandom().nextBytes(bytes);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
 Map<String,Object> deletion(String token){return Map.of("acknowledgedSharedRetention",true,"acknowledgedBackupRetention",true,"acknowledgedSoleOwnerClosure",true,"receiptToken",token);}
 void finish(UUID user){var e=store.entry("USER",user);for(int i=0;i<150;i++)if(worker.advance(e))return;throw new AssertionError("Purge did not converge");}
 UUID create(Browser b,String kind)throws Exception{var r=b.write("POST","/workspaces",Map.of("kind",kind,"name","Synthetic "+kind,"timezone","Asia/Kolkata"),null);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return UUID.fromString(node(r).get("id").asText());}
 UUID account(Browser b,UUID area)throws Exception{var r=b.write("POST","/workspaces/"+area+"/accounts",Map.of("name","Private synthetic bank","type","BANK","openingBalance","25.00","openingDate",clock.instant().atZone(ZoneOffset.UTC).toLocalDate().toString()),null);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return UUID.fromString(node(r).get("id").asText());}
 @Test void deletionRequiresRecentAndAcknowledgmentsThenRevokesAccessAndPurgesAllPrivateAreas()throws Exception{
  var b=new Browser("private",true);for(String kind:List.of("PERSONAL","FREELANCE")){UUID w=create(b,kind);account(b,w);}
  db.update("insert into legacy_migration_runs(package_digest,source_digest) values(?,?) on conflict do nothing","a".repeat(64),"b".repeat(64));
  db.update("insert into legacy_migration_mappings(package_digest,user_id,source_table,source_id,target_id) values(?,?,'users',?,?)","a".repeat(64),b.user,b.user.toString(),b.user);
  String receipt=token();assertThat(b.write("POST","/account-deletion-requests",deletion(receipt),null).statusCode()).isEqualTo(403);b.recent();
  var input=new HashMap<>(deletion(receipt));input.put("acknowledgedBackupRetention",false);assertThat(b.write("POST","/account-deletion-requests",input,null).statusCode()).isEqualTo(400);
  var response=b.write("POST","/account-deletion-requests",deletion(receipt),null);assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);
  assertThat(b.get("/profile").statusCode()).isEqualTo(401);assertThat(count("session_metadata")).isZero();assertThat(manifest.entries()).hasSize(1);
  finish(b.user);assertThat(count("identity_users")).isZero();assertThat(count("workspaces")).isZero();assertThat(count("financial_events")).isZero();
  assertThat(count("legacy_migration_mappings")).isZero();
  var status=b.write("POST","/account-deletion-status",Map.of("receiptToken",receipt),null);assertThat(status.statusCode()).withFailMessage(status.body()).isEqualTo(200);assertThat(node(status).get("state").asText()).isEqualTo("COMPLETED");assertThat(status.body()).doesNotContain("private@example.invalid","userId","receiptToken");
 }
 @Test void missingManifestRollsBackRequestAndMissingCompletionEvidenceNeverReportsCompletion()throws Exception{
  var b=new Browser("manifest",true);b.recent();String secret=token();manifest.fail=true;
  assertThat(b.write("POST","/account-deletion-requests",deletion(secret),null).statusCode()).isEqualTo(500);assertThat(b.get("/profile").statusCode()).isEqualTo(200);assertThat(count("privacy_deletions")).isZero();
  manifest.fail=false;assertThat(b.write("POST","/account-deletion-requests",deletion(secret),null).statusCode()).isEqualTo(202);manifest.failCompletion=true;
  assertThatThrownBy(()->finish(b.user)).isInstanceOf(IllegalStateException.class);assertThat(store.status(secret).state()).isEqualTo("REQUESTED");
  manifest.failCompletion=false;finish(b.user);assertThat(store.status(secret).state()).isEqualTo("COMPLETED");
 }
 @Test void ownerMustTransferButSoleOwnerCanDeleteWithoutInventingSettlement()throws Exception{
  var owner=new Browser("owner",true);var other=new Browser("other",true);UUID w=workspace(owner.user,"HOUSEHOLD");member(w,other.user,-30);owner.recent();
  code(owner.write("POST","/account-deletion-requests",deletion(token()),null),409,"HOUSEHOLD_OWNERSHIP_REQUIRED");assertThat(count("privacy_deletions")).isZero();
  db.update("update memberships set status='LEFT' where user_id=?",other.user);var input=new HashMap<>(deletion(token()));input.put("acknowledgedSoleOwnerClosure",false);code(owner.write("POST","/account-deletion-requests",input,null),409,"SOLE_OWNER_CLOSURE_REQUIRED");
  assertThat(owner.write("POST","/account-deletion-requests",deletion(token()),null).statusCode()).isEqualTo(202);finish(owner.user);assertThat(db.queryForObject("select count(*) from workspaces where id=?",Integer.class,w)).isZero();assertThat(count("settlements")).isZero();
 }
 @Test void closureFreezesWritesKeepsThirtyDayReadWindowAndPurgesBoundedly()throws Exception{
  var b=new Browser("closing",true);UUID w=create(b,"PERSONAL");account(b,w);b.recent();var body=Map.of("reason","No longer needed","acknowledgedRetention",true);
  var response=b.write("POST","/workspaces/"+w+"/closure",body,null);assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);var entry=store.entry("WORKSPACE",w);assertThat(b.get("/workspaces/"+w).statusCode()).isEqualTo(200);
  code(b.write("POST","/workspaces/"+w+"/accounts",Map.of("name","Blocked","type","BANK","openingBalance","0","openingDate","2026-12-03"),null),409,"WORKSPACE_READ_ONLY");
  assertThat(worker.advance(entry)).isFalse();NOW.set(entry.readableUntil());store.lifecycle();assertThat(db.queryForObject("select status from workspaces where id=?",String.class,w)).isEqualTo("CLOSED");
  for(int i=0;i<100;i++)if(worker.advance(entry))break;assertThat(count("workspaces")).isZero();assertThat(count("identity_users")).isEqualTo(1);
 }
 @Test void recoveryReappliesCompletedManifestAndClosesTrafficOnMissingManifest()throws Exception{
  var b=new Browser("restore",true);UUID oldUser=b.user;b.recent();String receipt=token();assertThat(b.write("POST","/account-deletion-requests",deletion(receipt),null).statusCode()).isEqualTo(202);finish(oldUser);
  // Restore the earlier synthetic identity snapshot, with the independent manifest left untouched.
  db.update("delete from privacy_deletions");db.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,email_verified_at,status) values(?, 'restore@example.invalid','restore','Restored private name',?,now(),now(),'ACTIVE')",oldUser,hash);workspace(oldUser,"PERSONAL");
  worker.reconcile();assertThat(count("identity_users")).isZero();assertThat(count("workspaces")).isZero();assertThat(fence.ready()).isTrue();
  var readiness=HttpRequest.newBuilder(URI.create("http://localhost:"+managementPort+"/actuator/health/readiness")).GET().build();
  try(var monitor=HttpClient.newHttpClient()){
   assertThat(monitor.send(readiness,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
   var publicPort=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/actuator/health/readiness")).GET().build();
   assertThat(monitor.send(publicPort,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
  manifest.fail=true;assertThatThrownBy(worker::reconcile).isInstanceOf(IllegalStateException.class);assertThat(fence.ready()).isFalse();assertThat(b.get("/service-info").statusCode()).isEqualTo(503);
   assertThat(monitor.send(readiness,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(503);
  }
 }
 @Test void inactivityUsesMemberActivityAndPendingUnverifiedAccountsExpire()throws Exception{
  var b=new Browser("inactive",true);UUID w=workspace(b.user,"HOUSEHOLD");db.update("update workspaces set last_member_activity_at=? where id=?",java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(740))),w);store.lifecycle();assertThat(db.queryForObject("select state from workspace_closures where workspace_id=?",String.class,w)).isEqualTo("NOTICE");
  db.update("update workspaces set last_member_activity_at=? where id=?",java.sql.Timestamp.from(clock.instant().plusSeconds(1)),w);store.lifecycle();assertThat(count("workspace_closures")).isZero();
  var pending=new Browser("unverified",false);db.update("update identity_users set created_at=? where id=?",java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(8))),pending.user);store.lifecycle();assertThat(db.queryForObject("select status from identity_users where id=?",String.class,pending.user)).isEqualTo("DELETING");finish(pending.user);assertThat(count("identity_users")).isEqualTo(1);
 }

 JsonNode saved(Browser b,String path,Object input)throws Exception{var r=b.write("POST",path,input,null);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r);}
 String today(){return clock.instant().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().toString();}
 UUID participant(UUID w,UUID user){return db.queryForObject("select id from participants where workspace_id=? and user_id=?",UUID.class,w,user);}
 String expenseCategory(Browser b,UUID w)throws Exception{for(var c:node(b.get("/workspaces/"+w+"/categories")))if(c.get("applicableTo").asText().equals("EXPENSE"))return c.get("id").asText();throw new AssertionError();}
 @Test void debtorDeletionRetainsSharedAmountsAndRemovesPrivateBridgesAndIdentifyingText()throws Exception{
  var owner=new Browser("remaining",true);var debtor=new Browser("removed",true);UUID w=create(owner,"HOUSEHOLD");member(w,debtor.user,-30);
  UUID personal=create(debtor,"PERSONAL"),bank=account(debtor,personal),a=participant(w,owner.user),b=participant(w,debtor.user);
  String root="/workspaces/"+w+"/household";
  var event=saved(debtor,root+"/expenses",Map.of("amount","30","date",today(),"title","removed@example.invalid groceries","notes","Private identifying narrative","categoryId",expenseCategory(owner,w),"payers",List.of(Map.of("participantId",a,"amount","20"),Map.of("participantId",b,"amount","10")),"split",Map.of("method","EQUAL","shares",List.of(Map.of("participantId",a),Map.of("participantId",b)))));
  UUID eventId=UUID.fromString(event.get("id").asText());String payer=db.queryForObject("select id::text from household_payers where event_id=? and participant_id=?",String.class,eventId,b);
  saved(debtor,root+"/events/"+eventId+"/my-funding",Map.of("payerRowId",payer,"privateWorkspaceId",personal,"newPayment",Map.of("accountId",bank,"amount","10","date",today())));
  var proposal=saved(debtor,root+"/settlements",Map.of("fromParticipantId",b,"toParticipantId",a,"amount","5","date",today(),"note","removed@example.invalid promise"));
  owner.recent();code(owner.write("POST","/workspaces/"+w+"/closure",Map.of("reason","Close","acknowledgedRetention",true),null),409,"WORKSPACE_CLOSURE_BLOCKED");
  debtor.recent();code(debtor.write("POST","/workspaces/"+personal+"/closure",Map.of("reason","Close","acknowledgedRetention",true),null),409,"WORKSPACE_LINKS_ACTIVE");
  var before=db.queryForList("select participant_id,signed_amount,event_id,revision_id from obligation_entries where workspace_id=? order by id",w);
  debtor.recent();assertThat(debtor.write("POST","/account-deletion-requests",deletion(token()),null).statusCode()).isEqualTo(202);finish(debtor.user);
  assertThat(db.queryForList("select participant_id,signed_amount,event_id,revision_id from obligation_entries where workspace_id=? order by id",w)).isEqualTo(before);
  assertThat(count("funding_links")).isZero();assertThat(count("funding_link_history")).isZero();assertThat(db.queryForObject("select state from settlements where id=?",String.class,UUID.fromString(proposal.get("settlement").get("id").asText()))).isEqualTo("CANCELLED");
  assertThat(db.queryForObject("select user_id from participants where id=?",UUID.class,b)).isNull();
  var view=owner.get("/workspaces/"+w+"/transactions/"+eventId);assertThat(view.statusCode()).withFailMessage(view.body()).isEqualTo(200);assertThat(view.body()).contains("30.00","Former member").doesNotContain("removed@example.invalid","Private identifying",personal.toString(),bank.toString(),debtor.user.toString());
  var history=owner.get("/workspaces/"+w+"/transactions/"+eventId+"/history");assertThat(history.statusCode()).withFailMessage(history.body()).isEqualTo(200);assertThat(history.body()).contains("Former member","Removed member entry");
  owner.recent();var archive=owner.write("POST","/account-exports",Map.of("acknowledgedSharedScope",true),null);assertThat(archive.statusCode()).withFailMessage(archive.body()).isEqualTo(202);
  var exportLease=jobs.claim("EXPORT_GENERATE").orElseThrow();exports.handle(exportLease.payloadReference(),exportLease);assertThat(jobs.complete(exportLease)).isTrue();
  var download=owner.client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/exports/"+node(archive).get("id").asText()+"/download")).header("Origin",ORIGIN).build(),HttpResponse.BodyHandlers.ofByteArray());assertThat(download.statusCode()).isEqualTo(200);
  StringBuilder exported=new StringBuilder();try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(download.body()))){while(zip.getNextEntry()!=null)exported.append(new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  assertThat(exported.toString()).contains("Former member","Removed member entry").doesNotContain("removed@example.invalid","Private identifying",bank.toString(),personal.toString(),debtor.user.toString());
  var balances=owner.get(root+"/balances");assertThat(balances.statusCode()).isEqualTo(200);assertThat(balances.body()).contains("Former member","-5.00");
  assertThatThrownBy(()->db.update("update event_revisions set title='Changed' where event_id=?",eventId)).isInstanceOf(org.springframework.dao.DataAccessException.class);
  assertThatThrownBy(()->db.update("delete from obligation_entries where workspace_id=?",w)).isInstanceOf(org.springframework.dao.DataAccessException.class);
 }
 @Test void objectDeletionFailureRetriesWithoutReportingCompletionOrRecreatingAccess()throws Exception{
  var b=new Browser("fileowner",true);objects.put(b.user,PrivateObjectStore.Purpose.IMPORT,"private csv".getBytes(),Duration.ofHours(24));b.recent();String secret=token();assertThat(b.write("POST","/account-deletion-requests",deletion(secret),null).statusCode()).isEqualTo(202);
  FAIL_DELETE=true;assertThatThrownBy(()->finish(b.user)).isInstanceOf(IllegalStateException.class);assertThat(store.status(secret).state()).isEqualTo("REQUESTED");assertThat(count("private_objects")).isEqualTo(1);
  var entry=store.entry("USER",b.user);store.failed(entry);assertThat(store.pending(20)).isEmpty();NOW.set(clock.instant().plusSeconds(61));assertThat(store.pending(20)).hasSize(1);
  assertThatThrownBy(()->objects.put(b.user,PrivateObjectStore.Purpose.EXPORT,new byte[]{1},Duration.ofHours(1))).isInstanceOf(RuntimeException.class);
  NOW.set(store.entry("USER",b.user).purgeDueAt().minusSeconds(60));assertThat(store.deadlinesApproaching()).isEqualTo(1);assertThat(store.overdueSeconds()).isZero();NOW.set(clock.instant().plusSeconds(120));assertThat(store.overdueSeconds()).isEqualTo(60);FAIL_DELETE=false;finish(b.user);assertThat(store.deadlinesApproaching()).isZero();assertThat(BLOBS).isEmpty();assertThat(store.status(secret).state()).isEqualTo("COMPLETED");
 }
 @Test void inactivityWaitsForAcceptedNoticeThenClosesAtTheDisclosedDeadline()throws Exception{
  var owner=new Browser("notice",true);UUID w=workspace(owner.user,"HOUSEHOLD");db.update("update workspaces set last_member_activity_at=? where id=?",java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(740))),w);
  store.lifecycle();assertThat(count("identity_mail")).isEqualTo(1);NOW.set(clock.instant().plus(Duration.ofDays(31)));store.lifecycle();assertThat(db.queryForObject("select status from workspaces where id=?",String.class,w)).isEqualTo("ACTIVE");
  Optional<JobStore.Lease> lease;while((lease=jobs.claim("IDENTITY_MAIL")).isPresent()){mail.handle(lease.get().payloadReference(),lease.get());jobs.complete(lease.get());}
  store.lifecycle();var entry=store.entry("WORKSPACE",w);assertThat(entry.readableUntil()).isEqualTo(clock.instant().plus(Duration.ofDays(30)));
  NOW.set(entry.readableUntil().minusNanos(1));store.lifecycle();assertThat(db.queryForObject("select status from workspaces where id=?",String.class,w)).isEqualTo("ACTIVE");
  NOW.set(entry.readableUntil());store.lifecycle();assertThat(db.queryForObject("select status from workspaces where id=?",String.class,w)).isEqualTo("CLOSED");
 }
 @Test void receiptRequiresOriginCsrfAndAnUnguessableCodeAndExpiresAfterCompletion()throws Exception{
  var b=new Browser("receipt",true);String secret=token();
  assertThat(b.request("POST","/account-deletion-status",Map.of("receiptToken",secret),null,null,ORIGIN).statusCode()).isEqualTo(403);
  assertThat(b.request("POST","/account-deletion-status",Map.of("receiptToken",secret),null,b.csrf(),"https://evil.invalid").statusCode()).isEqualTo(403);
  assertThat(b.write("POST","/account-deletion-status",Map.of("receiptToken","short"),null).statusCode()).isEqualTo(400);
  assertThat(b.write("POST","/account-deletion-status",Map.of("receiptToken",secret),null).statusCode()).isEqualTo(404);
  b.recent();assertThat(b.write("POST","/account-deletion-requests",deletion(secret),null).statusCode()).isEqualTo(202);finish(b.user);
  NOW.set(clock.instant().plus(Duration.ofDays(42)));assertThatThrownBy(()->store.status(secret)).isInstanceOf(com.tracker.finance.shared.errors.PlatformException.class);store.securityCleanup(100);assertThat(count("privacy_deletions")).isZero();
 }

 @Test void freelanceClosureErasesLinkedReceivablesReceiptsEquipmentAndTaxHistory()throws Exception{
  var b=new Browser("freelancer",true);UUID w=create(b,"FREELANCE"),bank=account(b,w);String root="/workspaces/"+w;
  String client=saved(b,root+"/clients",Map.of("name","Private client","email","client@example.invalid","notes","Client details")).get("id").asText();
  String invoice=saved(b,root+"/invoices",Map.of("clientId",client,"reference","PRIVATE-1","issuedDate",today(),"dueDate",today(),"total","100","draft",false)).get("id").asText();
  saved(b,root+"/receipts",Map.of("newReceipt",Map.of("accountId",bank,"date",today(),"cashAmount","40","title","Payment"),"invoiceAllocations",List.of(Map.of("invoiceId",invoice,"cashAmount","40","withholdingAmount","0"))));
  String cost=saved(b,root+"/transactions",Map.of("type","EXPENSE","accountId",bank,"categoryId",expenseCategory(b,w),"amount","10","date",today(),"title","Cost")).get("id").asText();
  String claim=saved(b,root+"/reimbursement-claims",Map.of("clientId",client,"costEventId",cost,"expectedAmount","10")).get("id").asText();
  saved(b,root+"/receipts",Map.of("newReceipt",Map.of("accountId",bank,"date",today(),"cashAmount","5","title","Recovery"),"invoiceAllocations",List.of(),"reimbursementAllocations",List.of(Map.of("claimId",claim,"cashAmount","5"))));
  String equipment=saved(b,root+"/transactions",Map.of("type","EXPENSE","accountId",bank,"categoryId",expenseCategory(b,w),"amount","10","date",today(),"title","Equipment")).get("id").asText();
  saved(b,root+"/equipment",Map.of("purchaseEventId",equipment,"description","Desk","acquisitionDate",today(),"businessUsePercent","100"));
  var date=LocalDate.parse(today());int year=date.getMonthValue()<4?date.getYear()-1:date.getYear();
  saved(b,root+"/tax-plans/"+year+"/payments",Map.of("newPayment",Map.of("accountId",bank,"date",today(),"amount","1")));
  saved(b,root+"/tax-plans/"+year+"/planned-payments",Map.of("dueDate",today(),"amount","2"));
  b.recent();assertThat(b.write("POST",root+"/closure",Map.of("reason","Closing business","acknowledgedRetention",true),null).statusCode()).isEqualTo(202);
  var e=store.entry("WORKSPACE",w);NOW.set(e.readableUntil());for(int i=0;i<150;i++)if(worker.advance(e))break;
  for(String table:List.of("workspaces","invoices","freelance_clients","freelance_receipts","receipt_revisions","receipt_invoice_allocations","receipt_claim_allocations","reimbursement_claims","equipment_records","tax_plans","tax_payments","tax_planned_payments","financial_events","event_revisions","command_receipts","outbox_events"))assertThat(count(table)).as(table).isZero();
  assertThat(count("identity_users")).isEqualTo(1);assertThat(store.entry("WORKSPACE",w).completedAt()).isNotNull();
 }
 @Test void securityRetentionRemovesExpiredTokensAndContactsAndRespectsLiveTokens()throws Exception{
  var owner=new Browser("security",true);UUID w=create(owner,"HOUSEHOLD");
  var invitation=saved(owner,"/workspaces/"+w+"/invitations",Map.of("email","expired@example.invalid"));UUID invite=UUID.fromString(invitation.get("id").asText());db.update("update invitations set expires_at=? where id=?",java.sql.Timestamp.from(clock.instant().minusSeconds(1)),invite);
  UUID tokenId=UUID.randomUUID(),live=UUID.randomUUID();db.update("insert into identity_tokens(id,user_id,purpose,digest,expires_at) values(?,?,'RESET',?,?),(?,?,'EMAIL',?,?)",tokenId,owner.user,"1".repeat(64),java.sql.Timestamp.from(clock.instant().minusSeconds(1)),live,owner.user,"2".repeat(64),java.sql.Timestamp.from(clock.instant().plusSeconds(60)));
  tx().executeWithoutResult(t->mail.enqueue(owner.user,tokenId,"security@example.invalid","Recovery","Expired secret",clock.instant().plusSeconds(60)));
  store.securityCleanup(100);assertThat(db.queryForList("select id from identity_tokens",UUID.class)).containsExactly(live);
  assertThat(db.queryForObject("select count(*) from identity_mail where token_id=? or envelope is not null",Integer.class,tokenId)).isZero();
  var row=db.queryForMap("select state,email_cipher,email_digest,token_digest from invitations where id=?",invite);assertThat(row.get("state")).isEqualTo("EXPIRED");for(String field:List.of("email_cipher","email_digest","token_digest"))assertThat(row.get(field)).isNull();
  db.update("update identity_mail set created_at=?",java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(31))));store.securityCleanup(100);assertThat(count("identity_mail")).isZero();
 }
 @Autowired com.tracker.finance.modules.workspace.infrastructure.InvitationMail invitationMail;
 void deliverPending(JobHandler handler)throws Exception{
  Optional<JobStore.Lease> lease;
  while((lease=jobs.claim(handler.type())).isPresent()){
   handler.handle(lease.get().payloadReference(),lease.get());
   jobs.complete(lease.get());
  }
 }
 String linkFor(String address){
  String text=SENT.stream().filter(m->m.recipient().equals(address)).findFirst().orElseThrow().text();
  var match=java.util.regex.Pattern.compile("#token=([A-Za-z0-9_-]{43})").matcher(text);
  assertThat(match.find()).isTrue();
  return match.group(1);
 }
 @Test void routineReconciliationKeepsSessionsAndOneTimeLinksUsable()throws Exception{
  var owner=new Browser("owner",true);
  var recipient=new Browser("recipient",true);
  var pending=new Browser("pending",false);
  var recovering=new Browser("recovering",true);
  var area=create(owner,"HOUSEHOLD");
  saved(owner,"/workspaces/"+area+"/invitations",Map.of("email","recipient@example.invalid"));
  assertThat(pending.write("POST","/auth/email-verification/resend",Map.of("email","pending@example.invalid"),null).statusCode()).isEqualTo(202);
  assertThat(recovering.write("POST","/auth/password-recovery",Map.of("email","recovering@example.invalid"),null).statusCode()).isEqualTo(202);
  deliverPending(mail);
  String verify=linkFor("pending@example.invalid"), reset=linkFor("recovering@example.invalid");
  UUID epoch=db.queryForObject("select epoch from access_epoch",UUID.class);
  worker.reconcile();
  // The queued invitation must still be deliverable after a restart.
  deliverPending(invitationMail);
  String invitation=linkFor("recipient@example.invalid");
  worker.reconcile();
  assertThat(db.queryForObject("select epoch from access_epoch",UUID.class)).isEqualTo(epoch);
  assertThat(owner.get("/profile").statusCode()).isEqualTo(200);
  var acceptance=Map.of("token",invitation,"acknowledgedSharedVisibility",true);
  assertThat(recipient.write("POST","/invitations/acceptance",acceptance,null).statusCode()).isEqualTo(200);
  assertThat(pending.write("POST","/auth/email-verification",Map.of("token",verify),null).statusCode()).isEqualTo(204);
  var change=Map.of("token",reset,"newPassword","Updated synthetic passphrase 58!");
  assertThat(recovering.write("POST","/auth/password-reset",change,null).statusCode()).isEqualTo(204);
  worker.reconcile();
  assertThat(pending.write("POST","/auth/email-verification",Map.of("token",verify),null).statusCode()).isEqualTo(400);
  assertThat(recovering.write("POST","/auth/password-reset",change,null).statusCode()).isEqualTo(400);
  assertThat(recipient.write("POST","/invitations/resolve",Map.of("token",invitation),null).statusCode()).isEqualTo(400);
  assertThat(owner.get("/profile").statusCode()).isEqualTo(200);
 }
 @Test void restoredAccessIsRevokedExactlyOnceEvenAfterTransactionRollback()throws Exception{
  var owner=new Browser("prior",true);
  var pending=new Browser("pending",false);
  UUID w=create(owner,"HOUSEHOLD");
  saved(owner,"/workspaces/"+w+"/invitations",Map.of("email","unrelated@example.invalid"));
  pending.write("POST","/auth/email-verification/resend",Map.of("email","pending@example.invalid"),null);
  owner.write("POST","/auth/password-recovery",Map.of("email","prior@example.invalid"),null);
  assertThat(count("identity_tokens")).isEqualTo(2);
  db.update("delete from access_epoch");
  tx().executeWithoutResult(status->{store.reconcileAccessEpoch();status.setRollbackOnly();});
  assertThat(count("access_epoch")).isZero();
  assertThat(count("session_metadata")).isEqualTo(2);
  worker.reconcile();
  assertThat(fence.ready()).isTrue();
  assertThat(count("access_epoch")).isOne();
  assertThat(count("session_metadata")).isZero();
  assertThat(count("identity_tokens")).isZero();
  assertThat(db.queryForObject("select state from invitations",String.class)).isEqualTo("REVOKED");
  assertThat(db.queryForObject("select count(*) from identity_mail where envelope is not null",Integer.class)).isZero();
  assertThat(db.queryForObject("select count(*) from invitation_mail where envelope is not null",Integer.class)).isZero();
  assertThat(owner.get("/profile").statusCode()).isEqualTo(401);
  var fresh=new Browser("afterrestore",true);
  worker.reconcile();
  assertThat(fresh.get("/profile").statusCode()).isEqualTo(200);
 }
 @Test void restoredOwnershipBeforeTransferRetainsOtherAdultsAndRevokesStaleInvitations()throws Exception{
  var deleted=new Browser("oldowner",true);var survivor=new Browser("successor",true);UUID w=create(deleted,"HOUSEHOLD");member(w,survivor.user,-1);
  saved(deleted,"/workspaces/"+w+"/invitations",Map.of("email","pending@example.invalid"));
  var e=new DeletionManifest.Entry(deleted.user,UUID.randomUUID(),"USER",clock.instant(),clock.instant(),clock.instant().plus(Duration.ofDays(30)),clock.instant());manifest.record(e);
  db.update("delete from access_epoch");
  worker.reconcile();assertThat(db.queryForObject("select owner_user_id from workspaces where id=?",UUID.class,w)).isEqualTo(survivor.user);assertThat(count("identity_users")).isEqualTo(1);assertThat(count("session_metadata")).isZero();assertThat(count("spring_session")).isZero();assertThat(count("invitations")).isZero();assertThat(fence.ready()).isTrue();
 }

 @Test void formerOwnerLabelsPlansAndDependentAliasesAreRedactedWithoutChangingFinancialStructure()throws Exception{
  var old=new Browser("priorowner",true);var next=new Browser("newowner",true);UUID w=create(old,"HOUSEHOLD");member(w,next.user,-30);UUID a=participant(w,old.user),b=participant(w,next.user),bank=account(old,w);String root="/workspaces/"+w;
  String category=saved(old,root+"/categories",Map.of("name","Identifying category","applicableTo","EXPENSE")).get("id").asText();
  saved(old,root+"/dependents",Map.of("alias","Private dependent","responsibleAdultParticipantId",a));
  saved(old,root+"/dependents",Map.of("alias","Private child label","responsibleAdultParticipantId",b));
  saved(old,root+"/budgets",Map.of("categoryId",category,"month",today().substring(0,7),"limit","100"));
  String accountPath=root+"/accounts/"+bank;
  var reconciliation=old.write("POST",accountPath+"/reconciliations",Map.of("statementDate",today(),"statementBalance","24","reason","Private reconciliation"),old.get(accountPath).headers().firstValue("ETag").orElseThrow());assertThat(reconciliation.statusCode()).withFailMessage(reconciliation.body()).isEqualTo(201);
  var template=Map.of("amount","12","title","Private recurring title","notes","Private recurring narrative","categoryId",category,"payers",List.of(Map.of("participantId",a,"amount","12")),"split",Map.of("method","EQUAL","shares",List.of(Map.of("participantId",a),Map.of("participantId",b))));
  String rule=saved(old,root+"/recurring-rules",Map.of("name","Private recurring name","templateKind","HOUSEHOLD","template",template,"frequency","MONTHLY","interval",1,"startDate",today(),"timezone","Asia/Kolkata")).get("id").asText();
  var list=node(old.get(root+"/occurrences?from="+today()+"&to="+today()+"&ruleId="+rule));assertThat(list.get("items")).isNotEmpty();String occurrence=list.get("items").get(0).get("id").asText();
  var skip=old.write("POST",root+"/occurrences/"+occurrence+"/skip",Map.of("reason","Private skip explanation"),"\"1\"");assertThat(skip.statusCode()).withFailMessage(skip.body()).isEqualTo(200);
  var financial=db.queryForList("select expected_amount,template-'title'-'notes'-'reason' as financial from recurring_revisions where rule_id=?",UUID.fromString(rule));
  old.recent();var transfer=old.write("POST",root+"/ownership-transfer",Map.of("newOwnerUserId",next.user),old.get(root).headers().firstValue("ETag").orElseThrow());assertThat(transfer.statusCode()).withFailMessage(transfer.body()).isEqualTo(200);
  assertThat(old.write("POST","/account-deletion-requests",deletion(token()),null).statusCode()).isEqualTo(202);finish(old.user);
  assertThat(db.queryForList("select expected_amount,template-'title'-'notes'-'reason' as financial from recurring_revisions where rule_id=?",UUID.fromString(rule))).isEqualTo(financial);
  assertThat(db.queryForObject("select state from recurring_rules where id=?",String.class,UUID.fromString(rule))).isEqualTo("STOPPED");
  assertThat(db.queryForObject("select count(*) from recurring_revisions where actor_user_id is not null",Integer.class)).isZero();
  assertThat(db.queryForObject("select count(*) from recurring_outcomes where actor_user_id is not null or reason is not null",Integer.class)).isZero();
  assertThat(db.queryForObject("select count(*) from recurring_occurrences where reason is not null",Integer.class)).isZero();
  assertThat(db.queryForObject("select count(*) from participants where kind='DEPENDENT' and active",Integer.class)).isEqualTo(1);
  for(String path:List.of(root,root+"/accounts",root+"/categories",root+"/members",root+"/recurring-rules/"+rule)) {var response=next.get(path);assertThat(response.statusCode()).withFailMessage(path+" "+response.body()).isEqualTo(200);assertThat(response.body()).doesNotContain("Private","Identifying",old.user.toString());}
  assertThat(db.queryForObject("select count(*) from account_reconciliations where created_by is not null",Integer.class)).isZero();
  assertThat(db.queryForObject("select count(*) from monthly_budgets where created_by is not null",Integer.class)).isZero();
 }
 @Test void purgeCannotCompleteWhileAnEncryptedUploadIsStillInFlight()throws Exception{
  var b=new Browser("uploadrace",true);UPLOAD_STARTED=new CountDownLatch(1);UPLOAD_CONTINUE=new CountDownLatch(1);
  try(var executor=Executors.newSingleThreadExecutor()){
   var upload=executor.submit(()->objects.put(b.user,PrivateObjectStore.Purpose.IMPORT,new byte[]{1,2},Duration.ofHours(1)));
   try{assertThat(UPLOAD_STARTED.await(10,TimeUnit.SECONDS)).isTrue();b.recent();String receipt=token();assertThat(b.write("POST","/account-deletion-requests",deletion(receipt),null).statusCode()).isEqualTo(202);
    assertThatThrownBy(()->finish(b.user)).isInstanceOf(com.tracker.finance.shared.errors.PlatformException.class);assertThat(store.status(receipt).state()).isEqualTo("REQUESTED");assertThat(count("private_objects")).isEqualTo(1);
    UPLOAD_CONTINUE.countDown();upload.get(10,TimeUnit.SECONDS);finish(b.user);assertThat(count("private_objects")).isZero();assertThat(BLOBS).isEmpty();assertThat(store.status(receipt).state()).isEqualTo("COMPLETED");
   }finally{UPLOAD_CONTINUE.countDown();}
  }
 }
 @Test void closureRequiresOwnerAcknowledgmentAndReplaysItsOriginalDeadlineAndReceiptChecksAreLimited()throws Exception{
  var owner=new Browser("closureowner",true);var member=new Browser("closuremember",true);UUID w=create(owner,"HOUSEHOLD");member(w,member.user,-30);String path="/workspaces/"+w+"/closure";
  member.recent();assertThat(member.write("POST",path,Map.of("reason","Close","acknowledgedRetention",true),null).statusCode()).isEqualTo(403);
  owner.recent();assertThat(owner.write("POST",path,Map.of("reason","Close","acknowledgedRetention",false),null).statusCode()).isEqualTo(400);
  var body=Map.of("reason","Close","acknowledgedRetention",true);var first=owner.write("POST",path,body,null);assertThat(first.statusCode()).withFailMessage(first.body()).isEqualTo(202);UUID command=COMMAND.get();String csrf=owner.csrf();
  NOW.set(clock.instant().plusSeconds(60));COMMAND.set(command);var replay=owner.request("POST",path,body,null,csrf,ORIGIN);assertThat(replay.statusCode()).isEqualTo(202);assertThat(node(replay)).isEqualTo(node(first));
  assertThat(owner.write("POST",path,body,null).statusCode()).isEqualTo(202);
  db.update("delete from rate_limit_windows");for(int i=0;i<10;i++)assertThat(owner.write("POST","/account-deletion-status",Map.of("receiptToken",token()),null).statusCode()).isEqualTo(404);
  var limited=owner.write("POST","/account-deletion-status",Map.of("receiptToken",token()),null);assertThat(limited.statusCode()).isEqualTo(429);assertThat(limited.headers().firstValue("Retry-After")).isPresent();
 }
}
