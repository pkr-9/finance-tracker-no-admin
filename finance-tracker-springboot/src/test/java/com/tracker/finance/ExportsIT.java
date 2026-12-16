package com.tracker.finance;

import com.tracker.finance.modules.dataexchange.application.*;
import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.shared.identifiers.CursorCodec;
import com.tracker.finance.shared.errors.PlatformException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true","spring.servlet.multipart.max-file-size=5MB","spring.servlet.multipart.max-request-size=6MB","spring.servlet.multipart.file-size-threshold=6MB"})
@Testcontainers @Import(ExportsIT.Providers.class)
class ExportsIT {
    static final String PASSWORD="Synthetic CSV phrase 51!",ORIGIN="http://localhost:4173";
    static final AtomicReference<Instant> NOW=new AtomicReference<>(Instant.now());
    static final Map<String,byte[]> BLOBS=new ConcurrentHashMap<>();
    static final AtomicReference<Runnable> READ_HOOK=new AtomicReference<>(),PUT_HOOK=new AtomicReference<>();
    static class ExportClock extends Clock {private final ZoneId zone;ExportClock(ZoneId zone){this.zone=zone;}public ZoneId getZone(){return zone;}public Clock withZone(ZoneId zone){return new ExportClock(zone);}public Instant instant(){return NOW.get();}}
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("export_tests").withUsername("synthetic").withPassword("synthetic");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/export-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});}
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary Clock importClock(){return new ExportClock(ZoneOffset.UTC);}
        @Bean RateLimiter rates(JdbcTemplate jdbc,Clock clock){return new JdbcRateLimiter(jdbc,clock,new byte[32]);}
        @Bean ObjectCipher cipher(){return new ObjectCipher("test",Map.of("test",new byte[32]));}
        @Bean CursorCodec cursors(Clock clock){return new CursorCodec(new byte[32],clock);}
        @Bean PrivateObjectStore objects(JdbcTemplate db,Clock clock,ObjectCipher cipher,PlatformTransactionManager manager){return new EncryptedObjectStore(new BlobTransport(){public void put(String key,byte[] bytes){var hook=PUT_HOOK.getAndSet(null);if(hook!=null)hook.run();BLOBS.put(key,bytes.clone());}public byte[] get(String key,int max){var hook=READ_HOOK.getAndSet(null);if(hook!=null)hook.run();return BLOBS.get(key).clone();}public void delete(String key){BLOBS.remove(key);}},cipher,db,manager,clock,32*1024*1024,256*1024*1024);}
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;@Autowired JsonMapper json;@Autowired IdentityPasswords passwords;
    @Autowired ExportService exports;@Autowired com.tracker.finance.modules.dataexchange.infrastructure.ExportRetention retention;@Autowired JobStore jobs;
    @Autowired List<JobHandler> handlers;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoSpyBean ExportStore exportStore;
    String hash;
    @BeforeEach void reset(){NOW.set(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(123456789));BLOBS.clear();READ_HOOK.set(null);PUT_HOOK.set(null);db.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit,private_objects cascade");if(hash==null)hash=passwords.encode(PASSWORD);}
    class Browser {
        final UUID actor=UUID.randomUUID();final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        Browser(String name)throws Exception{db.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,email_verified_at,status) values(?,?,?,?,?,now(),now(),'ACTIVE')",actor,name+"@example.invalid",name,name,hash);assertThat(write("POST","/auth/login",Map.of("identifier",name+"@example.invalid","password",PASSWORD),null,null).statusCode()).isEqualTo(200);}
        HttpResponse<String> call(String method,String path,Object body,String key,String etag,String csrf)throws Exception{var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path)).timeout(Duration.ofSeconds(35)).header("Origin",ORIGIN);if(body!=null)request.header("Content-Type","application/json");if(key!=null)request.header("Idempotency-Key",key);if(etag!=null)request.header("If-Match",etag);if(csrf!=null)request.header("X-CSRF-TOKEN",csrf);return client.send(request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());}
        HttpResponse<String> get(String path)throws Exception{return call("GET",path,null,null,null,null);}
        HttpResponse<String> write(String method,String path,Object body,String key,String etag)throws Exception{return call(method,path,body,key,etag,node(get("/auth/csrf")).get("token").asText());}
        HttpResponse<String> post(String path,Object body)throws Exception{return write("POST",path,body,UUID.randomUUID().toString(),null);}
        HttpResponse<String> upload(String w,String account,String contents,String key)throws Exception{
            String boundary="synthetic-import-boundary";
            String body="--"+boundary+"\r\nContent-Disposition: form-data; name=\"accountId\"\r\n\r\n"+account+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"synthetic.csv\"\r\nContent-Type: text/csv\r\n\r\n"+contents+"\r\n--"+boundary+"--\r\n";
            var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/workspaces/"+w+"/imports")).timeout(Duration.ofSeconds(35)).header("Origin",ORIGIN).header("X-CSRF-TOKEN",node(get("/auth/csrf")).get("token").asText()).header("Idempotency-Key",key).header("Content-Type","multipart/form-data; boundary="+boundary).POST(HttpRequest.BodyPublishers.ofString(body));
            return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
        }
    }
    JsonNode node(HttpResponse<String> response){return json.readTree(response.body());}
    JsonNode saved(Browser b,String path,Object body)throws Exception{var response=b.post(path,body);assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(201);return node(response);}
    record Fixture(Browser b,String w,String a,String income,String expense) {String root(){return "/workspaces/"+w;}String path(String id){return root()+"/imports/"+id;}}
    Fixture fixture(String kind)throws Exception{var b=new Browser("importer");String w=saved(b,"/workspaces",Map.of("kind",kind,"name","Import area","timezone","Asia/Kolkata")).get("id").asText();String a=saved(b,"/workspaces/"+w+"/accounts",Map.of("name","Bank","type","BANK","openingDate","2024-01-01","openingBalance","1000")).get("id").asText();String income=null,expense=null;for(var category:node(b.get("/workspaces/"+w+"/categories"))){if(category.get("applicableTo").asText().equals("INCOME"))income=category.get("id").asText();else expense=category.get("id").asText();}return new Fixture(b,w,a,income,expense);}
    Map<String,Object> selection(String kind){return Map.of("kind",kind,"filters",Map.of("from","2024-02-01","to","2024-02-29"));}
    String request(Fixture f,String kind)throws Exception {var response=f.b.post(f.root()+"/exports",selection(kind));assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);return node(response).get("id").asText();}
    void run(){var lease=jobs.claim("EXPORT_GENERATE").orElseThrow();exports.handle(lease.payloadReference(),lease);assertThat(jobs.complete(lease)).isTrue();}
    HttpResponse<byte[]> download(Browser browser,String id)throws Exception{return browser.client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/exports/"+id+"/download")).header("Origin",ORIGIN).build(),HttpResponse.BodyHandlers.ofByteArray());}
    String entry(Fixture f,String type,String amount,String title)throws Exception{return saved(f.b,f.root()+"/transactions",Map.of("type",type,"accountId",f.a,"categoryId",type.equals("INCOME")?f.income:f.expense,"date","2024-02-10","amount",amount,"title",title)).get("id").asText();}
    Map<String,String> unzip(byte[] bytes)throws Exception{var files=new LinkedHashMap<String,String>();try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))){java.util.zip.ZipEntry e;while((e=zip.getNextEntry())!=null)files.put(e.getName(),new String(zip.readAllBytes(),StandardCharsets.UTF_8));}return files;}
    String archive(Browser b)throws Exception{assertThat(b.post("/auth/reauthentication",Map.of("password",PASSWORD)).statusCode()).isEqualTo(200);var response=b.post("/account-exports",Map.of("acknowledgedSharedScope",true));assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);return node(response).get("id").asText();}
    @Test void periodCsvUsesCanonicalAmountsAndNeverChangesMoney()throws Exception{
        var f=fixture("PERSONAL");entry(f,"INCOME","100","Salary");entry(f,"EXPENSE","25.50","=SUM(A1)");
        String id=request(f,"TRANSACTIONS");assertThat(download(f.b,id).statusCode()).isEqualTo(409);run();
        var response=download(f.b,id);assertThat(response.statusCode()).isEqualTo(200);String csv=new String(response.body(),StandardCharsets.UTF_8);
        assertThat(csv).contains("\"income\"","\"consumption\"","\"100.00\"","\"25.50\"","'=SUM(A1)","export_schema_version","export_filters","Asia/Kolkata",f.w).doesNotContain("Opening balance");
        assertThat(response.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");assertThat(response.headers().firstValue("Content-Disposition").orElseThrow()).contains("attachment",".csv");
        assertThat(BLOBS.values()).allSatisfy(bytes->assertThat(new String(bytes,StandardCharsets.UTF_8)).doesNotContain("Salary","SUM(A1)"));
        assertThat(node(f.b.get(f.root()+"/accounts/"+f.a)).get("position").asText()).isEqualTo("1074.50");
        assertThat(db.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(3);
        assertThat(new Browser("outsider").get("/exports/"+id).statusCode()).isEqualTo(404);
    }
    @Test void requestIsIdempotentBoundedAndRejectsForeignFilters()throws Exception{
        var f=fixture("PERSONAL");String key=UUID.randomUUID().toString();String path=f.root()+"/exports";
        var first=f.b.write("POST",path,selection("TRANSACTIONS"),key,null);assertThat(first.statusCode()).isEqualTo(202);
        assertThat(node(f.b.write("POST",path,selection("TRANSACTIONS"),key,null)).get("id")).isEqualTo(node(first).get("id"));
        assertThat(f.b.post(path,selection("TRANSACTIONS")).statusCode()).isEqualTo(409);run();
        assertThat(f.b.write("POST",path,selection("HOUSEHOLD"),key,null).statusCode()).isEqualTo(409);
        assertThat(f.b.post(path,selection("HOUSEHOLD")).statusCode()).isEqualTo(400);
        assertThat(f.b.post(path,selection("ACCOUNT")).statusCode()).isEqualTo(400);
        assertThat(f.b.post(path,Map.of("kind","TRANSACTIONS","filters",Map.of("from","2024-02-29","to","2024-02-01"))).statusCode()).isEqualTo(400);
        assertThat(f.b.post(path,Map.of("kind","TRANSACTIONS","filters",Map.of("from","2024-02-01","to","2024-02-29","accountId",UUID.randomUUID()))).statusCode()).isEqualTo(404);
        for(int i=0;i<4;i++){request(f,"TRANSACTIONS");run();}
        assertThat(f.b.post(path,selection("TRANSACTIONS")).statusCode()).isEqualTo(429);
        assertThat(new Browser("other").post(path,selection("TRANSACTIONS")).statusCode()).isEqualTo(404);
    }
    @Test void fullArchiveRequiresRecentAuthAndHasEveryAuthorizedHistoryDataset()throws Exception{
        var f=fixture("FREELANCE");entry(f,"EXPENSE","12","Historic purchase");
        String household=saved(f.b,"/workspaces",Map.of("kind","HOUSEHOLD","name","Family","timezone","Asia/Kolkata")).get("id").asText();
        assertThat(f.b.post("/account-exports",Map.of("acknowledgedSharedScope",true)).statusCode()).isEqualTo(403);
        assertThat(f.b.post("/account-exports",Map.of("acknowledgedSharedScope",false)).statusCode()).isEqualTo(400);
        assertThat(f.b.get("/notification-preferences").statusCode()).isEqualTo(200);
        assertThat(f.b.post("/support-requests",Map.of("category","EXPORT","message","=Synthetic archive request")).statusCode()).isEqualTo(202);
        String id=archive(f.b);run();var response=download(f.b,id);assertThat(response.statusCode()).isEqualTo(200);var files=unzip(response.body());
        assertThat(files).containsKeys("manifest.json","DATA_DICTIONARY.md","account/profile.csv","account/own_funding_links.csv","areas/"+household+"/household_payers.csv","areas/"+f.w+"/business_changes.csv","areas/"+f.w+"/receipt_claim_allocations.csv","areas/"+f.w+"/tax_plans.csv");
        assertThat(files).containsKeys("account/notification_preferences.csv","account/notifications.csv","account/digests.csv","account/digest_attempts.csv","account/support_requests.csv");
        assertThat(files.get("account/support_requests.csv")).contains("'=Synthetic archive request");
        assertThat(files.get("account/notification_preferences.csv")).contains("09:00");
        assertThat(files.get("areas/"+f.w+"/event_revisions.csv")).contains("2024-01-01","Historic purchase");
        assertThat(files.get("manifest.json")).contains(f.w,household,"schemaVersion","snapshotAt");
        assertThat(files.get("DATA_DICTIONARY.md")).contains("apostrophe","withholding","reversals");
        assertThat(String.join("\n",files.values())).doesNotContain(hash,PASSWORD,"password_hash","token_digest","session_id");
    }
    @Test void revokedScopeIsDeniedAtWorkAndAfterRejoining()throws Exception{
        var f=fixture("HOUSEHOLD");var member=new Browser("member");UUID w=UUID.fromString(f.w);
        db.update("insert into memberships(workspace_id,user_id,role) values(?,?,'MEMBER')",w,member.actor);
        String id=node(member.post(f.root()+"/exports",selection("HOUSEHOLD"))).get("id").asText();
        db.update("update memberships set status='LEFT',version=version+1 where workspace_id=? and user_id=?",w,member.actor);
        run();assertThat(db.queryForObject("select state from exports where id=?",String.class,UUID.fromString(id))).isEqualTo("FAILED");assertThat(BLOBS).isEmpty();
        assertThat(member.get("/exports/"+id).statusCode()).isEqualTo(403);
        db.update("update memberships set status='ACTIVE',version=version+1 where workspace_id=? and user_id=?",w,member.actor);
        assertThat(download(member,id).statusCode()).isEqualTo(403);
        String ready=node(member.post(f.root()+"/exports",selection("HOUSEHOLD"))).get("id").asText();run();
        db.update("update memberships set status='LEFT',version=version+1 where workspace_id=? and user_id=?",w,member.actor);
        assertThat(download(member,ready).statusCode()).isEqualTo(403);
        assertThat(download(f.b,ready).statusCode()).isEqualTo(404);
    }
    @Test void snapshotDoesNotMixConcurrentCommittedChanges()throws Exception{
        var f=fixture("PERSONAL");entry(f,"INCOME","20","Before snapshot");String id=request(f,"TRANSACTIONS");var changed=new AtomicBoolean();
        doAnswer(invocation->{invocation.callRealMethod();if(org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()&&changed.compareAndSet(false,true))entry(f,"INCOME","30","After snapshot");return null;}).when(exportStore).requireScope(any());
        try{run();}finally{doCallRealMethod().when(exportStore).requireScope(any());}
        String csv=new String(download(f.b,id).body(),StandardCharsets.UTF_8);assertThat(changed).isTrue();assertThat(csv).contains("Before snapshot").doesNotContain("After snapshot");
        assertThat(node(f.b.get(f.root()+"/accounts/"+f.a)).get("position").asText()).isEqualTo("1050.00");
    }
    @Test void corruptedEncryptedObjectAndExpiryNeverReturnFileBytes()throws Exception{
        var f=fixture("PERSONAL");String id=request(f,"TRANSACTIONS");run();String object="temporary/"+db.queryForObject("select object_id from exports where id=?",UUID.class,UUID.fromString(id));
        byte[] original=BLOBS.get(object);byte[] corrupt=original.clone();corrupt[corrupt.length-1]^=1;BLOBS.put(object,corrupt);
        assertThat(download(f.b,id).statusCode()).isEqualTo(503);BLOBS.put(object,original);
        NOW.set(NOW.get().plus(Duration.ofHours(25)));
        assertThat(retention.expireBefore(NOW.get(),20)).isEqualTo(1);assertThat(BLOBS).isEmpty();
        // Reauthenticate a new session after advancing beyond idle expiry.
        assertThat(f.b.write("POST","/auth/login",Map.of("identifier","importer@example.invalid","password",PASSWORD),null,null).statusCode()).isEqualTo(200);
        assertThat(download(f.b,id).statusCode()).isEqualTo(410);assertThat(node(f.b.get("/exports/"+id)).get("status").asText()).isEqualTo("EXPIRED");
    }
    @Test void fullScopeCheckInvalidatesArchiveIfOneIncludedMembershipEnds()throws Exception{
        var f=fixture("PERSONAL");var other=new Browser("houseowner");String household=saved(other,"/workspaces",Map.of("kind","HOUSEHOLD","name","Shared","timezone","Asia/Kolkata")).get("id").asText();
        db.update("insert into memberships(workspace_id,user_id,role) values(?,?,'MEMBER')",UUID.fromString(household),f.b.actor);
        String id=archive(f.b);run();assertThat(download(f.b,id).statusCode()).isEqualTo(200);
        db.update("update memberships set status='LEFT',version=version+1 where workspace_id=? and user_id=?",UUID.fromString(household),f.b.actor);
        assertThat(download(f.b,id).statusCode()).isEqualTo(403);
    }
    @Test void securityVersionAndFailedJobsCannotLeavePermanentProcessingOrExportAccess()throws Exception{
        var f=fixture("PERSONAL");String id=request(f,"TRANSACTIONS");var lease=jobs.claim("EXPORT_GENERATE").orElseThrow();jobs.fail(lease,false,"TEST_FAILURE");
        assertThat(retention.recoverFailedJobs(20)).isEqualTo(1);assertThat(node(f.b.get("/exports/"+id)).get("status").asText()).isEqualTo("FAILED");
        String second=request(f,"TRANSACTIONS");db.update("update identity_users set security_version=security_version+1 where id=?",f.b.actor);run();
        assertThat(db.queryForObject("select state from exports where id=?",String.class,UUID.fromString(second))).isEqualTo("FAILED");
        assertThatThrownBy(()->retention.purgePrivateData(f.b.actor,20)).isInstanceOf(IllegalStateException.class);
        db.update("update identity_users set status='DELETING' where id=?",f.b.actor);assertThat(retention.purgePrivateData(f.b.actor,20)).isTrue();assertThat(db.queryForObject("select count(*) from exports",Integer.class)).isZero();
    }
    @Test void householdExportsNeverExposePrivateFundingWhileOwnArchiveKeepsAuthorizedBridges()throws Exception{
        var f=fixture("HOUSEHOLD");UUID w=UUID.fromString(f.w);UUID participant=db.queryForObject("select id from participants where workspace_id=? and user_id=?",UUID.class,w,f.b.actor);
        String privateArea=saved(f.b,"/workspaces",Map.of("kind","PERSONAL","name","Private finances","timezone","Asia/Kolkata")).get("id").asText();
        String bank=saved(f.b,"/workspaces/"+privateArea+"/accounts",Map.of("name","Secret bank","type","BANK","openingDate","2024-01-01","openingBalance","1000")).get("id").asText();
        var purchase=saved(f.b,f.root()+"/household/expenses",Map.of("date","2024-02-10","amount","100","title","Shared groceries","categoryId",f.expense,"payers",List.of(Map.of("participantId",participant,"amount","100")),"split",Map.of("method","EQUAL","shares",List.of(Map.of("participantId",participant)))));
        String event=purchase.get("id").asText(),payer=purchase.get("shared").get("payers").get(0).get("id").asText();
        var funding=saved(f.b,f.root()+"/household/events/"+event+"/my-funding",Map.of("payerRowId",payer,"privateWorkspaceId",privateArea,"newPayment",Map.of("accountId",bank,"amount","100","date","2024-02-10")));
        String link=funding.get("id").asText();String csvId=request(f,"HOUSEHOLD");run();String csv=new String(download(f.b,csvId).body(),StandardCharsets.UTF_8);
        assertThat(csv).contains("Shared groceries","payers","shares").doesNotContain(privateArea,bank,link,"Secret bank");
        String own=archive(f.b);run();var ownFiles=unzip(download(f.b,own).body());assertThat(ownFiles.get("account/own_funding_links.csv")).contains(privateArea,link);
        ownFiles.forEach((path,value)->{if(path.startsWith("areas/"+f.w+"/"))assertThat(value).doesNotContain(privateArea,bank,link,"Secret bank");});
        var member=new Browser("archive_member");db.update("insert into memberships(workspace_id,user_id,role) values(?,?,'MEMBER')",w,member.actor);
        String shared=archive(member);run();var files=unzip(download(member,shared).body());assertThat(String.join("\n",files.values())).doesNotContain(privateArea,bank,link,"Secret bank");
    }
    @Test void downloadRechecksAuthorizationAfterStorageReadAndWorkerAfterStorageWrite()throws Exception{
        var f=fixture("HOUSEHOLD");var member=new Browser("io_member");UUID w=UUID.fromString(f.w);db.update("insert into memberships(workspace_id,user_id,role) values(?,?,'MEMBER')",w,member.actor);
        String id=node(member.post(f.root()+"/exports",selection("HOUSEHOLD"))).get("id").asText();run();
        READ_HOOK.set(()->db.update("update memberships set status='LEFT',version=version+1 where workspace_id=? and user_id=?",w,member.actor));assertThat(download(member,id).statusCode()).isEqualTo(403);
        db.update("update memberships set status='ACTIVE',version=version+1 where workspace_id=? and user_id=?",w,member.actor);
        String second=node(member.post(f.root()+"/exports",selection("HOUSEHOLD"))).get("id").asText();
        int before=BLOBS.size();PUT_HOOK.set(()->db.update("update memberships set status='LEFT',version=version+1 where workspace_id=? and user_id=?",w,member.actor));run();
        assertThat(db.queryForObject("select state from exports where id=?",String.class,UUID.fromString(second))).isEqualTo("FAILED");assertThat(BLOBS).hasSize(before);
    }
    @Test void retryAfterStorageFailureIsSafeAndDuplicateCompletionDoesNotUploadAgain()throws Exception{
        var f=fixture("PERSONAL");String id=request(f,"TRANSACTIONS");var lease=jobs.claim("EXPORT_GENERATE").orElseThrow();
        PUT_HOOK.set(()->{throw new IllegalStateException("Synthetic transport unavailable");});assertThatThrownBy(()->exports.handle(lease.payloadReference(),lease)).isInstanceOf(IllegalStateException.class);
        exports.handle(lease.payloadReference(),lease);assertThat(download(f.b,id).statusCode()).isEqualTo(200);exports.handle(lease.payloadReference(),lease);assertThat(BLOBS).hasSize(1);jobs.complete(lease);
        db.update("update exports set digest=? where id=?","0".repeat(64),UUID.fromString(id));assertThat(download(f.b,id).statusCode()).isEqualTo(503);
    }
    @Test void freelancePeriodCsvSeparatesCurrentPositionsAndDatedWithholding()throws Exception{
        var f=fixture("FREELANCE");String client=saved(f.b,f.root()+"/clients",Map.of("name","Example client")).get("id").asText();
        saved(f.b,f.root()+"/invoices",Map.of("clientId",client,"reference","INV-1","issuedDate","2023-01-01","dueDate","2023-02-01","total","500","draft",false));entry(f,"INCOME","20","Received cash");
        String id=request(f,"FREELANCE");run();String csv=new String(download(f.b,id).body(),StandardCharsets.UTF_8);
        assertThat(csv).contains("invoice_positions","INV-1","2023-01-01","500.00","transactions","Received cash","withholding_date");
        assertThat(f.b.post(f.root()+"/exports",Map.of("kind","FREELANCE","filters",Map.of("from","2024-02-01","to","2024-02-29","accountId",f.a))).statusCode()).isEqualTo(400);
    }
    @Test void selectedFiltersAndReportDrillDownPreserveExactControlTotals()throws Exception{
        var f=fixture("PERSONAL");entry(f,"EXPENSE","25.50","Groceries 100%_!");entry(f,"EXPENSE","10","Unrelated");entry(f,"INCOME","50","Salary");
        var filters=Map.of("from","2024-02-01","to","2024-02-29","accountId",f.a,"categoryId",f.expense,"source","MANUAL","type","EXPENSE","q","100%_!","reportMeasure","CONSUMPTION");
        var response=f.b.post(f.root()+"/exports",Map.of("kind","TRANSACTIONS","filters",filters));assertThat(response.statusCode()).isEqualTo(202);run();
        String csv=new String(download(f.b,node(response).get("id").asText()).body(),StandardCharsets.UTF_8);assertThat(csv).contains("Groceries 100%_!","report_contribution","25.50").doesNotContain("Unrelated","Salary");
        for(var invalid:List.of(Map.of("type","INVALID"),Map.of("source","INVALID"),Map.of("reportMeasure","x;drop table exports"),Map.of("clientId",UUID.randomUUID().toString()),Map.of("participantId",UUID.randomUUID().toString()))){
            var body=new HashMap<String,Object>(Map.of("from","2024-02-01","to","2024-02-29"));body.putAll(invalid);assertThat(f.b.post(f.root()+"/exports",Map.of("kind","TRANSACTIONS","filters",body)).statusCode()).isIn(400,404);
        }
        for(int batch:List.of(0,101)){assertThatThrownBy(()->retention.expireBefore(NOW.get(),batch)).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->retention.recoverFailedJobs(batch)).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->retention.purgePrivateData(f.b.actor,batch)).isInstanceOf(IllegalArgumentException.class);}
        assertThat(retention.purgePrivateData(UUID.randomUUID(),20)).isTrue();assertThat(retention.module()).isEqualTo("EXPORTS");
    }
    List<org.apache.commons.csv.CSVRecord> csv(byte[] bytes)throws Exception{
        try(var parser=org.apache.commons.csv.CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).get().parse(new java.io.StringReader(new String(bytes,StandardCharsets.UTF_8)))){return parser.getRecords();}
    }
    @Test void groupedExportSeparatesScopeTotalsFromCompleteEventDetails()throws Exception{
        var selected=fixture("PERSONAL");
        String event=entry(selected,"EXPENSE","12.34","Included");
        String other=saved(selected.b,"/workspaces",Map.of("kind","FREELANCE","name","Other area",
                "timezone","Asia/Kolkata")).get("id").asText();
        String otherAccount=saved(selected.b,"/workspaces/"+other+"/accounts",Map.of("name","Other bank",
                "type","BANK","openingDate","2024-02-10","openingBalance","888.88")).get("id").asText();
        var filters=Map.of("from","2024-02-01","to","2024-02-29","accountId",selected.a,
                "categoryId",selected.expense,"reportMeasure","CONSUMPTION");
        var result=selected.b.post(selected.root()+"/exports",Map.of("kind","TRANSACTIONS","filters",filters));
        assertThat(result.statusCode()).isEqualTo(202);
        run();
        var bytes=download(selected.b,node(result).get("id").asText()).body();
        assertThat(new String(bytes,StandardCharsets.UTF_8)).doesNotContain(other,otherAccount,"888.88");
        var records=csv(bytes);
        assertThat(records).hasSize(1);
        var row=records.getFirst();
        assertThat(row.get("event_id")).isEqualTo(event);
        assertThat(row.get("consumption")).isEqualTo("12.34");
        assertThat(row.get("report_contribution")).isEqualTo("12.34");
        assertThat(row.get("income")).isEqualTo("0");
        assertThat(json.readTree(row.get("account_movements")).size()).isEqualTo(1);
        var scopes=new ArrayList<String>();
        for(var contribution:json.readTree(row.get("report_contributions"))){
            if(contribution.get("measure").asText().equals("CONSUMPTION"))scopes.add(contribution.get("scope").asText());
        }
        assertThat(scopes).containsExactlyInAnyOrder("AREA","ACCOUNT");
    }
    @Test void correctedAndRefundedCashAgreesWithReportsAndArchiveKeepsOriginalRevisions()throws Exception{
        var f=fixture("PERSONAL");String event=entry(f,"EXPENSE","100","Original expense");String path=f.root()+"/transactions/"+event;
        var correction=f.b.write("PATCH",path,Map.of("amount","80","title","Corrected expense","reason","Correct the amount"),null,f.b.get(path).headers().firstValue("ETag").orElseThrow());assertThat(correction.statusCode()).withFailMessage(correction.body()).isEqualTo(200);
        saved(f.b,path+"/refunds",Map.of("date","2024-02-11","amount","20","accountId",f.a,"reason","Partial return"));
        String id=request(f,"TRANSACTIONS");run();var rows=csv(download(f.b,id).body());
        assertThat(rows.stream().map(r->new java.math.BigDecimal(r.get("consumption"))).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)).isEqualByComparingTo("60");
        assertThat(rows.stream().map(r->new java.math.BigDecimal(r.get("net_cash_change"))).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)).isEqualByComparingTo("-60");
        var report=node(f.b.get(f.root()+"/reports/summary?from=2024-02-01&to=2024-02-29"));assertThat(report.toString()).contains("60.00","-60.00");
        String archive=archive(f.b);run();var files=unzip(download(f.b,archive).body());String revisions=files.get("areas/"+f.w+"/event_revisions.csv");assertThat(revisions).contains("Original expense","Corrected expense","100.00","80.00");
        var postings=csv(files.get("areas/"+f.w+"/account_postings.csv").getBytes(StandardCharsets.UTF_8));assertThat(postings.stream().map(r->new java.math.BigDecimal(r.get("signed_amount"))).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)).isEqualByComparingTo("940");
    }
    void verifyCommonTitleSearch(Fixture f)throws Exception{
        String query=f.root()+"/transactions?from=2024-01-01&to=2024-12-31&q=export%20payment&limit=25";
        var first=f.b.get(query);
        assertThat(first.statusCode()).isEqualTo(200);
        var page=node(first);
        assertThat(page.get("items").size()).isEqualTo(25);
        String cursor=URLEncoder.encode(page.get("nextCursor").asText(),StandardCharsets.UTF_8);
        var second=f.b.get(query+"&cursor="+cursor);
        assertThat(second.statusCode()).isEqualTo(200);
        var ids=new HashSet<String>();
        for(var result:List.of(page,node(second))){
            for(var row:result.get("items")){
                assertThat(row.get("title").asText()).isEqualTo("Synthetic export payment");
                assertThat(ids.add(row.get("id").asText())).isTrue();
            }
        }
        assertThat(ids).hasSize(50);
        // Repeated reads traverse the driver's prepared statement threshold.
        for(int attempt=0;attempt<8;attempt++){
            var again=f.b.get(query);
            assertThat(again.statusCode()).isEqualTo(200);
            assertThat(node(again).get("items")).isEqualTo(page.get("items"));
        }
    }
    @Test void tenThousandEventsExportCompletelyWithinTheSnapshotDeadline()throws Exception{
        var f=fixture("PERSONAL");
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status->{
            db.execute("set local statement_timeout='120s'");
            db.execute("create temporary table export_capacity_fixture on commit drop as select gen_random_uuid() as id,gen_random_uuid() as revision,date '2024-01-01'+(n%366) as day from generate_series(1,9999) n");
            UUID w=UUID.fromString(f.w),account=UUID.fromString(f.a),category=UUID.fromString(f.expense);
            db.update("insert into financial_events(id,workspace_id,kind,current_revision_id,creator_user_id,source,command_id,operation_group_id) select id,?,'EXPENSE',revision,?,'MANUAL',id,id from export_capacity_fixture",w,f.b.actor);
            db.update("insert into event_revisions(id,workspace_id,event_id,revision_no,effective_date,title,amount,actor_user_id,kind) select revision,?,id,1,day,'Synthetic export payment',0.10,?,'EXPENSE' from export_capacity_fixture",w,f.b.actor);
            db.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) select gen_random_uuid(),?,?,id,revision,-0.10,day from export_capacity_fixture",w,account);
            db.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,account_id) select gen_random_uuid(),?,id,revision,?,'CONSUMPTION',0.10,day,? from export_capacity_fixture",w,category,account);
            db.update("update usage_counters set active_event_count=10000 where workspace_id=?",w);
            db.execute("analyze financial_events");db.execute("analyze event_revisions");db.execute("analyze account_postings");db.execute("analyze report_effects");
        });
        verifyCommonTitleSearch(f);
        var response=f.b.post(f.root()+"/exports",Map.of("kind","TRANSACTIONS","filters",Map.of("from","2024-01-01","to","2024-12-31")));assertThat(response.statusCode()).isEqualTo(202);String id=node(response).get("id").asText();
        // The production runner renews leases every 30 seconds; allow the direct test worker the same wall-clock budget.
        var lease=jobs.claim("EXPORT_GENERATE").orElseThrow();var renew=Executors.newSingleThreadScheduledExecutor();long start=System.nanoTime();
        try{renew.scheduleAtFixedRate(()->jobs.renew(lease),20,20,TimeUnit.SECONDS);exports.handle(lease.payloadReference(),lease);assertThat(jobs.complete(lease)).isTrue();}finally{renew.shutdownNow();}
        long millis=Duration.ofNanos(System.nanoTime()-start).toMillis();var result=download(f.b,id);assertThat(result.statusCode()).withFailMessage(new String(result.body(),StandardCharsets.UTF_8)).isEqualTo(200);
        var records=csv(result.body());assertThat(records).hasSize(10000);assertThat(records.stream().map(r->new java.math.BigDecimal(r.get("consumption"))).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)).isEqualByComparingTo("999.90");assertThat(millis).isLessThan(240000);
        String full=archive(f.b);long archiveStart=System.nanoTime();run();var files=unzip(download(f.b,full).body());assertThat(csv(files.get("areas/"+f.w+"/event_revisions.csv").getBytes(StandardCharsets.UTF_8))).hasSize(10000);
        Files.writeString(Path.of("target/export-performance.json"),json.writeValueAsString(Map.of("events",10000,"csvMilliseconds",millis,"csvBytes",result.body().length,"archiveMilliseconds",Duration.ofNanos(System.nanoTime()-archiveStart).toMillis(),"archiveFiles",files.size())));
    }
}
