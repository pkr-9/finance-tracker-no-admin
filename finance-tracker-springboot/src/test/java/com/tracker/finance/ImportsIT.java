package com.tracker.finance;

import com.tracker.finance.modules.dataexchange.application.*;
import com.tracker.finance.modules.dataexchange.infrastructure.ImportRetention;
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
@Testcontainers @Import(ImportsIT.Providers.class)
class ImportsIT {
    static final String PASSWORD="Synthetic CSV phrase 51!",ORIGIN="http://localhost:4173";
    static final AtomicReference<Instant> NOW=new AtomicReference<>(Instant.now());
    static final Map<String,byte[]> BLOBS=new ConcurrentHashMap<>();
    static class ImportClock extends Clock {private final ZoneId zone;ImportClock(ZoneId zone){this.zone=zone;}public ZoneId getZone(){return zone;}public Clock withZone(ZoneId zone){return new ImportClock(zone);}public Instant instant(){return NOW.get();}}
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("import_tests").withUsername("synthetic").withPassword("synthetic");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/import-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});}
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary Clock importClock(){return new ImportClock(ZoneOffset.UTC);}
        @Bean RateLimiter rates(JdbcTemplate jdbc,Clock clock){return new JdbcRateLimiter(jdbc,clock,new byte[32]);}
        @Bean ObjectCipher cipher(){return new ObjectCipher("test",Map.of("test",new byte[32]));}
        @Bean CursorCodec cursors(Clock clock){return new CursorCodec(new byte[32],clock);}
        @Bean PrivateObjectStore objects(JdbcTemplate db,Clock clock,ObjectCipher cipher,PlatformTransactionManager manager){return new EncryptedObjectStore(new BlobTransport(){public void put(String key,byte[] bytes){BLOBS.put(key,bytes.clone());}public byte[] get(String key,int max){return BLOBS.get(key).clone();}public void delete(String key){BLOBS.remove(key);}},cipher,db,manager,clock,32*1024*1024,256*1024*1024);}
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;@Autowired JsonMapper json;@Autowired IdentityPasswords passwords;
    @Autowired ImportService imports;@Autowired ImportRetention retention;@Autowired JobStore jobs;
    @Autowired List<JobHandler> handlers;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoSpyBean CommandExecutor commands;
    String hash;
    @BeforeEach void reset(){NOW.set(Instant.now());BLOBS.clear();db.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit cascade");if(hash==null)hash=passwords.encode(PASSWORD);}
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
    String tag(Fixture f,String id)throws Exception{return f.b.get(f.path(id)).headers().firstValue("ETag").orElseThrow();}
    String upload(Fixture f,String csv)throws Exception{var response=f.b.upload(f.w,f.a,csv,UUID.randomUUID().toString());assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);return node(response).get("id").asText();}
    Map<String,Object> mapping(Fixture f){return Map.of("columns",Map.of("headerRow",true,"delimiter","COMMA","dateColumn",0,"dateFormat","YYYY_MM_DD","descriptionColumn",1,"amountMode","SIGNED","amountColumn",2,"decimalSeparator","DOT"),"incomeCategoryId",f.income,"expenseCategoryId",f.expense);}
    void map(Fixture f,String id)throws Exception{var response=f.b.write("PUT",f.path(id)+"/mapping",mapping(f),null,tag(f,id));assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(202);run("IMPORT_VALIDATE");}
    void run(String type)throws Exception{var lease=jobs.claim(type).orElseThrow();var handler=handlers.stream().filter(h->h.type().equals(type)).findFirst().orElseThrow();assertThat(handler.weight()).isEqualTo(JobStore.Weight.HEAVY);handler.handle(lease.payloadReference(),lease);assertThat(jobs.complete(lease)).isTrue();}
    HttpResponse<String> commit(Fixture f,String id,int count,int skip,int link)throws Exception{return f.b.write("POST",f.path(id)+"/commit",Map.of("acknowledgedCounts",Map.of("import",count,"skip",skip,"link",link)),UUID.randomUUID().toString(),tag(f,id));}
    void position(Fixture f,String expected)throws Exception{assertThat(node(f.b.get(f.root()+"/accounts/"+f.a)).get("position").asText()).isEqualTo(expected);}
    JsonNode rows(Fixture f,String id)throws Exception{return node(f.b.get(f.path(id)+"/rows"));}
    @Test void encryptedPreviewPostsOnceAndUndoSurvivesExpiry()throws Exception{
        var f=fixture("PERSONAL");String csv="date,title,amount\n2024-02-01,Salary,100\n2024-02-02,Groceries,-25.50";String id=upload(f,csv);
        assertThat(BLOBS.values()).hasSize(1);assertThat(new String(BLOBS.values().iterator().next(),StandardCharsets.UTF_8)).doesNotContain("Groceries");position(f,"1000.00");map(f,id);assertThat(node(f.b.get(f.path(id))).get("status").asText()).isEqualTo("READY");
        String key=UUID.randomUUID().toString(),etag=tag(f,id);var body=Map.of("acknowledgedCounts",Map.of("import",2,"skip",0,"link",0));
        assertThat(f.b.write("POST",f.path(id)+"/commit",body,key,etag).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");assertThat(f.b.write("POST",f.path(id)+"/commit",body,key,etag).statusCode()).isEqualTo(202);position(f,"1074.50");
        assertThat(db.queryForObject("select count(*) from financial_events where import_id=?",Integer.class,UUID.fromString(id))).isEqualTo(2);assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
        var effects=rows(f,id).get("items");assertThat(effects).hasSize(2);var events=new ArrayList<String>();effects.forEach(row->events.add(row.get("eventId").asText()));
        db.update("update imports set expires_at=? where id=?",java.sql.Timestamp.from(NOW.get().minusSeconds(1)),UUID.fromString(id));retention.expireBefore(NOW.get(),20);
        assertThat(BLOBS).isEmpty();assertThat(db.queryForObject("select count(*) from import_rows",Integer.class)).isZero();assertThat(rows(f,id).get("previewExpired").asBoolean()).isTrue();assertThat(rows(f,id).get("items").get(0).get("cells")).isEmpty();
        var preview=f.b.write("POST",f.path(id)+"/undo-preview",null,null,null);assertThat(preview.statusCode()).isEqualTo(200);assertThat(node(preview).get("items").get(0).get("eligible").asBoolean()).isTrue();
        var undoPage=node(f.b.write("POST",f.path(id)+"/undo-preview?limit=1",null,null,null));assertThat(undoPage.get("items")).hasSize(1);assertThat(undoPage.hasNonNull("nextCursor")).isTrue();
        var lastUndo=node(f.b.write("POST",f.path(id)+"/undo-preview?limit=1&cursor="+undoPage.get("nextCursor").asText(),null,null,null));assertThat(lastUndo.get("items").get(0).get("rowNumber").asInt()).isEqualTo(2);assertThat(lastUndo.hasNonNull("nextCursor")).isFalse();
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",events,"reason","Imported wrong statement"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(202);run("IMPORT_UNDO");position(f,"1000.00");assertThat(rows(f,id).get("items").get(0).get("undoOutcome").asText()).isEqualTo("UNDONE");
    }
    @Test void invalidAndDuplicateRowsRequireExplicitVersionedReview()throws Exception{
        var f=fixture("FREELANCE");String id=upload(f,"date,title,amount\n2024-02-01,Groceries,-10\n2024-02-01,Groceries,-10\nnot-a-date,Private merchant,no-money");map(f,id);
        assertThat(node(f.b.get(f.path(id))).get("needsReviewRows").asInt()).isEqualTo(2);assertThat(commit(f,id,3,0,0).statusCode()).isEqualTo(409);
        String etag=tag(f,id);var decision=Map.of("rows",List.of(Map.of("rowNumber",2,"decision","IMPORT"),Map.of("rowNumber",3,"decision","SKIP")));
        assertThat(f.b.write("PATCH",f.path(id)+"/decisions",decision,null,etag).statusCode()).isEqualTo(200);assertThat(f.b.write("PATCH",f.path(id)+"/decisions",decision,null,etag).statusCode()).isEqualTo(412);
        assertThat(commit(f,id,1,1,0).statusCode()).isEqualTo(409);assertThat(commit(f,id,2,1,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");position(f,"980.00");
        String duplicate=upload(f,"date,title,amount\n2024-02-01,Groceries,-10\n2024-02-01,Groceries,-10\nnot-a-date,Private merchant,no-money");assertThat(node(f.b.get(f.path(duplicate))).get("duplicateFile").asBoolean()).isTrue();map(f,duplicate);assertThat(node(f.b.get(f.path(duplicate))).get("needsReviewRows").asInt()).isEqualTo(3);
    }
    @Test void authorizationCancellationAndMultipartBounds()throws Exception{
        var f=fixture("PERSONAL");var other=new Browser("intruder");String id=upload(f,"date,title,amount\n2024-02-01,Groceries,-10");
        assertThat(other.get(f.path(id)).statusCode()).isEqualTo(404);assertThat(other.upload(f.w,f.a,"date,title,amount\n2024-02-01,Private,-1",UUID.randomUUID().toString()).statusCode()).isEqualTo(404);
        assertThat(f.b.upload(f.w,f.a,"date,title,amount\n2024-02-01,Private,-1",UUID.randomUUID().toString()).statusCode()).isEqualTo(409);
        assertThat(f.b.write("PUT",f.path(id)+"/mapping",mapping(f),null,null).statusCode()).isEqualTo(428);map(f,id);assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);
        assertThat(f.b.write("POST",f.path(id)+"/cancellation",null,UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(200);run("IMPORT_COMMIT");position(f,"1000.00");assertThat(node(f.b.get(f.path(id))).get("cancelledRows").asInt()).isEqualTo(1);
        assertThat(f.b.upload(f.w,f.a,"x".repeat(5*1024*1024+1),UUID.randomUUID().toString()).statusCode()).isEqualTo(413);
    }
    @Test void checkpointSurvivesFailureAfterFirstRowCommit()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10\n2024-02-02,B,-20");map(f,id);assertThat(commit(f,id,2,0,0).statusCode()).isEqualTo(202);
        AtomicBoolean failOnce=new AtomicBoolean(true);doAnswer(call->{Object result=call.callRealMethod();CommandExecutor.Intent intent=call.getArgument(0);if(intent.operation().equals("IMPORT_ROW")&&failOnce.getAndSet(false))throw PlatformException.unavailable("SIMULATED_INTERRUPTION");return result;}).when(commands).execute(any(),any(),any());
        var lease=jobs.claim("IMPORT_COMMIT").orElseThrow();assertThatThrownBy(()->imports.work(lease.payloadReference(),lease,"IMPORT_COMMIT")).isInstanceOf(PlatformException.class);position(f,"990.00");
        imports.work(lease.payloadReference(),lease,"IMPORT_COMMIT");assertThat(jobs.complete(lease)).isTrue();position(f,"970.00");assertThat(db.queryForObject("select count(*) from financial_events where import_id=?",Integer.class,UUID.fromString(id))).isEqualTo(2);
    }
    @Test void restartInSecondPrefetchedPageSkipsReceiptsAndFinishesTheTail() throws Exception {
        var f = fixture("PERSONAL");
        var csv = new StringBuilder("date,title,amount\n");
        for (int i = 1; i <= 53; i++) csv.append("2024-02-01,Purchase ").append(i).append(",-").append(i).append('\n');
        String id = upload(f, csv.toString());
        map(f, id);
        assertThat(commit(f, id, 53, 0, 0).statusCode()).isEqualTo(202);
        var committed = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(call -> {
            Object result = call.callRealMethod();
            CommandExecutor.Intent intent = call.getArgument(0);
            if (intent.operation().equals("IMPORT_ROW") && committed.incrementAndGet() == 27)
                throw PlatformException.unavailable("SIMULATED_INTERRUPTION");
            return result;
        }).when(commands).execute(any(), any(), any());
        var lease = jobs.claim("IMPORT_COMMIT").orElseThrow();
        assertThatThrownBy(() -> imports.work(lease.payloadReference(), lease, "IMPORT_COMMIT"))
            .isInstanceOf(PlatformException.class);
        position(f, "622.00");
        imports.work(lease.payloadReference(), lease, "IMPORT_COMMIT");
        assertThat(jobs.complete(lease)).isTrue();
        position(f, "-431.00");
        assertThat(committed.get()).isEqualTo(53);
        assertThat(db.queryForObject("select count(distinct event_id) from import_row_receipts where import_id=?",
            Integer.class, UUID.fromString(id))).isEqualTo(53);
    }
    @Test void revokedConfirmedIdentityCannotPostInBackground()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10");map(f,id);assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);
        db.update("update identity_users set security_version=security_version+1 where id=?",f.b.actor);run("IMPORT_COMMIT");
        assertThat(db.queryForObject("select count(*) from financial_events where import_id=?",Integer.class,UUID.fromString(id))).isZero();assertThat(db.queryForObject("select state from imports where id=?",String.class,UUID.fromString(id))).isEqualTo("FAILED");assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
    }
    @Test void maximumPreviewIsBoundedAndDoesNotReserveOrPostCash()throws Exception{
        var f=fixture("PERSONAL");
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status->{
            db.execute("set local statement_timeout='120s'");
            db.execute("create temporary table import_capacity_fixture on commit drop as select gen_random_uuid() as id,gen_random_uuid() as revision,date '2024-01-01'+(n%366) as day from generate_series(1,9999) n");
            UUID w=UUID.fromString(f.w),account=UUID.fromString(f.a),category=UUID.fromString(f.expense);
            db.update("insert into financial_events(id,workspace_id,kind,current_revision_id,creator_user_id,source,command_id,operation_group_id) select id,?,'EXPENSE',revision,?,'MANUAL',id,id from import_capacity_fixture",w,f.b.actor);
            db.update("insert into event_revisions(id,workspace_id,event_id,revision_no,effective_date,title,amount,actor_user_id,kind) select revision,?,id,1,day,'Existing synthetic payment',0.10,?,'EXPENSE' from import_capacity_fixture",w,f.b.actor);
            db.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) select gen_random_uuid(),?,?,id,revision,-0.10,day from import_capacity_fixture",w,account);
            db.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,account_id) select gen_random_uuid(),?,id,revision,?,'CONSUMPTION',0.10,day,? from import_capacity_fixture",w,category,account);
            db.update("update usage_counters set active_event_count=10000 where workspace_id=?",w);
            db.execute("analyze financial_events");db.execute("analyze event_revisions");db.execute("analyze account_postings");db.execute("analyze report_effects");
        });
        position(f,"0.10");StringBuilder text=new StringBuilder("date,title,amount,padding1,padding2\n");
        for(int i=0;i<2000;i++){String prefix="2024-02-01,Expense "+i+",-1.25,";int remaining=CsvReader.MAX_BYTES-text.length();int length=i==1999?remaining:2621;int second=length-prefix.length()-2001;
            assertThat(second).isBetween(0,2000);text.append(prefix).append("x".repeat(1999)).append(',').append("y".repeat(second)).append('\n');}
        assertThat(text.length()).isEqualTo(CsvReader.MAX_BYTES);String id=upload(f,text.toString());
        long started=System.nanoTime();map(f,id);var previewTime=Duration.ofNanos(System.nanoTime()-started);assertThat(previewTime).isLessThan(Duration.ofSeconds(60));
        Files.writeString(Path.of("target/import-preview-performance.json"),json.writeValueAsString(Map.of("bytes",CsvReader.MAX_BYTES,"rows",2000,"existingEvents",10000,"previewMilliseconds",previewTime.toMillis())));
        var view=node(f.b.get(f.path(id)));assertThat(view.get("totalRows").asInt()).isEqualTo(2000);assertThat(rows(f,id).get("items")).hasSize(50);assertThat(rows(f,id).hasNonNull("nextCursor")).isTrue();position(f,"0.10");assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
        assertThat(db.queryForObject("select count(*) from financial_events where import_id=?",Integer.class,UUID.fromString(id))).isZero();
    }
    @Test void transferCreatesBothSidesAndOtherStatementLinksWithoutNewMoney()throws Exception{
        var f=fixture("PERSONAL");String other=saved(f.b,f.root()+"/accounts",Map.of("name","Savings","type","BANK","openingDate","2024-01-01","openingBalance","0")).get("id").asText();
        String id=upload(f,"date,title,amount\n2024-02-01,Transfer,-40");map(f,id);
        var decision=Map.of("rows",List.of(Map.of("rowNumber",1,"decision","IMPORT","overrides",Map.of("transferAccountId",other))));
        assertThat(f.b.write("PATCH",f.path(id)+"/decisions",decision,null,tag(f,id)).statusCode()).isEqualTo(200);
        assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");position(f,"960.00");
        var second=new Fixture(f.b,f.w,other,f.income,f.expense);position(second,"40.00");String event=rows(f,id).get("items").get(0).get("eventId").asText();
        String linked=upload(second,"date,title,amount\n2024-02-01,Transfer,40");map(second,linked);
        assertThat(rows(second,linked).get("items").get(0).get("candidates")).isNotEmpty();
        assertThat(f.b.write("PATCH",f.path(linked)+"/decisions",Map.of("rows",List.of(Map.of("rowNumber",1,"decision","LINK","existingEventId",event,"existingVersion",1))),null,tag(f,linked)).statusCode()).isEqualTo(200);
        assertThat(commit(second,linked,0,0,1).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");position(second,"40.00");
        assertThat(node(f.b.write("POST",f.path(linked)+"/undo-preview",null,null,null)).get("items")).isEmpty();
        assertThat(db.queryForObject("select count(*) from financial_events where source='CSV'",Integer.class)).isEqualTo(1);
    }
    @Test void failedWorkerRecoveryReleasesCapacityAndFencesLateCheckpoint()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10");map(f,id);assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);
        var lease=jobs.claim("IMPORT_COMMIT").orElseThrow();assertThat(jobs.fail(lease,false,"SIMULATED_FAILURE")).isTrue();
        assertThat(retention.recoverFailedJobs(20)).isEqualTo(1);assertThat(retention.recoverFailedJobs(20)).isZero();
        assertThat(node(f.b.get(f.path(id))).get("status").asText()).isEqualTo("FAILED");
        assertThatThrownBy(()->imports.work(lease.payloadReference(),lease,"IMPORT_COMMIT")).isInstanceOf(PlatformException.class);
        position(f,"1000.00");assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
    }
    @Test void onlyOneCommitPerAreaAndExpiredPendingRowsNeverPost()throws Exception{
        var f=fixture("PERSONAL");String first=upload(f,"date,title,amount\n2024-02-01,A,-10");map(f,first);
        String second=upload(f,"date,title,amount\n2024-02-02,B,-20");map(f,second);
        assertThat(commit(f,first,1,0,0).statusCode()).isEqualTo(202);
        var rejected=commit(f,second,1,0,0);assertThat(rejected.statusCode()).withFailMessage(rejected.body()).isEqualTo(409);assertThat(node(rejected).get("code").asText()).isEqualTo("IMPORT_ALREADY_COMMITTING");
        db.update("update imports set expires_at=? where id=?",java.sql.Timestamp.from(NOW.get().minusSeconds(1)),UUID.fromString(first));
        run("IMPORT_COMMIT");position(f,"1000.00");assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
        assertThat(commit(f,second,1,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");position(f,"980.00");
    }
    @Test void sharedPurchaseRequiresExplicitAllocationAndUpdatesBudgetThenUndoes()throws Exception{
        var f=fixture("HOUSEHOLD");String participant=db.queryForObject("select id::text from participants where workspace_id=? and user_id=?",String.class,UUID.fromString(f.w),f.b.actor);
        String budget=saved(f.b,f.root()+"/budgets",Map.of("categoryId",f.expense,"month","2024-02","limit","100")).get("id").asText();
        String id=upload(f,"date,title,amount\n2024-02-01,Shared groceries,-80");map(f,id);
        assertThat(rows(f,id).get("items").get(0).get("errors").toString()).contains("HOUSEHOLD_SPLIT_REQUIRED");assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(409);
        var shared=Map.of("date","2024-02-01","amount","80.00","title","Shared groceries","categoryId",f.expense,"payers",List.of(Map.of("sharedAccountId",f.a,"amount","80.00")),"split",Map.of("method","EQUAL","shares",List.of(Map.of("participantId",participant))));
        var response=f.b.write("PATCH",f.path(id)+"/decisions",Map.of("rows",List.of(Map.of("rowNumber",1,"decision","IMPORT","overrides",Map.of("household",shared)))),null,tag(f,id));assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(200);
        assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");position(f,"920.00");
        String event=rows(f,id).get("items").get(0).get("eventId").asText();var detail=node(f.b.get(f.root()+"/transactions/"+event));assertThat(detail.get("type").asText()).isEqualTo("HOUSEHOLD_EXPENSE");assertThat(detail.get("importId").asText()).isEqualTo(id);
        assertThat(node(f.b.get(f.root()+"/budgets?month=2024-02")).get(0).get("spent").asText()).isEqualTo("80.00");
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(event),"reason","Duplicate family statement"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(202);run("IMPORT_UNDO");position(f,"1000.00");
        assertThat(node(f.b.get(f.root()+"/budgets?month=2024-02")).get(0).get("spent").asText()).isEqualTo("0.00");
    }
    @Test void undoRechecksChangesAndDependenciesAfterConfirmation()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10\n2024-02-02,B,-20");map(f,id);assertThat(commit(f,id,2,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");
        var items=rows(f,id).get("items");String first=items.get(0).get("eventId").asText(),second=items.get(1).get("eventId").asText();
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(first,second),"reason","Wrong statement"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(202);
        var corrected=f.b.write("PATCH",f.root()+"/transactions/"+first,Map.of("title","Corrected expense","reason","Receipt checked"),null,"\"1\"");assertThat(corrected.statusCode()).withFailMessage(corrected.body()).isEqualTo(200);
        saved(f.b,f.root()+"/transactions/"+second+"/refunds",Map.of("date","2024-02-03","amount","5.00","accountId",f.a,"reason","Returned item"));
        run("IMPORT_UNDO");position(f,"975.00");assertThat(node(f.b.get(f.path(id))).get("status").asText()).isEqualTo("PARTIAL");
        for(var row:rows(f,id).get("items"))assertThat(row.get("undoOutcome").asText()).isEqualTo("BLOCKED");
    }
    @Test void cancellationAfterCommittedRowPreservesItsEffectAndPurgesOnlyDeletingOwners()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10\n2024-02-02,B,-20");map(f,id);assertThat(commit(f,id,2,0,0).statusCode()).isEqualTo(202);
        AtomicBoolean failOnce=new AtomicBoolean(true);doAnswer(call->{Object result=call.callRealMethod();CommandExecutor.Intent intent=call.getArgument(0);if(intent.operation().equals("IMPORT_ROW")&&failOnce.getAndSet(false))throw PlatformException.unavailable("SIMULATED_INTERRUPTION");return result;}).when(commands).execute(any(),any(),any());
        var lease=jobs.claim("IMPORT_COMMIT").orElseThrow();assertThatThrownBy(()->imports.work(lease.payloadReference(),lease,"IMPORT_COMMIT")).isInstanceOf(PlatformException.class);
        assertThat(f.b.write("POST",f.path(id)+"/cancellation",null,UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(200);imports.work(lease.payloadReference(),lease,"IMPORT_COMMIT");assertThat(jobs.complete(lease)).isTrue();position(f,"990.00");
        var view=node(f.b.get(f.path(id)));assertThat(view.get("importedRows").asInt()).isEqualTo(1);assertThat(view.get("cancelledRows").asInt()).isEqualTo(1);
        assertThatThrownBy(()->retention.purgePrivateData(f.b.actor,20)).isInstanceOf(IllegalStateException.class);db.update("update identity_users set status='DELETING' where id=?",f.b.actor);
        assertThat(retention.purgePrivateData(f.b.actor,20)).isTrue();assertThat(BLOBS).isEmpty();assertThat(db.queryForObject("select count(*) from imports",Integer.class)).isZero();
    }
    @Test void rowFilteringCursorsAndDecisionValidationStayScoped()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10\n2024-02-02,B,-20\nwrong,C,3");map(f,id);
        assertThat(node(f.b.get(f.path(id)+"/rows?status=REVIEW")).get("items")).hasSize(1);assertThat(f.b.get(f.path(id)+"/rows?status=unknown").statusCode()).isEqualTo(400);
        var page=node(f.b.get(f.path(id)+"/rows?status=IMPORT&limit=1"));String cursor=page.get("nextCursor").asText();assertThat(node(f.b.get(f.path(id)+"/rows?status=IMPORT&limit=1&cursor="+cursor)).get("items").get(0).get("rowNumber").asInt()).isEqualTo(2);
        assertThat(f.b.get(f.path(id)+"/rows?status=REVIEW&cursor="+cursor).statusCode()).isEqualTo(400);
        for(var invalid:List.of(Map.of("rowNumber",1,"decision","REVIEW"),Map.of("rowNumber",10,"decision","SKIP"),Map.of("rowNumber",1,"decision","LINK"))){assertThat(f.b.write("PATCH",f.path(id)+"/decisions",Map.of("rows",List.of(invalid)),null,tag(f,id)).statusCode()).isEqualTo(400);}
        var correction=Map.of("rowNumber",3,"decision","IMPORT","overrides",Map.of("date","2024-02-03","type","INCOME","amount","3","title","Corrected","categoryId",f.income));
        assertThat(f.b.write("PATCH",f.path(id)+"/decisions",Map.of("rows",List.of(correction)),null,tag(f,id)).statusCode()).isEqualTo(200);
        assertThat(f.b.get(f.path(id)+"/rows?status=IMPORT&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(commit(f,id,3,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");assertThat(node(f.b.get(f.path(id)+"/rows?status=IMPORTED")).get("items")).hasSize(3);position(f,"973.00");
    }
    @Test void capacityRefusalAndPostConfirmationAccountArchiveNeverLoseSuccessfulRows()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10");map(f,id);
        db.update("update usage_counters set active_event_count=10000 where workspace_id=?",UUID.fromString(f.w));assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(409);
        assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();db.update("update usage_counters set active_event_count=1 where workspace_id=?",UUID.fromString(f.w));
        assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);db.update("update accounts set archived=true where id=?",UUID.fromString(f.a));run("IMPORT_COMMIT");
        assertThat(node(f.b.get(f.path(id))).get("status").asText()).isEqualTo("PARTIAL");assertThat(rows(f,id).get("items").get(0).get("outcomeCode").asText()).isEqualTo("ACCOUNT_ARCHIVED");position(f,"1000.00");
        assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
    }
    @Test void uploadReplayIsStableAndAbuseLimitIsExplicit()throws Exception{
        var f=fixture("PERSONAL");String key=UUID.randomUUID().toString(),csv="date,title,amount\n2024-02-01,A,-10";var first=f.b.upload(f.w,f.a,csv,key);assertThat(first.statusCode()).isEqualTo(202);
        assertThat(node(f.b.upload(f.w,f.a,csv,key)).get("id")).isEqualTo(node(first).get("id"));assertThat(BLOBS).hasSize(1);
        assertThat(f.b.upload(f.w,f.a,csv+"0",key).statusCode()).isEqualTo(409);
        f.b.upload(f.w,f.a,csv,key);f.b.upload(f.w,f.a,csv,key);var limited=f.b.upload(f.w,f.a,csv,key);assertThat(limited.statusCode()).isEqualTo(429);assertThat(limited.headers().firstValue("Retry-After")).isPresent();
    }
    HttpResponse<String> decide(Fixture f,String id,Object row)throws Exception{return f.b.write("PATCH",f.path(id)+"/decisions",Map.of("rows",List.of(row)),null,tag(f,id));}
    @Test void mappingAndCorrectionsRejectInvalidFinancialChoicesWithoutChangingTheDraft()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10");
        assertThat(decide(f,id,Map.of("rowNumber",1,"decision","SKIP")).statusCode()).isEqualTo(409);
        var columns=new HashMap<String,Object>((Map<String,Object>)mapping(f).get("columns"));columns.put("amountColumn",3);
        assertThat(f.b.write("PUT",f.path(id)+"/mapping",Map.of("columns",columns),null,tag(f,id)).statusCode()).isEqualTo(400);
        columns.put("amountColumn",2);columns.put("delimiter","SEMICOLON");
        assertThat(node(f.b.write("PUT",f.path(id)+"/mapping",Map.of("columns",columns),null,tag(f,id))).get("code").asText()).isEqualTo("CSV_DELIMITER_CHANGED");
        map(f,id);
        for(var patch:List.of(Map.of("type","TRANSFER"),Map.of("title"," "),Map.of("date","2023-12-31"),Map.of("date","9999-12-31"),Map.of("categoryId",f.income),Map.of("transferAccountId",f.a))){
            var rejected=decide(f,id,Map.of("rowNumber",1,"decision","IMPORT","overrides",patch));assertThat(rejected.statusCode()).withFailMessage(rejected.body()).isEqualTo(400);
        }
        String target=saved(f.b,f.root()+"/accounts",Map.of("name","Later account","type","BANK","openingDate","2024-03-01","openingBalance","0")).get("id").asText();
        assertThat(decide(f,id,Map.of("rowNumber",1,"decision","IMPORT","overrides",Map.of("transferAccountId",target))).statusCode()).isEqualTo(400);
        db.update("update accounts set opening_date='2024-01-01',archived=true where id=?",UUID.fromString(target));
        assertThat(decide(f,id,Map.of("rowNumber",1,"decision","IMPORT","overrides",Map.of("transferAccountId",target))).statusCode()).isEqualTo(400);
        db.update("update accounts set archived=false where id=?",UUID.fromString(target));
        assertThat(decide(f,id,Map.of("rowNumber",1,"decision","IMPORT","overrides",Map.of("transferAccountId",target))).statusCode()).isEqualTo(200);
        assertThat(decide(f,id,Map.of("rowNumber",1,"decision","IMPORT","clearTransfer",true,"clearHousehold",true)).statusCode()).isEqualTo(200);
        assertThat(rows(f,id).get("items").get(0).get("values").hasNonNull("transferAccountId")).isFalse();
        var duplicate=Map.of("rowNumber",1,"decision","SKIP");assertThat(f.b.write("PATCH",f.path(id)+"/decisions",Map.of("rows",List.of(duplicate,duplicate)),null,tag(f,id)).statusCode()).isEqualTo(400);
        assertThat(decide(f,id,Map.of("rowNumber",1,"decision","LINK","existingEventId",UUID.randomUUID(),"existingVersion",1)).statusCode()).isEqualTo(409);
        assertThat(node(f.b.get(f.path(id))).get("toImport").asInt()).isEqualTo(1);position(f,"1000.00");
    }
    @Test void historyAndExpiredResultsStayPaginatedAndCannotBeEdited()throws Exception{
        var f=fixture("PERSONAL");String first=upload(f,"date,title,amount\n2024-02-01,A,-10\n2024-02-02,B,-20");map(f,first);assertThat(commit(f,first,2,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");
        String second=upload(f,"date,title,amount\n2024-02-03,C,-5");map(f,second);
        var history=node(f.b.get(f.root()+"/imports?limit=1"));assertThat(history.get("items")).hasSize(1);assertThat(history.hasNonNull("nextCursor")).isTrue();
        assertThat(node(f.b.get(f.root()+"/imports?limit=1&cursor="+history.get("nextCursor").asText())).get("items")).hasSize(1);
        String other=saved(f.b,"/workspaces",Map.of("kind","FREELANCE","name","Other area","timezone","Asia/Kolkata")).get("id").asText();
        assertThat(f.b.get("/workspaces/"+other+"/imports/"+first).statusCode()).isEqualTo(404);
        assertThat(f.b.get(f.root()+"/imports/"+UUID.randomUUID()).statusCode()).isEqualTo(404);
        db.update("update imports set expires_at=?",java.sql.Timestamp.from(NOW.get().minusSeconds(1)));assertThat(retention.expireBefore(NOW.get().plusSeconds(1),20)).isEqualTo(2);
        assertThat(node(f.b.get(f.path(second))).get("status").asText()).isEqualTo("EXPIRED");
        assertThat(f.b.write("PUT",f.path(second)+"/mapping",mapping(f),null,tag(f,second)).statusCode()).isEqualTo(410);
        var page=node(f.b.get(f.path(first)+"/rows?status=IMPORTED&limit=1"));assertThat(page.get("items")).hasSize(1);
        assertThat(node(f.b.get(f.path(first)+"/rows?status=IMPORTED&limit=1&cursor="+page.get("nextCursor").asText())).get("items").get(0).get("rowNumber").asInt()).isEqualTo(2);
        assertThat(node(f.b.get(f.path(first)+"/rows?status=FAILED")).get("items")).isEmpty();
        assertThat(f.b.write("POST",f.path(first)+"/cancellation",null,UUID.randomUUID().toString(),tag(f,first)).statusCode()).isEqualTo(200);
        assertThat(retention.expireBefore(NOW.get().minusSeconds(2),20)).isZero();position(f,"970.00");
    }
    @Test void undoSelectionAndFailedUndoRecoveryPreserveFinancialHistory()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,A,-10");map(f,id);
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(UUID.randomUUID()),"reason","Wrong import"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(409);
        assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);
        assertThat(f.b.write("PUT",f.path(id)+"/mapping",mapping(f),null,tag(f,id)).statusCode()).isEqualTo(409);run("IMPORT_COMMIT");
        String event=rows(f,id).get("items").get(0).get("eventId").asText();
        for(var selected:List.of(List.of(event,event),List.of(UUID.randomUUID().toString()))){assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",selected,"reason","Wrong import"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(400);}
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(event),"reason","Wrong import"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(202);
        assertThat(f.b.write("POST",f.path(id)+"/cancellation",null,UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(409);
        var lease=jobs.claim("IMPORT_UNDO").orElseThrow();assertThat(jobs.fail(lease,false,"SIMULATED_FAILURE")).isTrue();assertThat(retention.recoverFailedJobs(20)).isEqualTo(1);
        assertThat(rows(f,id).get("items").get(0).get("outcomeCode").asText()).isEqualTo("IMPORT_JOB_FAILED");position(f,"990.00");
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(event),"reason","Retry reviewed undo"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(202);run("IMPORT_UNDO");position(f,"1000.00");
        assertThat(node(f.b.write("POST",f.path(id)+"/undo-preview",null,null,null)).get("items").get(0).get("blockers").toString()).contains("IMPORTED_RECORD_CHANGED");
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(event),"reason","Already undone"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(409);
        for(int batch:List.of(0,1001)){assertThatThrownBy(()->retention.expireBefore(NOW.get(),batch)).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->retention.purgePrivateData(f.b.actor,batch)).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->retention.recoverFailedJobs(batch)).isInstanceOf(IllegalArgumentException.class);}
        assertThat(retention.purgePrivateData(UUID.randomUUID(),20)).isTrue();assertThat(retention.module()).isEqualTo("DATAEXCHANGE");
    }
    @Test void householdOwnershipTransferRevokesQueuedWorkAndKeepsUploaderContentPrivate()throws Exception{
        var f=fixture("HOUSEHOLD");var member=new Browser("nextowner");
        db.update("insert into memberships(workspace_id,user_id,role,status) values(?,?,'MEMBER','ACTIVE')",UUID.fromString(f.w),member.actor);
        db.update("insert into participants(id,workspace_id,user_id,kind) values(?,?,?,'ADULT')",UUID.randomUUID(),UUID.fromString(f.w),member.actor);
        String id=upload(f,"date,title,amount\n2024-02-01,Private salary,100");map(f,id);
        assertThat(member.get(f.path(id)).statusCode()).isEqualTo(403);assertThat(member.get(f.root()+"/imports").statusCode()).isEqualTo(403);
        assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);
        assertThat(f.b.post("/auth/reauthentication",Map.of("password",PASSWORD)).statusCode()).isEqualTo(200);
        var transfer=f.b.write("POST",f.root()+"/ownership-transfer",Map.of("newOwnerUserId",member.actor),UUID.randomUUID().toString(),f.b.get(f.root()).headers().firstValue("ETag").orElseThrow());
        assertThat(transfer.statusCode()).withFailMessage(transfer.body()).isEqualTo(200);
        assertThat(f.b.get(f.path(id)).statusCode()).isEqualTo(403);assertThat(member.get(f.path(id)).statusCode()).isEqualTo(404);
        assertThat(node(member.get(f.root()+"/imports")).get("items")).isEmpty();run("IMPORT_COMMIT");position(f,"1000.00");
        assertThat(db.queryForObject("select state from imports where id=?",String.class,UUID.fromString(id))).isEqualTo("FAILED");
        assertThat(db.queryForObject("select count(*) from capacity_reservations",Integer.class)).isZero();
        db.update("update identity_users set status='DELETING' where id=?",f.b.actor);assertThat(retention.purgePrivateData(f.b.actor,20)).isTrue();
        assertThat(db.queryForObject("select count(*) from imports where id=?",Integer.class,UUID.fromString(id))).isZero();
        assertThat(db.queryForObject("select count(*) from import_rows where import_id=?",Integer.class,UUID.fromString(id))).isZero();
        assertThat(db.queryForObject("select count(*) from workspaces where id=? and owner_user_id=?",Integer.class,UUID.fromString(f.w),member.actor)).isEqualTo(1);
        assertThat(node(member.get(f.root()+"/accounts/"+f.a)).get("position").asText()).isEqualTo("1000.00");
    }
    @Test void businessEnrichmentBlocksUndoWithoutChangingImportedCash()throws Exception{
        var f=fixture("FREELANCE");String id=upload(f,"date,title,amount\n2024-02-01,Equipment supplies,-100");map(f,id);assertThat(commit(f,id,1,0,0).statusCode()).isEqualTo(202);run("IMPORT_COMMIT");
        String event=rows(f,id).get("items").get(0).get("eventId").asText(),path=f.root()+"/transactions/"+event+"/business-classification";
        var body=Map.of("nature","OPERATING","businessUsePercent","50","taxReview","NEEDS_REVIEW","reason","Mixed business use");
        assertThat(f.b.write("PATCH",path,body,null,f.b.get(path).headers().firstValue("ETag").orElseThrow()).statusCode()).isEqualTo(200);
        var preview=node(f.b.write("POST",f.path(id)+"/undo-preview",null,null,null)).get("items").get(0);
        assertThat(preview.get("eligible").asBoolean()).isFalse();assertThat(preview.get("blockers").toString()).contains("BUSINESS_CLASSIFICATION_CHANGED");
        assertThat(f.b.write("POST",f.path(id)+"/undo",Map.of("eventIds",List.of(event),"reason","Wrong import"),UUID.randomUUID().toString(),tag(f,id)).statusCode()).isEqualTo(409);position(f,"900.00");
    }
    @Test void invalidDateRangesRemainRowErrorsWhenValidRowsShareTheFile()throws Exception{
        var f=fixture("PERSONAL");String id=upload(f,"date,title,amount\n2024-02-01,Valid,-10\n0001-01-01,Too early,-10\n9999-12-31,Future,-10\n+10000-01-01,Outside range,-10\n-0001-01-01,Negative year,-10");map(f,id);
        var view=node(f.b.get(f.path(id)));assertThat(view.get("status").asText()).isEqualTo("REVIEW_REQUIRED");assertThat(view.get("needsReviewRows").asInt()).isEqualTo(4);position(f,"1000.00");
        String invalid=upload(f,"date,title,amount\nnot-a-date,Invalid,-10");map(f,invalid);
        assertThat(node(f.b.get(f.path(invalid))).get("needsReviewRows").asInt()).isEqualTo(1);assertThat(rows(f,invalid).get("items").get(0).get("errors").toString()).contains("INVALID_DATE");
    }
}
