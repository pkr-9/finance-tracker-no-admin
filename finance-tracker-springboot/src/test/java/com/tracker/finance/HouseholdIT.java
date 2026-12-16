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
@Testcontainers @Import(HouseholdIT.Providers.class)
class HouseholdIT {
    static volatile boolean FAIL_POST=false;
    static final java.util.concurrent.atomic.AtomicReference<Instant> NOW=new java.util.concurrent.atomic.AtomicReference<>(Instant.now());
    static class ReportClock extends Clock {
        private final ZoneId zone;ReportClock(ZoneId zone){this.zone=zone;}
        @Override public ZoneId getZone(){return zone;}
        @Override public Clock withZone(ZoneId zone){return new ReportClock(zone);}
        @Override public Instant instant(){return NOW.get();}
    }
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("household_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/household-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary OutboxWriter budgetOutbox(JdbcTemplate jdbc){var delegate=new JdbcOutboxWriter(jdbc);return (type,id,version,payload)->{if(FAIL_POST&&type.equals("HOUSEHOLD_CHANGED"))throw new IllegalStateException("Synthetic recurring outbox failure");delegate.append(type,id,version,payload);};}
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
    @Autowired com.tracker.finance.modules.recurring.application.RecurringJobs recurringJobs;
    @Autowired com.tracker.finance.modules.recurring.application.RecurringStore recurringStore;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;
    String hash;
    LocalDate today(){return LocalDate.now(new ReportClock(ZoneId.of("Asia/Kolkata")));}
    String day(int offset){return today().plusDays(offset).toString();}
    void advance(Browser b,int days)throws Exception {NOW.set(NOW.get().plus(Duration.ofDays(days)));assertThat(b.write("POST","/auth/login",Map.of("identifier",b.email,"password",PASSWORD),null,null).statusCode()).isEqualTo(200);}

    @BeforeEach void reset(){FAIL_POST=false;NOW.set(Instant.now());jdbc.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit cascade");SENT.clear();if(hash==null)hash=passwords.encode(PASSWORD);}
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


    String household(String w){return "/workspaces/"+w+"/household";}
    String participant(Browser b,String w){return jdbc.queryForObject("select id::text from participants where workspace_id=? and user_id=?",String.class,UUID.fromString(w),b.actor);}
    record Family(Browser a,Browser b,Browser c,String w,String personal,String joint,String bank,String pa,String pb,String pc) {}
    Family family()throws Exception {
        var a=new Browser("alpha",true);var b=new Browser("bravo",true);var c=new Browser("charlie",true);
        String w=create(a,"HOUSEHOLD"),personal=create(a,"PERSONAL");join(a,w,b);join(a,w,c);
        return new Family(a,b,c,w,personal,aid(account(a,w,"Joint funds","BANK","2000",day(-30))),aid(account(a,personal,"Private bank","BANK","1000",day(-30))),participant(a,w),participant(b,w),participant(c,w));
    }
    Map<String,Object> purchase(Family f,String total,String paid,String joint)throws Exception {
        return new HashMap<>(Map.of("date",day(-2),"amount",total,"title","Shared groceries","notes","Visible to this household","categoryId",category(f.a,f.w,"EXPENSE"),
            "payers",List.of(Map.of("participantId",f.pa,"amount",paid),Map.of("sharedAccountId",f.joint,"amount",joint)),
            "split",Map.of("method","EQUAL","shares",List.of(Map.of("participantId",f.pa),Map.of("participantId",f.pb),Map.of("participantId",f.pc)))));
    }
    void balance(Family f,String p,String expected)throws Exception {var r=node(f.a.get(household(f.w)+"/balances"));for(var v:r.get("participants"))if(v.get("participantId").asText().equals(p)){assertThat(v.get("amount").asText()).isEqualTo(expected);return;}fail("Missing participant");}
    JsonNode summary(Browser b,String w)throws Exception {var r=b.get("/workspaces/"+w+"/reports/summary?from="+day(-10)+"&to="+day(0));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);return node(r);}
    JsonNode createPurchase(Family f)throws Exception {return save(f.b,household(f.w)+"/expenses",purchase(f,"1200","600","600"));}
    String payer(JsonNode expense,String participant){for(var p:expense.get("shared").get("payers"))if(p.get("participantId").isTextual()&&p.get("participantId").asText().equals(participant))return aid(p);throw new IllegalStateException();}
    String jointPayer(JsonNode expense){for(var p:expense.get("shared").get("payers"))if(p.get("sharedAccountId").isTextual())return aid(p);throw new IllegalStateException();}

    String settlements(Family f) { return household(f.w)+"/settlements"; }
    JsonNode proposal(Family f, Browser proposer,String from,String to,String amount)throws Exception {
        var response=proposer.post(settlements(f),Map.of("fromParticipantId",from,"toParticipantId",to,"amount",amount,"date",day(0)));
        assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(201);
        return node(response).get("settlement");
    }
    HttpResponse<String> decision(Browser actor,String path,String action,Object body,String etag)throws Exception {
        return actor.write("POST",path+"/"+action,body,UUID.randomUUID().toString(),etag);
    }
    @Test void settlementConfirmationIsCounterpartyOnlyAndConcurrentClaimsCannotOversettle()throws Exception {
        var f=family(); createPurchase(f);
        var first=proposal(f,f.b,f.pb,f.pa,"150"); var second=proposal(f,f.a,f.pb,f.pa,"150");
        String one=settlements(f)+"/"+aid(first),two=settlements(f)+"/"+aid(second);
        balance(f,f.pb,"-200.00");
        assertThat(decision(f.b,one,"confirmation",null,"\"1\"").statusCode()).isEqualTo(403);
        assertThat(decision(f.c,one,"confirmation",null,"\"1\"").statusCode()).isEqualTo(403);
        var outsider=new Browser("outsider",true); assertThat(outsider.get(one).statusCode()).isEqualTo(404);
        String key=UUID.randomUUID().toString();
        try(var threads=Executors.newVirtualThreadPerTaskExecutor()) {
            var a=threads.submit(()->f.a.write("POST",one+"/confirmation",null,key,"\"1\""));
            var b=threads.submit(()->decision(f.b,two,"confirmation",null,"\"1\""));
            var confirmA=a.get(); var confirmB=b.get();
            assertThat(List.of(confirmA.statusCode(),confirmB.statusCode())).containsExactlyInAnyOrder(200,409);
            if(confirmA.statusCode()==200)assertThat(f.a.write("POST",one+"/confirmation",null,key,"\"1\"").statusCode()).isEqualTo(200);
        }
        balance(f,f.pb,"-50.00"); balance(f,f.pa,"250.00"); position(f.a,f.w,f.joint,"1400.00");
        assertThat(summary(f.b,f.w).get("consumption").get("amount").asText()).isEqualTo("1200.00");
        String list=settlements(f)+"?limit=1"; var page=node(f.a.get(list));
        assertThat(page.get("items")).hasSize(1); assertThat(node(f.a.get(list+"&cursor="+page.get("nextCursor").asText())).get("items")).hasSize(1);
        assertThat(f.b.get(list+"&cursor="+page.get("nextCursor").asText()).statusCode()).isEqualTo(400);
    }
    @Test void settlementDisputeCancelReversalAndPrivateFundingPreserveActualCash()throws Exception {
        var f=family(); var expense=createPurchase(f);
        String path=settlements(f)+"/"+aid(proposal(f,f.b,f.pb,f.pa,"200"));
        assertThat(decision(f.a,path,"dispute",Map.of("reason","Amount unclear"),"\"1\"").statusCode()).isEqualTo(200);
        assertThat(decision(f.a,path,"confirmation",null,"\"2\"").statusCode()).isEqualTo(409);
        assertThat(decision(f.b,path,"cancellation",Map.of("reason","Replace"),"\"2\"").statusCode()).isEqualTo(200);
        path=settlements(f)+"/"+aid(proposal(f,f.b,f.pb,f.pa,"200"));
        var confirmed=decision(f.a,path,"confirmation",null,"\"1\"");
        assertThat(confirmed.statusCode()).withFailMessage(confirmed.body()).isEqualTo(200);
        String event=node(confirmed).get("settlement").get("eventId").asText();
        String funding=household(f.w)+"/events/"+event+"/my-funding";
        var link=f.a.post(funding,Map.of("privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"amount","200","date",day(0))));
        assertThat(link.statusCode()).withFailMessage(link.body()).isEqualTo(201); position(f.a,f.personal,f.bank,"1200.00");
        assertThat(node(f.b.get(funding)).get("items")).isEmpty();
        assertThat(f.a.post("/workspaces/"+f.w+"/transactions/"+event+"/void",Map.of("reason","Override")).statusCode()).isNotEqualTo(200);
        var corrected=purchase(f,"900","600","300"); corrected.put("reason","Shared correction after payment");
        assertThat(f.a.write("PATCH",household(f.w)+"/expenses/"+aid(expense),corrected,null,tag(f.a,transactions(f.w)+"/"+aid(expense))).statusCode()).isEqualTo(200);
        assertThat(node(f.b.get(path)).get("settlement").get("status").asText()).isEqualTo("CONFIRMED");
        String refundPath=transactions(f.w)+"/"+aid(expense);
        var allocation=node(f.a.get(refundPath));
        var refund=Map.of("date",day(0),"amount","100","reason","After payment","householdRefund",Map.of(
            "payerReturns",List.of(Map.of("originalPayerRowId",payer(allocation,f.pa),"amount","100")),
            "shareReductions",List.of(Map.of("participantId",f.pb,"amount","100"))));
        assertThat(f.a.write("POST",refundPath+"/refunds",refund,UUID.randomUUID().toString(),tag(f.a,refundPath)).statusCode()).isEqualTo(201);
        var request=decision(f.a,path,"reversal-requests",Map.of("reason","Payment returned"),tag(f.a,path));
        assertThat(request.statusCode()).withFailMessage(request.body()).isEqualTo(201);
        String reverse=household(f.w)+"/settlement-reversals/"+aid(node(request));
        assertThat(decision(f.a,reverse,"decision",Map.of("decision","CONFIRM"),"\"1\"").statusCode()).isEqualTo(403);
        assertThat(decision(f.b,reverse,"decision",Map.of("decision","DISPUTE","reason","Review"),"\"1\"").statusCode()).isEqualTo(200);
        request=decision(f.b,path,"reversal-requests",Map.of("reason","Agreed correction"),tag(f.b,path));
        reverse=household(f.w)+"/settlement-reversals/"+aid(node(request))+"/decision";
        String key=UUID.randomUUID().toString();
        for(int i=0;i<2;i++)assertThat(f.a.write("POST",reverse,Map.of("decision","CONFIRM"),key,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(node(f.b.get(path)).get("settlement").get("status").asText()).isEqualTo("REVERSED");
        position(f.a,f.personal,f.bank,"1200.00"); assertThat(node(f.a.get(funding)).get("items")).isEmpty();
        String history=f.b.get("/workspaces/"+f.w+"/history").body();
        assertThat(history).contains("REVERSAL_CONFIRMED","ENTRY_CORRECTED","Shared correction after payment")
            .doesNotContain(f.bank,f.personal,"Private bank",aid(node(link)));
    }
    @Test void departureStatementIsOwnOnlyAndExitRevokesAccess()throws Exception {
        var f=family(); createPurchase(f); String root="/workspaces/"+f.w;
        var state=node(f.b.get(root+"/my-departure-statement"));
        assertThat(state.get("balance").asText()).isEqualTo("-200.00");
        assertThat(state.get("items").get(0).get("shareChange").asText()).isEqualTo("400.00");
        assertThat(state.toString()).doesNotContain(f.pa,f.pc,f.personal,f.bank);
        var exit=Map.of("reason","Leaving");
        assertThat(decision(f.b,root,"departure",exit,"\"1\"").statusCode()).isEqualTo(409);
        assertThat(decision(f.a,root,"departure",exit,"\"1\"").statusCode()).isEqualTo(409);
        String path=settlements(f)+"/"+aid(proposal(f,f.a,f.pb,f.pa,"200"));
        String extra=settlements(f)+"/"+aid(proposal(f,f.b,f.pb,f.pa,"1"));
        assertThat(decision(f.b,path,"confirmation",null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(decision(f.b,root,"departure",exit,"\"1\"").body()).contains("PENDING_SETTLEMENT");
        assertThat(decision(f.b,extra,"cancellation",Map.of("reason","Paid"),"\"1\"").statusCode()).isEqualTo(200);
        var dependent=save(f.a,root+"/dependents",Map.of("alias","Child","responsibleAdultParticipantId",f.pb));
        assertThat(decision(f.b,root,"departure",exit,"\"1\"").body()).contains("DEPENDENT_RESPONSIBILITY");
        assertThat(f.a.write("PATCH",root+"/dependents/"+aid(dependent),Map.of("responsibleAdultParticipantId",f.pa),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(decision(f.b,root,"departure",exit,"\"4\"").statusCode()).isEqualTo(412);
        assertThat(decision(f.b,root,"departure",exit,"\"1\"").statusCode()).isEqualTo(204);
        for(String route:List.of(path,root+"/history",root+"/my-departure-statement",household(f.w)+"/balances"))
            assertThat(f.b.get(route).statusCode()).isEqualTo(404);
        assertThat(f.a.get(root+"/history").body()).contains("MEMBER_LEFT");
        var d=new Browser("fourth",true); join(f.a,f.w,d);
        String remove=root+"/members/"+d.actor;
        assertThat(decision(f.c,remove,"removal",exit,"\"1\"").statusCode()).isEqualTo(403);
        f.a.recent(); assertThat(decision(f.a,remove,"removal",exit,"\"1\"").statusCode()).isEqualTo(204);
        assertThat(d.get(root+"/history").statusCode()).isEqualTo(404);
        var changes=node(f.a.get(root+"/history")).get("items");
        var removed=changes.valueStream().filter(row->"MEMBER_REMOVED".equals(row.get("action").asText())).findFirst().orElseThrow();
        assertThat(removed.get("description").asText()).isEqualTo("fourth");
        assertThat(removed.toString()).doesNotContain(d.email);
    }

    @Test void ownerCannotActForOtherPartiesAndSettlementsKeepHistoryScoped()throws Exception {
        var f=family(); createPurchase(f);
        var purchase=purchase(f,"600","300","300");
        purchase.put("payers",List.of(Map.of("participantId",f.pc,"amount","600")));
        purchase.put("split",Map.of("method","EXACT","shares",List.of(Map.of("participantId",f.pb,"amount","600"))));
        save(f.b,household(f.w)+"/expenses",purchase);
        var proposed=proposal(f,f.c,f.pb,f.pc,"150");
        String detail=settlements(f)+"/"+aid(proposed);
        assertThat(f.a.post(settlements(f),Map.of("fromParticipantId",f.pb,"toParticipantId",f.pc,"date",day(0),"amount","150")).statusCode()).isEqualTo(403);
        assertThat(decision(f.a,detail,"confirmation",null,"\"1\"").statusCode()).isEqualTo(403);
        assertThat(decision(f.a,detail,"dispute",Map.of("reason","Override"),"\"1\"").statusCode()).isEqualTo(403);
        assertThat(decision(f.b,detail,"confirmation",null,"\"3\"").statusCode()).isEqualTo(412);
        var applied=decision(f.b,detail,"confirmation",null,"\"1\"");
        assertThat(applied.statusCode()).withFailMessage(applied.body()).isEqualTo(200);
        assertThat(decision(f.a,detail,"reversal-requests",Map.of("reason","Owner override"),"\"2\"").statusCode()).isEqualTo(403);
        var key=UUID.fromString(aid(proposed));
        assertThatThrownBy(()->jdbc.update("update settlements set amount=2,version=version+1 where id=?",key)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        var original=node(applied).get("settlement").get("eventId").asText();
        assertThat(f.a.write("POST",transactions(f.w)+"/"+original+"/void",Map.of("reason","Shortcut"),UUID.randomUUID().toString(),"\"1\"").statusCode()).isEqualTo(409);
        var priv=save(f.a,transactions(f.personal),movement(f.a,f.personal,f.bank,"EXPENSE","10",day(0)));
        assertThat(f.a.get("/workspaces/"+f.personal+"/history").body()).contains(aid(priv));
        assertThat(f.b.get("/workspaces/"+f.personal+"/history").statusCode()).isEqualTo(404);
        var history="/workspaces/"+f.w+"/history?limit=1"; var first=node(f.c.get(history)); String cursor=first.get("nextCursor").asText();
        assertThat(node(f.c.get(history+"&cursor="+cursor)).get("items").get(0).get("id")).isNotEqualTo(first.get("items").get(0).get("id"));
        assertThat(f.a.get(history+"&cursor="+cursor).statusCode()).isEqualTo(400);
        String statement="/workspaces/"+f.w+"/my-departure-statement?limit=1";
        cursor=node(f.b.get(statement)).get("nextCursor").asText(); assertThat(node(f.b.get(statement+"&cursor="+cursor)).get("items")).hasSize(1);
        assertThat(f.c.get(statement+"&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(f.b.get("/workspaces/"+f.w+"/history").body()).doesNotContain(f.bank,f.personal,aid(priv));
        var own=node(f.b.get("/workspaces/"+f.w+"/reports/summary?from="+day(-8)+"&to="+day(0))).get("outstanding");
        assertThat(own.get("sources").get(0).get("items").get(0).get("amount").asText()).isEqualTo("-650.00");
        var filtered=node(f.a.get("/workspaces/"+f.personal+"/reports/summary?from="+day(-8)+"&to="+day(0)+"&accountId="+f.bank)).get("outstanding").get("sources").get(0);
        assertThat(filtered.get("items")).isEmpty();
        assertThat(filtered.get("coverageNote").asText()).contains("Choose the whole area");
    }
    @Test void confirmingACappedPaymentHasNoSideEffectsOnFailure()throws Exception {
        var f=family(); createPurchase(f);
        String path=settlements(f)+"/"+aid(proposal(f,f.a,f.pb,f.pa,"50"));
        var body=Map.of("fromParticipantId",f.pb,"toParticipantId",f.pa,"amount","1000000","date",day(0));
        assertThat(f.b.post(settlements(f),body).statusCode()).isEqualTo(409);
        assertThat(f.a.post(settlements(f),Map.of("fromParticipantId",f.pa,"toParticipantId",f.pa,"amount","1","date",day(0))).statusCode()).isEqualTo(400);
        FAIL_POST=true; String key=UUID.randomUUID().toString();
        var failed=f.b.write("POST",path+"/confirmation",null,key,"\"1\""); FAIL_POST=false;
        assertThat(failed.statusCode()).isEqualTo(500);
        assertThat(node(f.a.get(path)).get("settlement").get("status").asText()).isEqualTo("PROPOSED");
        balance(f,f.pb,"-200.00");
        for(int i=0;i<2;i++)assertThat(f.b.write("POST",path+"/confirmation",null,key,"\"1\"").statusCode()).isEqualTo(200);
        balance(f,f.pb,"-150.00");
        String event=node(f.a.get(path)).get("settlement").get("eventId").asText();
        String link=household(f.w)+"/events/"+event+"/my-funding";
        var privateW=create(f.b,"PERSONAL"); var bank=aid(account(f.b,privateW,"Own wallet","CASH","200",day(-4)));
        var payment=save(f.b,transactions(privateW),movement(f.b,privateW,bank,"EXPENSE","50",day(0)));
        var linked=f.b.post(link,Map.of("privateWorkspaceId",privateW,"existingEventId",aid(payment)));
        assertThat(linked.statusCode()).withFailMessage(linked.body()).isEqualTo(201); position(f.b,privateW,bank,"150.00");
        assertThat(node(f.a.get(link)).get("items")).isEmpty();
        assertThat(f.c.post(link,Map.of("privateWorkspaceId",create(f.c,"PERSONAL"),"existingEventId",aid(payment))).statusCode()).isEqualTo(400);
    }
    @Test void mixedFundingPreviewPostingBudgetsAndPersonalSharesAgree()throws Exception {
        var f=family();var body=purchase(f,"1200","600","600");
        var preview=f.b.post(household(f.w)+"/split-preview",body);assertThat(preview.statusCode()).withFailMessage(preview.body()).isEqualTo(200);
        position(f.a,f.w,f.joint,"2000.00");position(f.a,f.personal,f.bank,"1000.00");
        var budget=save(f.a,"/workspaces/"+f.w+"/budgets",Map.of("categoryId",category(f.a,f.w,"EXPENSE"),"month",today().minusDays(2).toString().substring(0,7),"limit","1500"));
        var expense=createPurchase(f);assertThat(expense.get("shared").get("payers")).hasSize(2);assertThat(expense.get("shared").get("shares")).hasSize(3);
        position(f.a,f.w,f.joint,"1400.00");position(f.a,f.personal,f.bank,"1000.00");balance(f,f.pa,"400.00");balance(f,f.pb,"-200.00");balance(f,f.pc,"-200.00");
        assertThat(summary(f.a,f.w).get("consumption").get("amount").asText()).isEqualTo("1200.00");
        assertThat(summary(f.a,f.personal).get("householdConsumption").get("sources").get(0).get("items").get(0).get("amount").asText()).isEqualTo("400.00");
        var budgets=node(f.b.get("/workspaces/"+f.w+"/budgets?month="+budget.get("month").asText()));assertThat(budgets.get(0).get("spent").asText()).isEqualTo("1200.00");
        assertThat(jdbc.queryForObject("select count(*) from budget_threshold_crossings",Integer.class)).isEqualTo(1);
        assertThat(node(f.a.get(transactions(f.w)+"?participantId="+f.pb+"&from="+day(-10)+"&to="+day(0))).get("items")).hasSize(1);
        assertThat(summary(f.a,f.w).get("cashOutflow").get("amount").asText()).isEqualTo("600.00");
    }
    @Test void ownFundingReusesCashAndNeverAppearsOnSharedSurfaces()throws Exception {
        var f=family();var expense=createPurchase(f);var original=save(f.a,transactions(f.personal),movement(f.a,f.personal,f.bank,"EXPENSE","600",day(-2)));
        position(f.a,f.personal,f.bank,"400.00");String path=household(f.w)+"/events/"+aid(expense)+"/my-funding";
        var input=Map.of("payerRowId",payer(expense,f.pa),"privateWorkspaceId",f.personal,"existingEventId",aid(original));
        String key=UUID.randomUUID().toString();var r=f.a.write("POST",path,input,key,null);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);var link=node(r);
        assertThat(f.a.write("POST",path,input,key,null).body()).isEqualTo(r.body());position(f.a,f.personal,f.bank,"400.00");
        assertThat(summary(f.a,f.personal).get("consumption").get("amount").asText()).isEqualTo("0.00");
        assertThat(node(f.b.get(path)).get("items")).isEmpty();assertThat(f.b.write("DELETE",path+"/"+aid(link),null,null,"\"1\"").statusCode()).isEqualTo(404);
        for(String endpoint:List.of(transactions(f.w)+"/"+aid(expense),transactions(f.w)+"/"+aid(expense)+"/history",household(f.w)+"/balances","/workspaces/"+f.w+"/reports/summary")) {
            var body=f.b.get(endpoint).body();assertThat(body).doesNotContain(f.personal,f.bank,aid(original),aid(link),"Private bank");
        }
        assertThat(voided(f.a,transactions(f.personal)+"/"+aid(original)).statusCode()).isEqualTo(409);
        assertThat(f.a.write("DELETE",path+"/"+aid(link),null,null,null).statusCode()).isEqualTo(428);
        assertThat(f.a.write("DELETE",path+"/"+aid(link),null,null,"\"1\"").statusCode()).isEqualTo(204);
        position(f.a,f.personal,f.bank,"400.00");assertThat(summary(f.a,f.personal).get("consumption").get("amount").asText()).isEqualTo("0.00");
        assertThat(patch(f.a,transactions(f.personal)+"/"+aid(original),Map.of("type","EXPENSE","categoryId",category(f.a,f.personal,"EXPENSE"),"reason","Explicitly classify my unlinked movement")).statusCode()).isEqualTo(200);
        assertThat(summary(f.a,f.personal).get("consumption").get("amount").asText()).isEqualTo("600.00");
    }
    @Test void correctionsPreserveResponsibleAdultHistoryAndDetachPrivateLinksWithoutCashLoss()throws Exception {
        var f=family();String dependent=aid(save(f.a,"/workspaces/"+f.w+"/dependents",Map.of("alias","Child","responsibleAdultParticipantId",f.pb)));
        var body=purchase(f,"100","100","0");body.put("payers",List.of(Map.of("participantId",f.pa,"amount","100")));body.put("split",Map.of("method","EQUAL","shares",List.of(Map.of("participantId",dependent))));
        var event=save(f.b,household(f.w)+"/expenses",body);String id=aid(event),path=transactions(f.w)+"/"+id;
        save(f.a,household(f.w)+"/events/"+id+"/my-funding",Map.of("payerRowId",payer(event,f.pa),"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","100")));
        String dp="/workspaces/"+f.w+"/dependents/"+dependent;var updated=f.a.write("PATCH",dp,Map.of("responsibleAdultParticipantId",f.pa),null,"\"1\"");assertThat(updated.statusCode()).withFailMessage(updated.body()).isEqualTo(200);
        assertThat(f.a.write("DELETE",dp,null,null,"\"2\"").statusCode()).isEqualTo(204);
        body.put("amount","200");body.put("payers",List.of(Map.of("participantId",f.pa,"amount","200")));body.put("reason","Correct the amount while retaining historical responsibility");
        assertThat(f.c.write("PATCH",household(f.w)+"/expenses/"+id,body,null,"\"1\"").statusCode()).isEqualTo(403);
        var corrected=f.a.write("PATCH",household(f.w)+"/expenses/"+id,body,null,"\"1\"");assertThat(corrected.statusCode()).withFailMessage(corrected.body()).isEqualTo(200);
        balance(f,f.pa,"200.00");balance(f,f.pb,"-200.00");position(f.a,f.personal,f.bank,"900.00");
        assertThat(node(f.a.get(household(f.w)+"/events/"+id+"/my-funding")).get("items")).isEmpty();
        assertThat(node(corrected).get("shared").get("shares").get(0).get("responsibleAdultId").asText()).isEqualTo(f.pb);
        assertThat(node(f.a.get(path+"/history")).get("items")).hasSize(2);
        assertThat(f.a.write("PATCH",household(f.w)+"/expenses/"+id,body,null,"\"1\"").statusCode()).isEqualTo(412);
        assertThat(f.b.post(household(f.w)+"/expenses",body).statusCode()).isEqualTo(409);
    }
    @Test void partialRefundRecomputesResidualObligationsAndCreditsOnlyOriginalJointAccount()throws Exception {
        var f=family();var event=createPurchase(f);String path=transactions(f.w)+"/"+aid(event)+"/refunds";
        var body=Map.of("date",day(-1),"amount","200","reason","Partial return","householdRefund",Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","100"),Map.of("originalPayerRowId",jointPayer(event),"amount","100")),"shareReductions",List.of(Map.of("participantId",f.pa,"amount","100"),Map.of("participantId",f.pb,"amount","100"))));
        assertThat(f.c.post(path,body).statusCode()).isEqualTo(403);var refund=save(f.b,path,body);
        position(f.a,f.w,f.joint,"1500.00");balance(f,f.pa,"350.00");balance(f,f.pb,"-150.00");balance(f,f.pc,"-200.00");assertThat(summary(f.a,f.w).get("consumption").get("amount").asText()).isEqualTo("1000.00");
        var credit=save(f.a,household(f.w)+"/events/"+aid(refund)+"/my-funding",Map.of("payerRowId",payer(refund,f.pa),"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-1),"amount","100")));
        position(f.a,f.personal,f.bank,"1100.00");assertThat(summary(f.a,f.personal).get("income").get("amount").asText()).isEqualTo("0.00");
        assertThat(node(f.a.get(transactions(f.personal)+"/"+credit.get("privateEventId").asText())).get("type").asText()).isEqualTo("FUNDING_IN");
        var change=purchase(f,"1200","600","600");change.put("reason","Attempt while refund exists");assertThat(f.b.write("PATCH",household(f.w)+"/expenses/"+aid(event),change,null,"\"1\"").statusCode()).isEqualTo(409);
        for(int i=0;i<3;i++)save(f.b,path,body);
        assertThat(f.b.post(path,body).statusCode()).isEqualTo(409);
    }
    @Test void contributionsAndTrackedAllowancesNeverCreateConsumptionOrReceivables()throws Exception {
        var f=family();String dependent=aid(save(f.a,"/workspaces/"+f.w+"/dependents",Map.of("alias","Pocket","responsibleAdultParticipantId",f.pb)));
        String pocket=aid(account(f.a,f.w,"Tracked pocket","CASH","0",day(-30)));
        var contribution=save(f.b,household(f.w)+"/contributions",Map.of("participantId",f.pb,"sharedAccountId",f.joint,"date",day(-2),"amount","500"));
        assertThat(f.b.post(household(f.w)+"/contributions",Map.of("participantId",f.pa,"sharedAccountId",f.joint,"date",day(-2),"amount","500")).statusCode()).isEqualTo(403);
        save(f.a,household(f.w)+"/allowances",Map.of("fromAccountId",f.joint,"dependentId",dependent,"date",day(-1),"amount","100","toTrackedAccountId",pocket));
        assertThat(summary(f.a,f.w).get("consumption").get("amount").asText()).isEqualTo("0.00");balance(f,f.pb,"0.00");position(f.a,f.w,pocket,"100.00");position(f.a,f.w,f.joint,"2400.00");
        save(f.a,household(f.w)+"/allowances",Map.of("fromAccountId",pocket,"dependentId",dependent,"date",day(0),"amount","60","categoryId",category(f.a,f.w,"EXPENSE")));
        assertThat(summary(f.a,f.w).get("consumption").get("amount").asText()).isEqualTo("60.00");balance(f,f.pb,"0.00");position(f.a,f.w,pocket,"40.00");
        save(f.a,household(f.w)+"/contributions",Map.of("participantId",f.pa,"sharedAccountId",f.joint,"date",day(0),"amount","10"));
        assertThat(contribution.get("shared").get("kind").asText()).isEqualTo("CONTRIBUTION");
    }
    @Test void concurrentCommandsReplayOnceAndOutboxFailureRollsBackAllFinancialEffects()throws Exception {
        var f=family();var body=purchase(f,"1200","600","600");String key=UUID.randomUUID().toString();String path=household(f.w)+"/expenses";
        var pool=Executors.newFixedThreadPool(2);try {
            var a=pool.submit(()->f.b.write("POST",path,body,key,null));var b=pool.submit(()->f.b.write("POST",path,body,key,null));
            var ra=a.get(35,TimeUnit.SECONDS);var rb=b.get(35,TimeUnit.SECONDS);assertThat(ra.statusCode()).withFailMessage(ra.body()).isEqualTo(201);assertThat(rb.body()).isEqualTo(ra.body());
        } finally {pool.shutdownNow();}
        position(f.a,f.w,f.joint,"1400.00");balance(f,f.pa,"400.00");
        FAIL_POST=true;var failed=f.b.post(path,body);FAIL_POST=false;assertThat(failed.statusCode()).isEqualTo(500);
        position(f.a,f.w,f.joint,"1400.00");balance(f,f.pa,"400.00");
        assertThat(jdbc.queryForObject("select count(*) from financial_events where kind='HOUSEHOLD_EXPENSE'",Integer.class)).isEqualTo(1);
        assertThat(f.b.write("POST",path,new HashMap<>(Map.of("amount","10")),key,null).statusCode()).isEqualTo(400);
    }
    @Test void householdRecurrencePostsOrLinksOnceWithoutAutomaticMoney()throws Exception {
        var f=family();var actual=purchase(f,"1200","600","600");var template=new HashMap<>(actual);template.remove("date");
        var rule=save(f.a,"/workspaces/"+f.w+"/recurring-rules",Map.of("name","Shared groceries","templateKind","HOUSEHOLD","template",template,"frequency","MONTHLY","interval",1,"startDate",day(-2),"timezone","Asia/Kolkata"));
        position(f.a,f.w,f.joint,"2000.00");
        var list=node(f.a.get("/workspaces/"+f.w+"/occurrences?from="+day(-2)+"&to="+day(0)+"&ruleId="+aid(rule)));var occurrence=list.get("items").get(0);
        String path="/workspaces/"+f.w+"/occurrences/"+aid(occurrence),key=UUID.randomUUID().toString();
        var result=f.a.write("POST",path+"/posting",Map.of("actualInput",actual),key,"\"1\"");assertThat(result.statusCode()).withFailMessage(result.body()).isEqualTo(200);
        assertThat(f.a.write("POST",path+"/posting",Map.of("actualInput",actual),key,"\"1\"").statusCode()).isEqualTo(200);position(f.a,f.w,f.joint,"1400.00");
        String event=node(result).get("eventId").asText();var correction=new HashMap<>(actual);correction.put("reason","Edit linked plan");
        assertThat(f.a.write("PATCH",household(f.w)+"/expenses/"+event,correction,null,"\"1\"").statusCode()).isEqualTo(409);
        var reset=f.a.write("POST",path+"/outcome-reset",Map.of("reason","Relink same payment"),UUID.randomUUID().toString(),"\"2\"");assertThat(reset.statusCode()).isEqualTo(200);
        assertThat(f.a.write("POST",path+"/posting",Map.of("existingEventId",event),UUID.randomUUID().toString(),"\"3\"").statusCode()).isEqualTo(200);position(f.a,f.w,f.joint,"1400.00");
    }
    @Test void rejectsInvalidSplitsForeignResourcesAndUnauthorizedActors()throws Exception {
        var f=family();var stranger=new Browser("stranger",true);String path=household(f.w)+"/expenses";var body=purchase(f,"1200","600","600");
        assertThat(stranger.post(path,body).statusCode()).isEqualTo(404);assertThat(f.a.post(household(f.personal)+"/expenses",body).statusCode()).isEqualTo(409);
        assertThat(f.b.call("POST",path,body,UUID.randomUUID().toString(),null,null).statusCode()).isEqualTo(403);
        for(var payers:List.of(List.of(),List.of(Map.of("participantId",f.pa,"sharedAccountId",f.joint,"amount","1200")),List.of(Map.of("amount","1200")),List.of(Map.of("participantId",f.pa,"amount","100")),List.of(Map.of("participantId",f.pa,"amount","600"),Map.of("participantId",f.pa,"amount","600")))) {
            var invalid=new HashMap<>(body);invalid.put("payers",payers);assertThat(f.b.post(path,invalid).statusCode()).isEqualTo(400);
        }
        var foreign=new HashMap<>(body);foreign.put("payers",List.of(Map.of("sharedAccountId",f.bank,"amount","1200")));assertThat(f.b.post(path,foreign).statusCode()).isEqualTo(404);
        var categoryMismatch=new HashMap<>(body);categoryMismatch.put("categoryId",category(f.a,f.w,"INCOME"));assertThat(f.b.post(path,categoryMismatch).statusCode()).isEqualTo(400);
        var future=new HashMap<>(body);future.put("date",day(1));assertThat(f.b.post(path,future).statusCode()).isEqualTo(400);
        var old=new HashMap<>(body);old.put("date",day(-31));assertThat(f.b.post(path,old).statusCode()).isEqualTo(409);
        String dependent=aid(save(f.a,"/workspaces/"+f.w+"/dependents",Map.of("alias","Child","responsibleAdultParticipantId",f.pb)));
        var dependentPayer=new HashMap<>(body);dependentPayer.put("payers",List.of(Map.of("participantId",dependent,"amount","1200")));assertThat(f.b.post(path,dependentPayer).statusCode()).isEqualTo(400);
        var exact=new HashMap<>(body);exact.put("split",Map.of("method","EXACT","shares",List.of(Map.of("participantId",f.pa,"amount","500"),Map.of("participantId",dependent,"amount","700"))));save(f.b,path,exact);
        var percentage=new HashMap<>(body);percentage.put("split",Map.of("method","PERCENTAGE","shares",List.of(Map.of("participantId",f.pa,"percent","33.33"),Map.of("participantId",f.pb,"percent","66.67"))));save(f.b,path,percentage);
        assertThat(stranger.get(household(f.w)+"/balances").statusCode()).isEqualTo(404);
        var event=createPurchase(f);String update=household(f.w)+"/expenses/"+aid(event);body.put("reason","Reviewed correction");
        assertThat(f.b.write("PATCH",update,body,null,null).statusCode()).isEqualTo(428);
        assertThat(f.b.write("PATCH",update,body,null,"\"8\"").statusCode()).isEqualTo(412);
        assertThat(f.c.post(household(f.w)+"/split-preview?eventId="+aid(event),body).statusCode()).isEqualTo(403);
        assertThat(f.b.post(household(f.w)+"/split-preview?eventId="+aid(event),body).statusCode()).isEqualTo(200);
    }
    @Test void privateFundingLimitsReplayAndRelinkingPreserveExactlyOneMovement()throws Exception {
        var f=family();var event=createPurchase(f);String path=household(f.w)+"/events/"+aid(event)+"/my-funding";String payer=payer(event,f.pa);
        assertThat(f.b.post(path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","1"))).statusCode()).isEqualTo(404);
        assertThat(f.a.post(path,Map.of("payerRowId",payer,"privateWorkspaceId",f.w,"newPayment",Map.of("accountId",f.joint,"date",day(-2),"amount","1"))).statusCode()).isEqualTo(400);
        assertThat(f.a.post(path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal)).statusCode()).isEqualTo(400);
        assertThat(f.a.post(path,Map.of("payerRowId",jointPayer(event),"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","1"))).statusCode()).isEqualTo(400);
        assertThat(f.a.post(path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","601"))).statusCode()).isEqualTo(409);
        var credit=save(f.a,transactions(f.personal),movement(f.a,f.personal,f.bank,"INCOME","100",day(-2)));
        assertThat(f.a.post(path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"existingEventId",aid(credit))).statusCode()).isEqualTo(400);
        var link=save(f.a,path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","100","title","My explicit payment")));
        var existing=Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"existingEventId",link.get("privateEventId").asText());
        assertThat(f.a.post(path,existing).statusCode()).isEqualTo(409);
        assertThat(f.a.write("DELETE",path+"/"+aid(link),null,null,"\"2\"").statusCode()).isEqualTo(412);
        assertThat(f.a.write("DELETE",path+"/"+aid(link),null,null,"\"1\"").statusCode()).isEqualTo(204);
        save(f.a,path,existing);position(f.a,f.personal,f.bank,"1000.00");
        // Simulate separate user actions across rate windows while exercising the persistent link cap.
        for(int i=0;i<19;i++){NOW.set(NOW.get().plusSeconds(61));save(f.a,path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","1")));}
        assertThat(f.a.post(path,Map.of("payerRowId",payer,"privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","1"))).statusCode()).isEqualTo(409);
        assertThat(node(f.a.get(path)).get("items")).hasSize(20);assertThat(node(f.b.get(path)).get("items")).isEmpty();
    }
    @Test void sharedVoidsReverseExactlyAndRefundsMustBeVoidedInReverseOrder()throws Exception {
        var f=family();var event=createPurchase(f);String root=transactions(f.w)+"/"+aid(event);
        var refundBody=Map.of("date",day(-1),"amount","100","reason","Return","householdRefund",Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","100")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","100"))));
        var first=save(f.b,root+"/refunds",refundBody);var second=save(f.b,root+"/refunds",refundBody);
        assertThat(voided(f.b,transactions(f.w)+"/"+aid(first)).statusCode()).isEqualTo(409);assertThat(voided(f.b,root).statusCode()).isEqualTo(409);
        assertThat(voided(f.b,transactions(f.w)+"/"+aid(second)).statusCode()).isEqualTo(200);assertThat(voided(f.b,transactions(f.w)+"/"+aid(first)).statusCode()).isEqualTo(200);
        balance(f,f.pa,"400.00");balance(f,f.pb,"-200.00");
        assertThat(f.c.post(root+"/void-preview",null).statusCode()).isEqualTo(403);
        assertThat(node(f.b.post(root+"/void-preview",null)).get("allowed").asBoolean()).isTrue();
        String key=UUID.randomUUID().toString();var body=Map.of("reason","Void erroneous purchase");
        assertThat(f.b.write("POST",root+"/void",body,key,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(f.b.write("POST",root+"/void",body,key,"\"1\"").statusCode()).isEqualTo(200);
        position(f.a,f.w,f.joint,"2000.00");balance(f,f.pa,"0.00");balance(f,f.pb,"0.00");assertThat(summary(f.a,f.w).get("consumption").get("amount").asText()).isEqualTo("0.00");
        var contribution=save(f.b,household(f.w)+"/contributions",Map.of("participantId",f.pb,"sharedAccountId",f.joint,"date",day(0),"amount","50"));
        assertThat(voided(f.b,transactions(f.w)+"/"+aid(contribution)).statusCode()).isEqualTo(200);position(f.a,f.w,f.joint,"2000.00");
    }
    @Test void refundValidationRejectsWrongOriginsDuplicatesAndUnbalancedReductions()throws Exception {
        var f=family();var event=createPurchase(f);String path=transactions(f.w)+"/"+aid(event)+"/refunds";
        var body=new HashMap<String,Object>(Map.of("date",day(-1),"amount","100","reason","Return"));assertThat(f.b.post(path,body).statusCode()).isEqualTo(400);
        for(Object allocation:List.of(Map.of("payerReturns",List.of(Map.of("originalPayerRowId",UUID.randomUUID(),"amount","100")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","100"))),
            Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","100")),"shareReductions",List.of(Map.of("participantId",UUID.randomUUID(),"amount","100"))),
            Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","50")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","100"))),
            Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","50"),Map.of("originalPayerRowId",payer(event,f.pa),"amount","50")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","100"))),
            Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","100")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","50"),Map.of("participantId",f.pb,"amount","50"))))) {
            body.put("householdRefund",allocation);assertThat(f.b.post(path,body).statusCode()).isEqualTo(400);
        }
        body.put("householdRefund",Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","700")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","100"))));assertThat(f.b.post(path,body).statusCode()).isEqualTo(409);
        body.put("householdRefund",Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","100")),"shareReductions",List.of(Map.of("participantId",f.pb,"amount","500"))));assertThat(f.b.post(path,body).statusCode()).isEqualTo(409);
        body.put("date",day(-3));assertThat(f.b.post(path,body).statusCode()).isEqualTo(400);
    }
    @Test void databaseRejectsHistoryMutationAndUnbalancedAppendsWithoutAnEventUpdate()throws Exception {
        var f=family();var event=createPurchase(f);UUID w=UUID.fromString(f.w),id=UUID.fromString(aid(event));
        UUID revision=jdbc.queryForObject("select current_revision_id from financial_events where id=?",UUID.class,id);
        assertThatThrownBy(()->jdbc.update("update household_payers set amount=1 where revision_id=?",revision)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(()->jdbc.update("delete from household_shares where revision_id=?",revision)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        var tx=new org.springframework.transaction.support.TransactionTemplate(manager);
        assertThatThrownBy(()->tx.executeWithoutResult(s->jdbc.update("insert into household_payers(id,workspace_id,event_id,revision_id,participant_id,amount) values(?,?,?,?,?,1)",UUID.randomUUID(),w,id,revision,UUID.fromString(f.pb)))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->tx.executeWithoutResult(s->jdbc.update("insert into obligation_entries(id,workspace_id,event_id,revision_id,participant_id,signed_amount,reason) values(?,?,?,?,?,1,'Invalid append')",UUID.randomUUID(),w,id,revision,UUID.fromString(f.pa)))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->tx.executeWithoutResult(s->jdbc.update("insert into account_postings(id,workspace_id,event_id,revision_id,account_id,signed_amount,effective_date) values(?,?,?,?,?,1,?)",UUID.randomUUID(),w,id,revision,UUID.fromString(f.joint),today().minusDays(2)))).isInstanceOf(RuntimeException.class);
        position(f.a,f.w,f.joint,"1400.00");balance(f,f.pa,"400.00");
    }
    @Test void fullRefundClearsEveryPaiseAndNullRowsFailValidationBeforeWriting()throws Exception {
        var f=family();var body=purchase(f,"0.03","0.01","0.02");String path=household(f.w)+"/expenses";
        var invalid=new HashMap<>(body);invalid.put("payers",Arrays.asList((Object)null));assertThat(f.b.post(path,invalid).statusCode()).isEqualTo(400);
        invalid.put("payers",body.get("payers"));invalid.put("split",Map.of("method","EQUAL","shares",Arrays.asList((Object)null)));assertThat(f.b.post(path,invalid).statusCode()).isEqualTo(400);
        var event=save(f.b,path,body);var refund=Map.of("date",day(-1),"amount","0.03","reason","Full return","householdRefund",Map.of("payerReturns",List.of(Map.of("originalPayerRowId",payer(event,f.pa),"amount","0.01"),Map.of("originalPayerRowId",jointPayer(event),"amount","0.02")),"shareReductions",List.of(Map.of("participantId",f.pa,"amount","0.01"),Map.of("participantId",f.pb,"amount","0.01"),Map.of("participantId",f.pc,"amount","0.01"))));
        save(f.b,transactions(f.w)+"/"+aid(event)+"/refunds",refund);position(f.a,f.w,f.joint,"2000.00");balance(f,f.pa,"0.00");balance(f,f.pb,"0.00");balance(f,f.pc,"0.00");
        assertThat(summary(f.a,f.w).get("consumption").get("amount").asText()).isEqualTo("0.00");
        assertThat(f.b.post(transactions(f.w)+"/"+aid(event)+"/refunds",refund).statusCode()).isEqualTo(409);
    }
    @Test void jointContributorsMayLinkOnlyTheirOwnFundingAndAllowancesRequireOwner()throws Exception {
        var f=family();String path=household(f.w);var contribution=save(f.a,path+"/contributions",Map.of("participantId",f.pa,"sharedAccountId",f.joint,"date",day(-2),"amount","100"));
        String funding=path+"/events/"+aid(contribution)+"/my-funding";
        var link=save(f.a,funding,Map.of("privateWorkspaceId",f.personal,"newPayment",Map.of("accountId",f.bank,"date",day(-2),"amount","100")));
        position(f.a,f.personal,f.bank,"900.00");assertThat(summary(f.a,f.personal).get("consumption").get("amount").asText()).isEqualTo("0.00");
        assertThat(f.a.post(funding,Map.of("payerRowId",f.pa,"privateWorkspaceId",f.personal,"existingEventId",link.get("privateEventId").asText())).statusCode()).isEqualTo(400);
        assertThat(voided(f.a,transactions(f.w)+"/"+aid(contribution)).statusCode()).isEqualTo(200);position(f.a,f.personal,f.bank,"900.00");assertThat(node(f.a.get(funding)).get("items")).isEmpty();
        String dependent=aid(save(f.a,"/workspaces/"+f.w+"/dependents",Map.of("alias","Child","responsibleAdultParticipantId",f.pb)));
        var allowance=new HashMap<String,Object>(Map.of("fromAccountId",f.joint,"dependentId",dependent,"date",day(0),"amount","10"));
        assertThat(f.b.post(path+"/allowances",allowance).statusCode()).isEqualTo(403);assertThat(f.a.post(path+"/allowances",allowance).statusCode()).isEqualTo(400);
        allowance.put("toTrackedAccountId",f.joint);allowance.put("categoryId",category(f.a,f.w,"EXPENSE"));assertThat(f.a.post(path+"/allowances",allowance).statusCode()).isEqualTo(400);
        allowance.remove("categoryId");assertThat(f.a.post(path+"/allowances",allowance).statusCode()).isEqualTo(400);
        allowance.remove("toTrackedAccountId");allowance.put("dependentId",f.pa);assertThat(f.a.post(path+"/allowances",allowance).statusCode()).isEqualTo(400);
    }
}
