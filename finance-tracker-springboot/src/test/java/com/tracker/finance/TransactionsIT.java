package com.tracker.finance;

import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.modules.workspace.infrastructure.InvitationMail;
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
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.shared.money.Money;
import org.springframework.web.bind.annotation.*;
import static org.assertj.core.api.Assertions.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true"})
@Testcontainers @Import(TransactionsIT.Providers.class)
class TransactionsIT {
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("transaction_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/transaction-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean RateLimiter rates(JdbcTemplate jdbc,Clock clock){return new JdbcRateLimiter(jdbc,clock,new byte[32]);}
        @Bean ObjectCipher cipher(){return new ObjectCipher("test",Map.of("test",new byte[32]));}
        @Bean CursorCodec cursors(Clock clock){return new CursorCodec(new byte[32],clock);}
        @Bean EmailSender sender(){return message->{SENT.add(message);return "synthetic";};}
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired IdentityPasswords passwords;
    @Autowired JsonMapper json;
    @Autowired JobStore jobs;
    @Autowired InvitationMail mail;
    String hash;
    @BeforeEach void reset(){jdbc.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit cascade");SENT.clear();if(hash==null)hash=passwords.encode(PASSWORD);}
    class Browser {
        final UUID actor;
        final String email;
        final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        Browser(String name,boolean verified)throws Exception {
            actor=UUID.randomUUID();email=name+"@example.invalid";
            jdbc.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,email_verified_at,status) values (?,?,?,?,?,now(),?,?)",actor,email,name,name,hash,verified?java.sql.Timestamp.from(Instant.now()):null,verified?"ACTIVE":"PENDING_VERIFICATION");
            assertThat(write("POST","/auth/login",Map.of("identifier",email,"password",PASSWORD),null,null).statusCode()).isEqualTo(200);
        }
        HttpResponse<String> call(String method,String path,Object body,String key,String etag,String csrf)throws Exception {
            var r=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1"+path)).timeout(Duration.ofSeconds(25)).header("Origin",ORIGIN);
            if(body!=null)r.header("Content-Type","application/json");if(key!=null)r.header("Idempotency-Key",key);if(etag!=null)r.header("If-Match",etag);if(csrf!=null)r.header("X-CSRF-TOKEN",csrf);
            return client.send(r.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
        }
        HttpResponse<String> get(String path)throws Exception{return call("GET",path,null,null,null,null);}
        HttpResponse<String> write(String method,String path,Object body,String key,String etag)throws Exception {
            String csrf=node(get("/auth/csrf")).get("token").asText();return call(method,path,body,key,etag,csrf);
        }
        HttpResponse<String> post(String path,Object body)throws Exception{return write("POST",path,body,UUID.randomUUID().toString(),null);}
        void recent()throws Exception{assertThat(post("/auth/reauthentication",Map.of("password",PASSWORD)).statusCode()).isEqualTo(200);}
    }
    JsonNode node(HttpResponse<String> r){return json.readTree(r.body());}
    String create(Browser b,String kind)throws Exception {var r=b.post("/workspaces",Map.of("kind",kind,"name",kind+" area","timezone","Asia/Kolkata"));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r).get("id").asText();}
    String invite(Browser owner,String workspace,String email)throws Exception {
        var r=owner.post("/workspaces/"+workspace+"/invitations",Map.of("email",email));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r).get("id").asText();
    }
    String token(String email){
        Optional<JobStore.Lease> lease;while((lease=jobs.claim("INVITATION_MAIL")).isPresent()){mail.handle(lease.get().payloadReference(),lease.get());jobs.complete(lease.get());}
        String text=SENT.stream().filter(m->m.recipient().equals(email)).reduce((a,b)->b).orElseThrow().text();
        var matcher=java.util.regex.Pattern.compile("#token=([A-Za-z0-9_-]{43})").matcher(text);assertThat(matcher.find()).isTrue();return matcher.group(1);
    }
    void join(Browser owner,String workspace,Browser member)throws Exception {invite(owner,workspace,member.email);assertThat(member.post("/invitations/acceptance",Map.of("token",token(member.email),"acknowledgedSharedVisibility",true)).statusCode()).isEqualTo(200);}
    String etag(Browser b,String workspace)throws Exception{return b.get("/workspaces/"+workspace).headers().firstValue("ETag").orElseThrow();}
    String accounts(String w){return "/workspaces/"+w+"/accounts";}
    String categories(String w){return "/workspaces/"+w+"/categories";}
    JsonNode account(Browser b,String w,String name,String type,String amount,String date)throws Exception {
        var r=b.post(accounts(w),Map.of("name",name,"type",type,"openingBalance",amount,"openingDate",date));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r);
    }
    String tag(Browser b,String path)throws Exception{return b.get(path).headers().firstValue("ETag").orElseThrow();}
    UUID category(Browser b,String w,String type)throws Exception {for(var c:node(b.get(categories(w))))if(c.get("applicableTo").asText().equals(type))return UUID.fromString(c.get("id").asText());throw new IllegalStateException();}


    String transactions(String w){return "/workspaces/"+w+"/transactions";}
    String aid(JsonNode a){return a.get("id").asText();}
    Map<String,Object> movement(Browser b,String w,String a,String type,String amount,String date)throws Exception{return Map.of("type",type,"accountId",a,"categoryId",category(b,w,type),"amount",amount,"date",date,"title","Synthetic "+type);}
    JsonNode save(Browser b,String path,Object body)throws Exception{var r=b.post(path,body);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r);}
    void position(Browser b,String w,String a,String expected)throws Exception{assertThat(node(b.get(accounts(w)+"/"+a)).get("position").asText()).isEqualTo(expected);}
    HttpResponse<String> patch(Browser b,String path,Object body)throws Exception{return b.write("PATCH",path,body,null,tag(b,path));}
    HttpResponse<String> voided(Browser b,String path)throws Exception{return b.write("POST",path+"/void",Map.of("reason","Duplicate entry"),UUID.randomUUID().toString(),tag(b,path));}
    @Test void moneyExamplesAndRetryAreExact()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","5000","2024-01-01"));
        var body=movement(b,w,a,"INCOME","20000","2024-02-01");String key=UUID.randomUUID().toString();
        var first=b.write("POST",transactions(w),body,key,null);assertThat(first.statusCode()).withFailMessage(first.body()).isEqualTo(201);
        assertThat(node(b.write("POST",transactions(w),body,key,null)).get("id")).isEqualTo(node(first).get("id"));
        var expense=save(b,transactions(w),movement(b,w,a,"EXPENSE","750.25","2024-02-02"));position(b,w,a,"24249.75");
        String path=transactions(w)+"/"+aid(expense);assertThat(b.post(path+"/void-preview",null).statusCode()).isEqualTo(200);
        assertThat(voided(b,path).statusCode()).isEqualTo(200);position(b,w,a,"25000.00");assertThat(node(b.get(path)).get("status").asText()).isEqualTo("VOIDED");
        assertThat(voided(b,path).statusCode()).isEqualTo(409);
    }
    @Test void correctionsReclassifyAndPreserveFullHistory()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Cash","CASH","0","2024-01-01"));
        var e=save(b,transactions(w),movement(b,w,a,"EXPENSE","100","2024-02-01"));String path=transactions(w)+"/"+aid(e),etag=tag(b,path);
        assertThat(b.write("PATCH",path,Map.of("amount","120","reason","Correct receipt"),null,etag).statusCode()).isEqualTo(200);
        assertThat(b.write("PATCH",path,Map.of("amount","120","reason","Correct receipt"),null,etag).statusCode()).isEqualTo(412);position(b,w,a,"-120.00");
        var change=new HashMap<String,Object>();change.put("type","INCOME");change.put("categoryId",category(b,w,"INCOME"));change.put("notes",null);change.put("title","Salary corrected");change.put("date","2024-02-02");change.put("accountId",a);change.put("reason","Reclassify");
        var r=patch(b,path,change);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);position(b,w,a,"120.00");
        assertThat(node(r).get("notes").isNull()).isTrue();
        var history=node(b.get(path+"/history?limit=1"));assertThat(history.get("items").get(0).get("type").asText()).isEqualTo("INCOME");
        String cursor=URLEncoder.encode(history.get("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8);
        assertThat(node(b.get(path+"/history?cursor="+cursor)).get("items").size()).isEqualTo(2);
        assertThat(b.get(path+"/history?cursor=bad").statusCode()).isEqualTo(400);
        assertThat(patch(b,path,Map.of("reason","No fields")).statusCode()).isEqualTo(400);
        assertThat(b.write("PATCH",path,Map.of("title","Updated","reason","Missing version"),null,null).statusCode()).isEqualTo(428);
    }
    @Test void refundsUseActualDateOriginalCategoryAndRestoreCapacityOnVoid()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Cash","CASH","0","2024-01-01"));
        var e=save(b,transactions(w),movement(b,w,a,"EXPENSE","1000","2024-10-01"));String path=transactions(w)+"/"+aid(e);
        var refund=save(b,path+"/refunds",Map.of("date","2024-11-01","amount","250","reason","Partial return"));position(b,w,a,"-750.00");
        assertThat(refund.get("reportEffects").get(0).get("signedAmount").asText()).isEqualTo("-250.00");
        assertThat(jdbc.queryForObject("select sum(signed_amount) from report_effects where effective_date='2024-10-01'",java.math.BigDecimal.class)).isEqualByComparingTo("1000.00");
        assertThat(node(b.get(path)).get("refundableAmount").asText()).isEqualTo("750.00");
        assertThat(patch(b,path,Map.of("amount","2000","reason","Unsafe")).statusCode()).isEqualTo(409);
        assertThat(node(b.post(path+"/void-preview",null)).get("allowed").asBoolean()).isFalse();assertThat(voided(b,path).statusCode()).isEqualTo(409);
        assertThat(b.post(path+"/refunds",Map.of("date","2024-11-01","amount","751","reason","Over")).statusCode()).isEqualTo(409);
        assertThat(b.post(path+"/refunds",Map.of("date","2024-09-01","amount","1","reason","Too early")).statusCode()).isEqualTo(400);
        assertThat(b.post(path+"/refunds",Map.of("date","2024-11-01","amount","1","reason","Malformed shared allocation","householdRefund",Map.of())).statusCode()).isEqualTo(400);
        assertThat(b.post(path+"/refunds",Map.of("date","2024-11-01","amount","1","reason","Wrong workflow","householdRefund",Map.of("payerReturns",List.of(Map.of("originalPayerRowId",UUID.randomUUID(),"amount","1")),"shareReductions",List.of(Map.of("participantId",UUID.randomUUID(),"amount","1"))))).statusCode()).isEqualTo(409);
        assertThat(voided(b,transactions(w)+"/"+aid(refund)).statusCode()).isEqualTo(200);
        assertThat(node(b.get(path)).get("refundableAmount").asText()).isEqualTo("1000.00");
        var second=save(b,path+"/refunds",Map.of("accountId",a,"date","2024-11-02","amount","1000","notes","Returned","reason","Full return"));
        assertThat(node(b.get(path)).get("availableActions").toString()).doesNotContain("REFUND");
        assertThat(patch(b,transactions(w)+"/"+aid(second),Map.of("amount","2","reason","Wrong endpoint")).statusCode()).isEqualTo(409);
    }
    @Test void transfersAndCardPayoffsHaveNoReportEffects()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","5000","2024-01-01")),c=aid(account(b,w,"Card","CREDIT_CARD","0","2024-01-01"));
        save(b,transactions(w),movement(b,w,c,"EXPENSE","1000","2024-02-01"));
        var e=save(b,"/workspaces/"+w+"/transfers",Map.of("fromAccountId",a,"toAccountId",c,"amount","1000","date","2024-02-02"));position(b,w,c,"0.00");position(b,w,a,"4000.00");
        assertThat(e.get("reportEffects").size()).isZero();String transfer="/workspaces/"+w+"/transfers/"+aid(e),path=transactions(w)+"/"+aid(e);
        assertThat(b.write("PATCH",transfer,Map.of("amount","900","reason","Correct payment"),null,tag(b,path)).statusCode()).isEqualTo(200);position(b,w,c,"-100.00");
        var change=new HashMap<String,Object>();change.put("fromAccountId",c);change.put("toAccountId",a);change.put("date","2024-02-03");change.put("notes",null);change.put("reason","Reverse direction");
        assertThat(b.write("PATCH",transfer,change,null,tag(b,path)).statusCode()).isEqualTo(200);
        assertThat(b.write("PATCH",transfer,Map.of("reason","Empty"),null,tag(b,path)).statusCode()).isEqualTo(400);
        assertThat(voided(b,path).statusCode()).isEqualTo(200);position(b,w,c,"-1000.00");position(b,w,a,"5000.00");
        assertThat(b.post("/workspaces/"+w+"/transfers",Map.of("fromAccountId",a,"toAccountId",a,"amount","1","date","2024-02-02")).statusCode()).isEqualTo(400);
    }
    @Test void ownedTransfersRequireBothAreasAndWholeGroupCorrections()throws Exception{
        var b=new Browser("owner",true);var other=new Browser("other",true);String w=create(b,"PERSONAL"),f=create(b,"FREELANCE"),a=aid(account(b,w,"Bank","BANK","100","2024-01-01")),c=aid(account(b,f,"Business","BANK","0","2024-01-01"));
        var body=Map.of("fromWorkspaceId",w,"toWorkspaceId",f,"fromAccountId",a,"toAccountId",c,"date","2024-02-01","amount","25");
        var g=save(b,"/owned-area-transfers",body);String path="/owned-area-transfers/"+aid(g);position(b,w,a,"75.00");position(b,f,c,"25.00");
        assertThat(other.get(path).statusCode()).isEqualTo(404);
        assertThat(voided(b,transactions(w)+"/"+g.get("from").get("id").asText()).statusCode()).isEqualTo(409);
        assertThat(patch(b,path,Map.of("amount","30","reason","Correct amount")).statusCode()).isEqualTo(200);
        var change=new HashMap<String,Object>();change.put("date","2024-02-02");change.put("notes",null);change.put("reason","Correct date");assertThat(patch(b,path,change).statusCode()).isEqualTo(200);
        assertThat(patch(b,path,Map.of("reason","Empty")).statusCode()).isEqualTo(400);
        String key=UUID.randomUUID().toString(),etag=tag(b,path);var voidBody=Map.of("reason","Cancel movement");
        assertThat(b.write("POST",path+"/void",voidBody,key,etag).statusCode()).isEqualTo(200);assertThat(b.write("POST",path+"/void",voidBody,key,etag).statusCode()).isEqualTo(200);
        position(b,w,a,"100.00");position(b,f,c,"0.00");assertThat(voided(b,path).statusCode()).isEqualTo(409);
        assertThat(b.post("/owned-area-transfers",Map.of("fromWorkspaceId",w,"toWorkspaceId",w,"fromAccountId",a,"toAccountId",c,"date","2024-02-01","amount","1")).statusCode()).isEqualTo(400);
    }
    @Test void reconciliationPreviewIsReadOnlyAndCommitIsVersioned()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","100","2024-01-01")),path=accounts(w)+"/"+a;
        var statement=Map.of("statementDate","2024-02-01","statementBalance","80");var preview=b.write("POST",path+"/reconciliation-preview",statement,null,null);
        assertThat(preview.statusCode()).withFailMessage(preview.body()).isEqualTo(200);assertThat(node(preview).get("difference").asText()).isEqualTo("-20.00");position(b,w,a,"100.00");
        var body=Map.of("statementDate","2024-02-01","statementBalance","80","reason","Statement discrepancy");String key=UUID.randomUUID().toString(),etag=tag(b,path);
        var r=b.write("POST",path+"/reconciliations",body,key,etag);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);position(b,w,a,"80.00");
        assertThat(b.write("POST",path+"/reconciliations",body,key,etag).statusCode()).isEqualTo(201);assertThat(b.write("POST",path+"/reconciliations",body,UUID.randomUUID().toString(),etag).statusCode()).isEqualTo(412);
        var zero=b.write("POST",path+"/reconciliations",body,UUID.randomUUID().toString(),tag(b,path));assertThat(node(zero).get("adjustmentEventId").isNull()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from report_effects",Integer.class)).isZero();
        assertThat(voided(b,transactions(w)+"/"+node(r).get("adjustmentEventId").asText()).statusCode()).isEqualTo(200);position(b,w,a,"100.00");
        for(String day:List.of("2023-01-01","9999-01-01"))assertThat(b.post(path+"/reconciliation-preview",Map.of("statementDate",day,"statementBalance","0")).statusCode()).isEqualTo(400);
        assertThat(patch(b,path,Map.of("archived",true)).statusCode()).isEqualTo(200);assertThat(b.post(path+"/reconciliation-preview",statement).statusCode()).isEqualTo(409);
    }
    @Test void invalidMoneyAndDatesNeverWrite()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));
        for(Object amount:List.of(1,"0","-1","1e2","1.001","1000000000")){var body=new HashMap<>(movement(b,w,a,"INCOME","1","2024-02-01"));body.put("amount",amount);assertThat(b.post(transactions(w),body).statusCode()).isEqualTo(400);}
        for(String day:List.of("2024-02-30","9999-01-01","2024-1-1"))assertThat(b.post(transactions(w),movement(b,w,a,"INCOME","1",day)).statusCode()).isEqualTo(400);
        var body=new HashMap<>(movement(b,w,a,"INCOME","1","2024-02-01"));body.put("unexpected",true);assertThat(b.post(transactions(w),body).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(1);
    }
    @Test void filtersCursorsAndTenantBoundaries()throws Exception{
        var b=new Browser("owner",true);var other=new Browser("other",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));
        for(int i=0;i<3;i++)save(b,transactions(w),movement(b,w,a,"INCOME","1","2024-02-01"));
        String filter="?from=2024-02-01&to=2024-02-28&accountId="+a+"&categoryId="+category(b,w,"INCOME")+"&type=INCOME&source=MANUAL&q=Synthetic&limit=2";
        var page=node(b.get(transactions(w)+filter));assertThat(page.get("items").size()).isEqualTo(2);String cursor=URLEncoder.encode(page.get("nextCursor").asText(),java.nio.charset.StandardCharsets.UTF_8);
        assertThat(node(b.get(transactions(w)+filter+"&cursor="+cursor)).get("items").size()).isEqualTo(1);
        assertThat(b.get(transactions(w)+filter.replace("q=Synthetic","q=Other")+"&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(other.get(transactions(w)+filter).statusCode()).isEqualTo(404);
        for(String invalid:List.of("from=2020-01-01&to=2024-01-01","from=2024-02-02&to=2024-01-01","q="+"x".repeat(101),"type=BAD","source=BAD","limit=101","participantId="+UUID.randomUUID(),"clientId="+UUID.randomUUID(),"cursor=bad","accountId="+UUID.randomUUID(),"categoryId="+UUID.randomUUID()))assertThat(b.get(transactions(w)+"?"+invalid).statusCode()).isIn(400,404);
        assertThat(node(b.get(transactions(w))).get("items").size()).isZero();
        assertThat(b.get(transactions(w)+"/"+UUID.randomUUID()).statusCode()).isEqualTo(404);
        assertThat(b.get(transactions(w)+filter.replace("q=Synthetic","q=%25")).statusCode()).isEqualTo(200);
    }
    @Test void householdAndFutureLinkedRecordsFailClosed()throws Exception{
        var b=new Browser("owner",true);var member=new Browser("member",true);String w=create(b,"HOUSEHOLD"),a=aid(account(b,w,"Joint","BANK","0","2024-01-01"));join(b,w,member);
        assertThat(b.post(transactions(w),movement(b,w,a,"EXPENSE","10","2024-02-01")).statusCode()).isEqualTo(409);
        var first=save(b,transactions(w),movement(b,w,a,"INCOME","10","2024-02-01"));String path=transactions(w)+"/"+aid(first);
        assertThat(member.get(path).statusCode()).isEqualTo(200);assertThat(member.post(path+"/void-preview",null).statusCode()).isEqualTo(403);
        assertThat(member.post(transactions(w),movement(b,w,a,"INCOME","10","2024-02-01")).statusCode()).isEqualTo(403);
        var second=save(b,transactions(w),movement(b,w,a,"INCOME","10","2024-02-02"));
        jdbc.update("insert into event_links values(?,?,?,'INVOICE_RECEIPT',?)",UUID.fromString(w),UUID.fromString(aid(first)),UUID.fromString(aid(second)),UUID.randomUUID());
        assertThat(patch(b,path,Map.of("amount","20","reason","Linked")).statusCode()).isEqualTo(409);assertThat(voided(b,path).statusCode()).isEqualTo(409);
        assertThat(node(b.get(path)).get("blockers").size()).isEqualTo(1);
    }

    @Test void concurrentRefundsCannotExceedThePurchaseAndClosureSlotsRemainAvailable()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));
        var e=save(b,transactions(w),movement(b,w,a,"EXPENSE","100","2024-02-01"));String path=transactions(w)+"/"+aid(e);
        String csrf=node(b.get("/auth/csrf")).get("token").asText();var body=Map.of("date","2024-02-02","amount","60","reason","Concurrent refund");
        try(var pool=Executors.newFixedThreadPool(2)){
            var one=pool.submit(()->b.call("POST",path+"/refunds",body,UUID.randomUUID().toString(),null,csrf));
            var two=pool.submit(()->b.call("POST",path+"/refunds",body,UUID.randomUUID().toString(),null,csrf));
            assertThat(List.of(one.get().statusCode(),two.get().statusCode())).containsExactlyInAnyOrder(201,409);
        }
        jdbc.update("update usage_counters set active_event_count=10000 where workspace_id=?",UUID.fromString(w));
        assertThat(b.post(transactions(w),movement(b,w,a,"INCOME","1","2024-02-02")).statusCode()).isEqualTo(409);
        assertThat(b.post(path+"/refunds",Map.of("date","2024-02-02","amount","20","reason","Closure")).statusCode()).isEqualTo(201);
        jdbc.update("update usage_counters set active_event_count=11000 where workspace_id=?",UUID.fromString(w));
        assertThat(b.post(path+"/refunds",Map.of("date","2024-02-02","amount","20","reason","Exhausted")).statusCode()).isEqualTo(409);
    }
    @Test void archivedCategoryRefundAndLargeDerivedAdjustment()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","999999999.99","2024-01-01"));
        var c=save(b,categories(w),Map.of("name","Old category","applicableTo","EXPENSE"));
        var body=new HashMap<>(movement(b,w,a,"EXPENSE","100","2024-02-01"));body.put("categoryId",aid(c));var e=save(b,transactions(w),body);
        assertThat(b.write("PATCH",categories(w)+"/"+aid(c),Map.of("archived",true),null,"\"1\"").statusCode()).isEqualTo(200);
        save(b,transactions(w)+"/"+aid(e)+"/refunds",Map.of("date","2024-02-02","amount","100","reason","Historical category"));
        save(b,transactions(w),movement(b,w,a,"INCOME","999999999.99","2024-02-01"));
        String path=accounts(w)+"/"+a;var r=b.write("POST",path+"/reconciliations",Map.of("statementDate","2024-02-02","statementBalance","-999999999.99","reason","Large derived difference"),UUID.randomUUID().toString(),tag(b,path));
        assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);assertThat(node(r).get("difference").asText()).isEqualTo("-2999999999.97");position(b,w,a,"-999999999.99");
    }
    @Test void ownedFailureRollsBackBothSidesAndRejectsSharedAreas()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),f=create(b,"FREELANCE"),h=create(b,"HOUSEHOLD"),a=aid(account(b,w,"Bank","BANK","10","2024-01-01")),c=aid(account(b,f,"Business","BANK","0","2024-01-01"));
        jdbc.update("update usage_counters set active_event_count=10000 where workspace_id=?",UUID.fromString(f));
        var body=Map.of("fromWorkspaceId",w,"toWorkspaceId",f,"fromAccountId",a,"toAccountId",c,"date","2024-02-01","amount","5");
        assertThat(b.post("/owned-area-transfers",body).statusCode()).isEqualTo(409);position(b,w,a,"10.00");position(b,f,c,"0.00");assertThat(jdbc.queryForObject("select count(*) from transfer_groups",Integer.class)).isZero();
        assertThat(b.post("/owned-area-transfers",Map.of("fromWorkspaceId",w,"toWorkspaceId",h,"fromAccountId",a,"toAccountId",c,"date","2024-02-01","amount","1")).statusCode()).isEqualTo(409);
    }
}
