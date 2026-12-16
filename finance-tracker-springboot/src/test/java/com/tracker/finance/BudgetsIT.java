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
@Testcontainers @Import(BudgetsIT.Providers.class)
class BudgetsIT {
    static volatile boolean FAIL_THRESHOLD=false;
    static final java.util.concurrent.atomic.AtomicReference<Instant> NOW=new java.util.concurrent.atomic.AtomicReference<>(Instant.now());
    static class ReportClock extends Clock {
        private final ZoneId zone;ReportClock(ZoneId zone){this.zone=zone;}
        @Override public ZoneId getZone(){return zone;}
        @Override public Clock withZone(ZoneId zone){return new ReportClock(zone);}
        @Override public Instant instant(){return NOW.get();}
    }
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("budget_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/budget-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary OutboxWriter budgetOutbox(JdbcTemplate jdbc){var delegate=new JdbcOutboxWriter(jdbc);return (type,id,version,payload)->{if(FAIL_THRESHOLD&&type.equals("BUDGET_THRESHOLD_CROSSED"))throw new IllegalStateException("Synthetic budget outbox failure");delegate.append(type,id,version,payload);};}
        @Bean @Primary Clock reportClock(){return new ReportClock(ZoneOffset.UTC);}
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
    @BeforeEach void reset(){FAIL_THRESHOLD=false;NOW.set(Instant.now());jdbc.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit cascade");SENT.clear();if(hash==null)hash=passwords.encode(PASSWORD);}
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

    String budgets(String w){return "/workspaces/"+w+"/budgets";}
    JsonNode budget(Browser b,String w,UUID category,String month,String limit)throws Exception{return save(b,budgets(w),Map.of("categoryId",category,"month",month,"limit",limit));}
    JsonNode listed(Browser b,String w,String month)throws Exception{var r=b.get(budgets(w)+"?month="+month);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);return node(r);}
    long crossings(){return jdbc.queryForObject("select count(*) from budget_threshold_crossings",Long.class);}
    long notices(){return jdbc.queryForObject("select count(*) from outbox_events where event_type='BUDGET_THRESHOLD_CROSSED'",Long.class);}
    void progress(JsonNode b,String spent,String remaining,String state){assertThat(b.get("spent").asText()).isEqualTo(spent);assertThat(b.get("remaining").asText()).isEqualTo(remaining);assertThat(b.get("state").asText()).isEqualTo(state);}
    JsonNode expense(Browser b,String w,String account,String amount,String date)throws Exception{return save(b,transactions(w),movement(b,w,account,"EXPENSE",amount,date));}
    @Test void moneyBudgetOneThresholdReachedAndExceededReconcileToReports()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));var budget=budget(b,w,category(b,w,"EXPENSE"),"2024-02","1000");
        assertThat(budget.get("month").asText()).isEqualTo("2024-02");assertThat(budget.get("percentUsed").asText()).isEqualTo("0.00");assertThat(crossings()).isZero();
        expense(b,w,a,"800","2024-02-01");progress(listed(b,w,"2024-02").get(0),"800.00","200.00","BELOW");assertThat(crossings()).isEqualTo(1);assertThat(notices()).isEqualTo(1);
        expense(b,w,a,"200","2024-02-02");progress(listed(b,w,"2024-02").get(0),"1000.00","0.00","REACHED");
        expense(b,w,a,"0.01","2024-02-03");var current=listed(b,w,"2024-02").get(0);progress(current,"1000.01","-0.01","EXCEEDED");assertThat(current.get("version").asLong()).isEqualTo(1);assertThat(notices()).isEqualTo(1);
        var report=node(b.get("/workspaces/"+w+"/reports/summary?from=2024-02-01&to=2024-02-29"));assertThat(report.get("consumption").get("amount").asText()).isEqualTo(current.get("spent").asText());
        assertThat(jdbc.queryForObject("select spent_amount from budget_threshold_crossings",java.math.BigDecimal.class)).isEqualByComparingTo("800");
    }
    @Test void lateCreatedBudgetAndActualDateRefundIncludeExistingSpending()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));var purchase=expense(b,w,a,"1000","2024-10-02");
        var october=budget(b,w,category(b,w,"EXPENSE"),"2024-10","1000");progress(october,"1000.00","0.00","REACHED");assertThat(crossings()).isEqualTo(1);
        var november=budget(b,w,category(b,w,"EXPENSE"),"2024-11","0");progress(november,"0.00","0.00","REACHED");assertThat(november.get("percentUsed").isNull()).isTrue();assertThat(crossings()).isEqualTo(1);
        save(b,transactions(w)+"/"+aid(purchase)+"/refunds",Map.of("amount","250","date","2024-11-02","reason","Return"));
        progress(listed(b,w,"2024-10").get(0),"1000.00","0.00","REACHED");var refunded=listed(b,w,"2024-11").get(0);progress(refunded,"-250.00","250.00","BELOW");assertThat(refunded.get("percentUsed").isNull()).isTrue();
        expense(b,w,a,"250.01","2024-11-03");progress(listed(b,w,"2024-11").get(0),"0.01","-0.01","EXCEEDED");assertThat(crossings()).isEqualTo(2);
    }
    @Test void duplicateCreateRaceAndReceiptReplayProduceOneBudget()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");var body=Map.of("categoryId",category(b,w,"EXPENSE"),"month","2024-02","limit","1000");String csrf=node(b.get("/auth/csrf")).get("token").asText(),key=UUID.randomUUID().toString();
        try(var pool=Executors.newFixedThreadPool(2)){
            var one=pool.submit(()->b.call("POST",budgets(w),body,key,null,csrf));var two=pool.submit(()->b.call("POST",budgets(w),body,UUID.randomUUID().toString(),null,csrf));
            assertThat(List.of(one.get().statusCode(),two.get().statusCode())).containsExactlyInAnyOrder(201,409);
        }
        assertThat(listed(b,w,"2024-02").size()).isEqualTo(1);
        var march=Map.of("categoryId",category(b,w,"EXPENSE"),"month","2024-03","limit","100");String replayKey=UUID.randomUUID().toString();
        var first=b.write("POST",budgets(w),march,replayKey,null);var retry=b.write("POST",budgets(w),march,replayKey,null);assertThat(first.statusCode()).isEqualTo(201);assertThat(node(retry).get("id")).isEqualTo(node(first).get("id"));
        assertThat(b.write("POST",budgets(w),Map.of("categoryId",category(b,w,"EXPENSE"),"month","2024-03","limit","101"),replayKey,null).statusCode()).isEqualTo(409);
    }
    @Test void categoryMonthCorrectionAndVoidUpdateBothAffectedBudgetsAtomically()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));UUID first=category(b,w,"EXPENSE");var second=save(b,categories(w),Map.of("name","Second","applicableTo","EXPENSE"));
        budget(b,w,first,"2024-02","100");budget(b,w,UUID.fromString(aid(second)),"2024-03","200");var body=new HashMap<>(movement(b,w,a,"EXPENSE","90","2024-02-01"));body.put("categoryId",first);var entry=save(b,transactions(w),body);assertThat(crossings()).isEqualTo(1);
        assertThat(patch(b,transactions(w)+"/"+aid(entry),Map.of("categoryId",aid(second),"date","2024-03-01","amount","180","reason","Correct receipt")).statusCode()).isEqualTo(200);
        progress(listed(b,w,"2024-02").get(0),"0.00","100.00","BELOW");progress(listed(b,w,"2024-03").get(0),"180.00","20.00","BELOW");assertThat(crossings()).isEqualTo(2);
        assertThat(voided(b,transactions(w)+"/"+aid(entry)).statusCode()).isEqualTo(200);progress(listed(b,w,"2024-03").get(0),"0.00","200.00","BELOW");assertThat(crossings()).isEqualTo(2);
    }
    @Test void refundRecrossingAndThresholdChangesNeverRepeatTheSameNotice()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));var budget=budget(b,w,category(b,w,"EXPENSE"),"2024-02","1000");var e=expense(b,w,a,"800","2024-02-01");
        save(b,transactions(w)+"/"+aid(e)+"/refunds",Map.of("amount","200","date","2024-02-02","reason","Return"));expense(b,w,a,"200","2024-02-03");assertThat(notices()).isEqualTo(1);
        String path=budgets(w)+"/"+aid(budget);assertThat(b.write("PATCH",path,Map.of("alertThresholdPercent",90),null,"\"1\"").statusCode()).isEqualTo(200);
        expense(b,w,a,"100","2024-02-04");assertThat(notices()).isEqualTo(2);assertThat(jdbc.queryForList("select threshold_percent from budget_threshold_crossings order by threshold_percent",Integer.class)).containsExactly(80,90);
        assertThat(b.write("PATCH",path,Map.of("alertThresholdPercent",80),null,"\"2\"").statusCode()).isEqualTo(200);assertThat(notices()).isEqualTo(2);
    }
    @Test void disablingAndReenablingOrLoweringLimitHasExplicitCrossingBehavior()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));var budget=budget(b,w,category(b,w,"EXPENSE"),"2024-02","1000");String path=budgets(w)+"/"+aid(budget);
        assertThat(b.write("PATCH",path,Map.of("alertsEnabled",false),null,"\"1\"").statusCode()).isEqualTo(200);expense(b,w,a,"900","2024-02-01");assertThat(crossings()).isZero();
        var enabled=b.write("PATCH",path,Map.of("alertsEnabled",true),null,"\"2\"");assertThat(enabled.statusCode()).isEqualTo(200);assertThat(crossings()).isEqualTo(1);
        assertThat(b.write("PATCH",path,Map.of("limit","2000","alertThresholdPercent",100),null,"\"3\"").statusCode()).isEqualTo(200);assertThat(crossings()).isEqualTo(1);
        assertThat(b.write("PATCH",path,Map.of("limit","800"),null,"\"4\"").statusCode()).isEqualTo(200);assertThat(crossings()).isEqualTo(2);progress(listed(b,w,"2024-02").get(0),"900.00","-100.00","EXCEEDED");
        assertThat(jdbc.queryForList("select cause from budget_threshold_crossings",String.class)).containsOnly("BUDGET_UPDATED");
    }
    @Test void versionsDeletionAndArchivedCategoryMetadataArePreserved()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));var cat=save(b,categories(w),Map.of("name","Food","applicableTo","EXPENSE"));var v=budget(b,w,UUID.fromString(aid(cat)),"2024-02","10");String path=budgets(w)+"/"+aid(v);
        var body=new HashMap<>(movement(b,w,a,"EXPENSE","10","2024-02-01"));body.put("categoryId",aid(cat));save(b,transactions(w),body);
        assertThat(b.write("PATCH",categories(w)+"/"+aid(cat),Map.of("name","Groceries","archived",true),null,"\"1\"").statusCode()).isEqualTo(200);var current=listed(b,w,"2024-02").get(0);assertThat(current.get("categoryName").asText()).isEqualTo("Groceries");assertThat(current.get("categoryArchived").asBoolean()).isTrue();
        assertThat(b.write("PATCH",path,Map.of("limit","20"),null,null).statusCode()).isEqualTo(428);assertThat(b.write("PATCH",path,Map.of("limit","20"),null,"\"99\"").statusCode()).isEqualTo(412);
        assertThat(b.write("PATCH",path,Map.of("limit","20"),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(b.write("DELETE",path,null,null,"\"1\"").statusCode()).isEqualTo(412);assertThat(b.write("DELETE",path,null,null,"\"2\"").statusCode()).isEqualTo(204);
        assertThat(listed(b,w,"2024-02").size()).isZero();assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(2);assertThat(crossings()).isEqualTo(1);
        assertThat(b.write("PATCH",path,Map.of("limit","1"),null,"\"3\"").statusCode()).isEqualTo(404);
        assertThatThrownBy(()->jdbc.update("update budget_threshold_crossings set spent_amount=0")).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void deletedBudgetCanBeRecreatedButOldReceiptCannotResurrectIt()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));UUID c=category(b,w,"EXPENSE");
        expense(b,w,a,"8","2024-02-01");var body=Map.of("categoryId",c,"month","2024-02","limit","10");String key=UUID.randomUUID().toString();
        var old=node(b.write("POST",budgets(w),body,key,null));assertThat(notices()).isEqualTo(1);
        assertThat(b.write("DELETE",budgets(w)+"/"+aid(old),null,null,"\"1\"").statusCode()).isEqualTo(204);
        assertThat(b.write("POST",budgets(w),body,key,null).statusCode()).isEqualTo(404);assertThat(listed(b,w,"2024-02").size()).isZero();
        var replacement=budget(b,w,c,"2024-02","10");assertThat(aid(replacement)).isNotEqualTo(aid(old));assertThat(notices()).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from monthly_budgets where deleted_at is not null",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(2);
    }
    @Test void validationRejectsAmbiguousMonthsMoneyThresholdsAndWrongCategories()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),other=create(b,"FREELANCE");UUID c=category(b,w,"EXPENSE");
        for(String month:List.of("2024-2","2024-02-01","0000-01","2024-13"," 2024-02"))assertThat(b.post(budgets(w),Map.of("categoryId",c,"month",month,"limit","1")).statusCode()).isEqualTo(400);
        for(Object amount:List.of("-1","1.001","1e2","1000000000",1.0))assertThat(b.post(budgets(w),Map.of("categoryId",c,"month","2024-02","limit",amount)).statusCode()).isEqualTo(400);
        for(Object threshold:List.of(0,101,80.5,"80"))assertThat(b.post(budgets(w),Map.of("categoryId",c,"month","2024-02","limit","1","alertThresholdPercent",threshold)).statusCode()).isEqualTo(400);
        assertThat(b.post(budgets(w),Map.of("categoryId",category(b,w,"INCOME"),"month","2024-02","limit","1")).statusCode()).isEqualTo(400);
        assertThat(b.post(budgets(w),Map.of("categoryId",category(b,other,"EXPENSE"),"month","2024-02","limit","1")).statusCode()).isEqualTo(404);
        var archived=save(b,categories(w),Map.of("name","Archived","applicableTo","EXPENSE"));assertThat(b.write("PATCH",categories(w)+"/"+aid(archived),Map.of("archived",true),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(b.post(budgets(w),Map.of("categoryId",aid(archived),"month","2024-02","limit","1")).statusCode()).isEqualTo(409);
        var valid=budget(b,w,c,"2024-02","0");String path=budgets(w)+"/"+aid(valid);
        assertThat(b.write("PATCH",path,Map.of(),null,"\"1\"").statusCode()).isEqualTo(400);assertThat(b.write("PATCH",path,Map.of("month","2024-03"),null,"\"1\"").statusCode()).isEqualTo(400);
        assertThat(b.get(budgets(w)).statusCode()).isEqualTo(400);assertThat(b.get(budgets(w)+"?month=invalid").statusCode()).isEqualTo(400);assertThat(listed(b,w,"2024-03").size()).isZero();
    }
    @Test void verifiedMembershipGatesReadsAndOnlyOwnersConfigureBudgets()throws Exception{
        var owner=new Browser("owner",true);var member=new Browser("member",true);var outsider=new Browser("outsider",true);var pending=new Browser("pending",false);String w=create(owner,"HOUSEHOLD"),privateArea=create(owner,"PERSONAL");join(owner,w,member);var v=budget(owner,w,category(owner,w,"EXPENSE"),"2024-02","100");String path=budgets(w)+"/"+aid(v);
        assertThat(listed(member,w,"2024-02").size()).isEqualTo(1);assertThat(member.post(budgets(w),Map.of("categoryId",category(member,w,"EXPENSE"),"month","2024-03","limit","1")).statusCode()).isEqualTo(403);
        assertThat(member.write("PATCH",path,Map.of("limit","1"),null,"\"1\"").statusCode()).isEqualTo(403);assertThat(member.write("DELETE",path,null,null,"\"1\"").statusCode()).isEqualTo(403);
        assertThat(outsider.get(budgets(w)+"?month=2024-02").statusCode()).isEqualTo(404);assertThat(pending.get(budgets(w)+"?month=2024-02").statusCode()).isEqualTo(403);assertThat(member.get(budgets(privateArea)+"?month=2024-02").statusCode()).isEqualTo(404);
        assertThat(owner.write("PATCH",budgets(privateArea)+"/"+aid(v),Map.of("limit","1"),null,"\"1\"").statusCode()).isEqualTo(404);
        jdbc.update("update memberships set status='REMOVED',ended_at=now() where workspace_id=? and user_id=?",UUID.fromString(w),member.actor);assertThat(member.get(budgets(w)+"?month=2024-02").statusCode()).isEqualTo(404);
    }
    @Test void failedThresholdOutboxRollsBackLedgerReceiptAndCrossingTogether()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));budget(b,w,category(b,w,"EXPENSE"),"2024-02","10");var body=movement(b,w,a,"EXPENSE","8","2024-02-01");String key=UUID.randomUUID().toString();FAIL_THRESHOLD=true;
        assertThat(b.write("POST",transactions(w),body,key,null).statusCode()).isEqualTo(500);FAIL_THRESHOLD=false;
        assertThat(crossings()).isZero();assertThat(notices()).isZero();assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(1);progress(listed(b,w,"2024-02").get(0),"0.00","10.00","BELOW");
        assertThat(b.write("POST",transactions(w),body,key,null).statusCode()).isEqualTo(201);assertThat(b.write("POST",transactions(w),body,key,null).statusCode()).isEqualTo(201);assertThat(notices()).isEqualTo(1);progress(listed(b,w,"2024-02").get(0),"8.00","2.00","BELOW");
    }
    @Test void concurrentSpendingCrossesOnceAndReclassificationRemovesConsumption()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0","2024-01-01"));budget(b,w,category(b,w,"EXPENSE"),"2024-02","100");String csrf=node(b.get("/auth/csrf")).get("token").asText();var body=movement(b,w,a,"EXPENSE","50","2024-02-01");JsonNode entry;
        try(var pool=Executors.newFixedThreadPool(2)){
            var one=pool.submit(()->b.call("POST",transactions(w),body,UUID.randomUUID().toString(),null,csrf));var two=pool.submit(()->b.call("POST",transactions(w),body,UUID.randomUUID().toString(),null,csrf));
            var first=one.get();assertThat(first.statusCode()).isEqualTo(201);assertThat(two.get().statusCode()).isEqualTo(201);entry=node(first);
        }
        progress(listed(b,w,"2024-02").get(0),"100.00","0.00","REACHED");assertThat(notices()).isEqualTo(1);
        assertThat(patch(b,transactions(w)+"/"+aid(entry),Map.of("type","INCOME","categoryId",category(b,w,"INCOME"),"reason","Reclassified")).statusCode()).isEqualTo(200);progress(listed(b,w,"2024-02").get(0),"50.00","50.00","BELOW");assertThat(notices()).isEqualTo(1);
    }
    @Test void boundedMonthListUsesCategoryIdsAndRetainsSeparateMonths()throws Exception{
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");UUID workspace=UUID.fromString(w);
        jdbc.update("insert into categories(id,workspace_id,name,normalized_name,applicable_type) select gen_random_uuid(),?,'Category '||n,'category '||n,'EXPENSE' from generate_series(1,198) n",workspace);
        jdbc.update("insert into monthly_budgets(id,workspace_id,category_id,month_start,limit_amount,created_by) select gen_random_uuid(),workspace_id,id,'2024-02-01',0.01,? from categories where workspace_id=? and applicable_type='EXPENSE'",b.actor,workspace);
        var list=b.get(budgets(w)+"?month=2024-02");assertThat(list.statusCode()).isEqualTo(200);assertThat(node(list).size()).isEqualTo(199);assertThat(list.body().length()).isLessThan(150000);assertThat(listed(b,w,"2024-03").size()).isZero();
        var march=budget(b,w,category(b,w,"EXPENSE"),"2024-03","1");assertThat(march.get("month").asText()).isEqualTo("2024-03");assertThat(listed(b,w,"2024-02").size()).isEqualTo(199);
    }
}
