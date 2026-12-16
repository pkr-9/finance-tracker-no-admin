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
@Testcontainers @Import(RecurringIT.Providers.class)
class RecurringIT {
    static volatile boolean FAIL_POST=false;
    static final java.util.concurrent.atomic.AtomicReference<Instant> NOW=new java.util.concurrent.atomic.AtomicReference<>(Instant.now());
    static class ReportClock extends Clock {
        private final ZoneId zone;ReportClock(ZoneId zone){this.zone=zone;}
        @Override public ZoneId getZone(){return zone;}
        @Override public Clock withZone(ZoneId zone){return new ReportClock(zone);}
        @Override public Instant instant(){return NOW.get();}
    }
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("recurring_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/recurring-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary OutboxWriter budgetOutbox(JdbcTemplate jdbc){var delegate=new JdbcOutboxWriter(jdbc);return (type,id,version,payload)->{if(FAIL_POST&&type.equals("OCCURRENCE_POSTED"))throw new IllegalStateException("Synthetic recurring outbox failure");delegate.append(type,id,version,payload);};}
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

    String rules(String w){return "/workspaces/"+w+"/recurring-rules";}
    String occurrences(String w){return "/workspaces/"+w+"/occurrences";}
    Map<String,Object> template(Browser b,String w,String account,String amount)throws Exception {
        return Map.of("type","EXPENSE","accountId",account,"categoryId",category(b,w,"EXPENSE"),"amount",amount,"title","Rent");
    }
    Map<String,Object> input(Browser b,String w,String account,String frequency,String date)throws Exception {
        return Map.of("name","Rent plan","templateKind","BASIC","template",template(b,w,account,"100"),"frequency",frequency,"interval",1,"startDate",date,"timezone","Asia/Kolkata");
    }
    JsonNode list(Browser b,String w,String rule,String from,String to)throws Exception {
        var r=b.get(occurrences(w)+"?ruleId="+rule+"&from="+from+"&to="+to+"&limit=100");assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);return node(r);
    }
    JsonNode on(Browser b,String w,String rule,String date)throws Exception{return list(b,w,rule,date,date).get("items").get(0);}
    HttpResponse<String> outcome(Browser b,String w,JsonNode o,String action,Object body)throws Exception {
        return b.write("POST",occurrences(w)+"/"+aid(o)+"/"+action,body,UUID.randomUUID().toString(),"\""+o.get("version").asLong()+"\"");
    }
    HttpResponse<String> state(Browser b,String w,String rule,Object body)throws Exception{return b.write("POST",rules(w)+"/"+rule+"/state",body,UUID.randomUUID().toString(),tag(b,rules(w)+"/"+rule));}
    long cash(){return jdbc.queryForObject("select count(*) from financial_events where source='RECURRING'",Long.class);}
    void drain()throws Exception{Optional<JobStore.Lease> lease;while((lease=jobs.claim("RECURRING_GENERATE")).isPresent()){recurringJobs.handle(lease.get().payloadReference(),lease.get());assertThat(jobs.complete(lease.get())).isTrue();}}

    @Test void plansStaySeparateUntilExplicitPostAndResetPreservesCash()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","1000",day(-400)));
        var rule=save(b,rules(w),input(b,w,a,"DAILY",day(-1)));String id=aid(rule);assertThat(rule.get("generationPending").asBoolean()).isFalse();assertThat(cash()).isZero();position(b,w,a,"1000.00");
        var expected=node(b.get("/workspaces/"+w+"/reports/summary?from="+day(0)+"&to="+day(1)));
        assertThat(expected.get("consumption").get("amount").asText()).isEqualTo("0.00");assertThat(expected.get("expected").get("status").asText()).isEqualTo("AVAILABLE");
        assertThat(expected.get("expected").get("sources").get(0).get("complete").asBoolean()).isTrue();
        var occurrence=on(b,w,id,day(0));var post=outcome(b,w,occurrence,"posting",Map.of("actualInput",movement(b,w,a,"EXPENSE","120",day(0))));assertThat(post.statusCode()).withFailMessage(post.body()).isEqualTo(200);
        String event=node(post).get("eventId").asText();position(b,w,a,"880.00");assertThat(cash()).isEqualTo(1);assertThat(voided(b,transactions(w)+"/"+event).statusCode()).isEqualTo(409);
        var reset=outcome(b,w,node(post),"outcome-reset",Map.of("reason","Correct paid amount"));assertThat(reset.statusCode()).withFailMessage(reset.body()).isEqualTo(200);position(b,w,a,"880.00");assertThat(node(reset).get("eventId").isNull()).isTrue();
        assertThat(voided(b,transactions(w)+"/"+event).statusCode()).isEqualTo(200);position(b,w,a,"1000.00");
        assertThat(jdbc.queryForObject("select count(*) from recurring_outcomes",Long.class)).isEqualTo(2);
    }
    @Test void futureEditsPreservePastAndResolvedVersions()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400)));
        String id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(-2))));var old=on(b,w,id,day(0));var future=on(b,w,id,day(2));assertThat(outcome(b,w,future,"skip",Map.of("reason","Holiday")).statusCode()).isEqualTo(200);
        var edited=patch(b,rules(w)+"/"+id,Map.of("name","Updated rent","template",template(b,w,a,"150"),"reason","Price change"));assertThat(edited.statusCode()).withFailMessage(edited.body()).isEqualTo(200);
        assertThat(on(b,w,id,day(0)).get("expectedAmount").asText()).isEqualTo("100.00");assertThat(on(b,w,id,day(0)).get("version")).isEqualTo(old.get("version"));
        assertThat(on(b,w,id,day(1)).get("expectedAmount").asText()).isEqualTo("150.00");assertThat(on(b,w,id,day(1)).get("ruleVersion").asInt()).isEqualTo(2);
        assertThat(on(b,w,id,day(2)).get("status").asText()).isEqualTo("SKIPPED");assertThat(on(b,w,id,day(2)).get("ruleVersion").asInt()).isEqualTo(1);
        assertThat(patch(b,rules(w)+"/"+id,Map.of("name","Second edit")).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from recurring_revisions",Long.class)).isEqualTo(3);assertThat(cash()).isZero();
        assertThatThrownBy(()->jdbc.update("update recurring_revisions set title='tampered' where rule_id=?",UUID.fromString(id))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void pauseResumePoliciesAndStopKeepHistory()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400)));
        String id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(0)))),paused=day(0),missed=day(1);
        assertThat(state(b,w,id,Map.of("state","PAUSED")).statusCode()).isEqualTo(200);
        assertThat(outcome(b,w,on(b,w,id,paused),"posting",Map.of("actualInput",movement(b,w,a,"EXPENSE","100",paused))).statusCode()).isEqualTo(409);
        advance(b,3);assertThat(state(b,w,id,Map.of("state","ACTIVE")).statusCode()).isEqualTo(400);
        assertThat(state(b,w,id,Map.of("state","ACTIVE","missedDatesPolicy","SKIP")).statusCode()).isEqualTo(200);
        assertThat(on(b,w,id,missed).get("status").asText()).isEqualTo("SKIPPED");assertThat(on(b,w,id,paused).get("status").asText()).isEqualTo("OVERDUE");assertThat(on(b,w,id,day(0)).get("status").asText()).isEqualTo("EXPECTED");
        assertThat(state(b,w,id,Map.of("state","PAUSED")).statusCode()).isEqualTo(200);String kept=day(1);advance(b,2);
        assertThat(state(b,w,id,Map.of("state","ACTIVE","missedDatesPolicy","KEEP_EXPECTED")).statusCode()).isEqualTo(200);assertThat(on(b,w,id,kept).get("status").asText()).isEqualTo("OVERDUE");
        var resolved=outcome(b,w,on(b,w,id,day(2)),"skip",Map.of());assertThat(resolved.statusCode()).isEqualTo(200);
        assertThat(state(b,w,id,Map.of("state","STOPPED")).statusCode()).isEqualTo(200);assertThat(list(b,w,id,day(1),day(1)).get("items")).isEmpty();assertThat(on(b,w,id,day(2)).get("status").asText()).isEqualTo("SKIPPED");
        assertThat(state(b,w,id,Map.of("state","ACTIVE","missedDatesPolicy","KEEP_EXPECTED")).statusCode()).isEqualTo(409);assertThat(patch(b,rules(w)+"/"+id,Map.of("name","No restart")).statusCode()).isEqualTo(409);drain();assertThat(cash()).isZero();
    }
    @Test void backlogCheckpointsLeaseFencingAndReplayNeverDuplicateDatesOrNotices()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400)));
        var rule=save(b,rules(w),input(b,w,a,"DAILY",day(-300)));assertThat(rule.get("generationPending").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Long.class)).isEqualTo(100);
        var first=jobs.claim("RECURRING_GENERATE").orElseThrow();jdbc.update("update jobs set lease_expires_at=clock_timestamp()-interval '1 second' where id=?",first.id());
        var second=jobs.claim("RECURRING_GENERATE").orElseThrow();assertThatThrownBy(()->recurringJobs.handle(first.payloadReference(),first)).isInstanceOf(com.tracker.finance.shared.errors.PlatformException.class);
        recurringJobs.handle(second.payloadReference(),second);assertThat(jobs.complete(second)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Long.class)).isEqualTo(391);assertThat(jdbc.queryForObject("select count(*) from outbox_events where event_type='OCCURRENCE_DUE'",Long.class)).isEqualTo(301);
        jdbc.update("update recurring_rules set next_check_at=?",java.sql.Timestamp.from(NOW.get().minusSeconds(1)));recurringJobs.enqueueDue();recurringJobs.enqueueDue();drain();
        assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Long.class)).isEqualTo(391);assertThat(cash()).isZero();assertThat(node(b.get(rules(w)+"/"+aid(rule))).get("generationPending").asBoolean()).isFalse();
    }
    @Test void postingRaceAndReceiptsHaveOneFinancialEffect()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(0))));var o=on(b,w,id,day(0));
        String path=occurrences(w)+"/"+aid(o)+"/posting",csrf=node(b.get("/auth/csrf")).get("token").asText(),key=UUID.randomUUID().toString();var body=Map.of("actualInput",movement(b,w,a,"EXPENSE","100",day(0)));
        try(var pool=Executors.newFixedThreadPool(2)){var one=pool.submit(()->b.call("POST",path,body,key,"\"1\"",csrf));var two=pool.submit(()->b.call("POST",path,body,key,"\"1\"",csrf));assertThat(one.get().statusCode()).isEqualTo(200);assertThat(two.get().statusCode()).isEqualTo(200);}
        assertThat(cash()).isEqualTo(1);assertThat(b.write("POST",path,body,key,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(b.write("POST",path,Map.of("actualInput",movement(b,w,a,"EXPENSE","101",day(0))),key,"\"1\"").statusCode()).isEqualTo(409);
        assertThat(outcome(b,w,o,"skip",Map.of()).statusCode()).isEqualTo(412);
    }
    @Test void existingPaymentsMustMatchAndCanOnlyResolveOneOccurrence()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(0))));
        var paid=save(b,transactions(w),movement(b,w,a,"EXPENSE","123",day(0)));var income=save(b,transactions(w),movement(b,w,a,"INCOME","123",day(0)));var o=on(b,w,id,day(0));
        assertThat(outcome(b,w,o,"posting",Map.of()).statusCode()).isEqualTo(400);assertThat(outcome(b,w,o,"posting",Map.of("existingEventId",aid(paid),"actualInput",movement(b,w,a,"EXPENSE","100",day(0)))).statusCode()).isEqualTo(400);
        assertThat(outcome(b,w,o,"posting",Map.of("existingEventId",aid(income))).statusCode()).isEqualTo(400);
        var linked=outcome(b,w,o,"posting",Map.of("existingEventId",aid(paid)));assertThat(linked.statusCode()).withFailMessage(linked.body()).isEqualTo(200);assertThat(cash()).isZero();
        assertThat(outcome(b,w,on(b,w,id,day(1)),"posting",Map.of("existingEventId",aid(paid))).statusCode()).isEqualTo(409);
        save(b,transactions(w)+"/"+aid(paid)+"/refunds",Map.of("amount","3","date",day(0),"reason","Partial return"));
        assertThat(outcome(b,w,node(linked),"outcome-reset",Map.of()).statusCode()).isEqualTo(400);
        assertThat(outcome(b,w,node(linked),"outcome-reset",Map.of("reason","Detach")).statusCode()).isEqualTo(200);
        assertThat(outcome(b,w,on(b,w,id,day(0)),"posting",Map.of("existingEventId",aid(paid))).statusCode()).isEqualTo(409);
    }
    @Test void failedPostingRollsBackCashOutcomeAndCommandReceipt()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(0))));var o=on(b,w,id,day(0));
        FAIL_POST=true;assertThat(outcome(b,w,o,"posting",Map.of("actualInput",movement(b,w,a,"EXPENSE","100",day(0)))).statusCode()).isEqualTo(500);FAIL_POST=false;
        assertThat(cash()).isZero();assertThat(on(b,w,id,day(0)).get("status").asText()).isEqualTo("EXPECTED");assertThat(jdbc.queryForObject("select count(*) from recurring_outcomes",Long.class)).isZero();
        assertThat(outcome(b,w,o,"posting",Map.of("actualInput",movement(b,w,a,"EXPENSE","100",day(0)))).statusCode()).isEqualTo(200);
    }
    @Test void paginationFiltersAndCrossAreaAuthorization()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(-2))));var stranger=new Browser("stranger",true);
        assertThat(stranger.get(rules(w)).statusCode()).isEqualTo(404);assertThat(stranger.get(occurrences(w)).statusCode()).isEqualTo(404);
        var overdue=node(b.get(occurrences(w)+"?status=OVERDUE&from="+day(-2)+"&to="+day(2)+"&limit=1"));assertThat(overdue.get("items").size()).isEqualTo(1);String cursor=overdue.get("nextCursor").asText();
        assertThat(node(b.get(occurrences(w)+"?status=OVERDUE&from="+day(-2)+"&to="+day(2)+"&limit=1&cursor="+cursor)).get("items").size()).isEqualTo(1);
        assertThat(b.get(occurrences(w)+"?status=EXPECTED&from="+day(-2)+"&to="+day(2)+"&cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(b.get(occurrences(w)+"?from="+day(-366)+"&to="+day(0)).statusCode()).isEqualTo(400);assertThat(b.get(rules(w)+"?limit=101").statusCode()).isEqualTo(400);
        save(b,rules(w),input(b,w,a,"MONTHLY",day(0)));var page=node(b.get(rules(w)+"?limit=1"));assertThat(node(b.get(rules(w)+"?limit=1&cursor="+page.get("nextCursor").asText())).get("items").size()).isEqualTo(1);
        assertThat(node(b.get(rules(w)+"?state=PAUSED")).get("items")).isEmpty();assertThat(b.get(rules(w)+"/"+UUID.randomUUID()).statusCode()).isEqualTo(404);
        assertThat(outcome(b,w,on(b,w,id,day(0)),"outcome-reset",Map.of("reason","No outcome")).statusCode()).isEqualTo(409);
    }
    @Test void validationRejectsAmbiguousSchedulesAndMismatchedHouseholdTemplates()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400)));var body=new HashMap<>(input(b,w,a,"MONTHLY",day(0)));
        for(Object value:List.of(0,13,1.2,"1")){body.put("interval",value);assertThat(b.post(rules(w),body).statusCode()).isEqualTo(400);}body.put("interval",1);
        body.put("timezone","Mars/Olympus");assertThat(b.post(rules(w),body).statusCode()).isEqualTo(400);body.put("timezone","Asia/Kolkata");
        body.put("startDate",day(-367));assertThat(b.post(rules(w),body).statusCode()).isEqualTo(400);body.put("startDate",day(0));
        body.put("templateKind","HOUSEHOLD");assertThat(b.post(rules(w),body).statusCode()).isEqualTo(400);body.put("templateKind","BASIC");
        body.put("template",Map.of("type","EXPENSE"));assertThat(b.post(rules(w),body).statusCode()).isEqualTo(400);body.put("template",template(b,w,a,"100"));
        body.put("dayOfMonth",31);body.put("endDate",day(100));String id=aid(save(b,rules(w),body));
        assertThat(patch(b,rules(w)+"/"+id,Map.of()).statusCode()).isEqualTo(400);assertThat(b.write("PATCH",rules(w)+"/"+id,Map.of("name","Edit"),null,null).statusCode()).isEqualTo(428);
        var clear=new HashMap<String,Object>();clear.put("endDate",null);clear.put("dayOfMonth",null);assertThat(patch(b,rules(w)+"/"+id,clear).statusCode()).isEqualTo(200);
        assertThat(state(b,w,id,Map.of("state","ACTIVE")).statusCode()).isEqualTo(409);assertThat(state(b,w,id,Map.of("state","PAUSED","missedDatesPolicy","SKIP")).statusCode()).isEqualTo(400);
    }
    @Test void timezoneEditPreservesAppliedZoneAndOverdueBoundary()throws Exception {
        NOW.set(Instant.now().atZone(ZoneOffset.UTC).toLocalDate().atTime(12,30).toInstant(ZoneOffset.UTC));
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400)));
        var body=new HashMap<>(input(b,w,a,"DAILY",day(0)));body.put("timezone","Pacific/Pago_Pago");String id=aid(save(b,rules(w),body));
        String tomorrow=day(1);var old=on(b,w,id,tomorrow);assertThat(old.get("timezone").asText()).isEqualTo("Pacific/Pago_Pago");
        assertThat(patch(b,rules(w)+"/"+id,Map.of("timezone","Pacific/Kiritimati","interval",2)).statusCode()).isEqualTo(200);
        assertThat(on(b,w,id,tomorrow).get("timezone").asText()).isEqualTo("Pacific/Pago_Pago");assertThat(on(b,w,id,day(2)).get("timezone").asText()).isEqualTo("Pacific/Kiritimati");
        assertThat(on(b,w,id,day(0)).get("status").asText()).isEqualTo("EXPECTED");
        var newBody=new HashMap<>(body);newBody.put("timezone","Pacific/Kiritimati");String other=aid(save(b,rules(w),newBody));assertThat(on(b,w,other,day(0)).get("status").asText()).isEqualTo("OVERDUE");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where event_type='OCCURRENCE_DUE'",Long.class)).isGreaterThanOrEqualTo(3);
    }
    @Test void incompleteReportsCoverHistoricalRevisionsAndAccountFilters()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),other=aid(account(b,w,"Cash","CASH","0",day(-400)));
        String id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(-300))));
        assertThat(patch(b,rules(w)+"/"+id,Map.of("startDate",day(200))).statusCode()).isEqualTo(200);
        String path="/workspaces/"+w+"/reports/summary?from="+day(-100)+"&to="+day(0);
        var partial=node(b.get(path)).get("expected").get("sources").get(0);assertThat(partial.get("complete").asBoolean()).isFalse();assertThat(partial.get("items").get(0).get("definition").asText()).contains("Partial total");
        var unrelated=node(b.get(path+"&accountId="+other)).get("expected").get("sources").get(0);assertThat(unrelated.get("complete").asBoolean()).isTrue();
        drain();assertThat(node(b.get(path)).get("expected").get("sources").get(0).get("complete").asBoolean()).isTrue();
        assertThat(node(b.get("/workspaces/"+w+"/reports/summary?from="+day(100)+"&to="+day(250))).get("expected").get("sources").get(0).get("complete").asBoolean()).isFalse();
        assertThat(cash()).isZero();
    }
    @Test void householdOwnershipTransferKeepsGenerationAndCurrentPermissions()throws Exception {
        var owner=new Browser("owner",true);var member=new Browser("member",true);String w=create(owner,"HOUSEHOLD"),a=aid(account(owner,w,"Joint bank","BANK","0",day(-400)));join(owner,w,member);
        var body=new HashMap<>(input(owner,w,a,"DAILY",day(-300)));body.put("template",Map.of("type","INCOME","accountId",a,"categoryId",category(owner,w,"INCOME"),"amount","100","title","Joint contribution"));String id=aid(save(owner,rules(w),body));
        assertThat(member.get(rules(w)).statusCode()).isEqualTo(200);assertThat(member.post(rules(w),body).statusCode()).isEqualTo(403);assertThat(patch(member,rules(w)+"/"+id,Map.of("name","Not owner")).statusCode()).isEqualTo(403);
        owner.recent();assertThat(owner.write("POST","/workspaces/"+w+"/ownership-transfer",Map.of("newOwnerUserId",member.actor),UUID.randomUUID().toString(),etag(owner,w)).statusCode()).isEqualTo(200);
        drain();assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Long.class)).isEqualTo(391);assertThat(patch(owner,rules(w)+"/"+id,Map.of("name","Former owner")).statusCode()).isEqualTo(403);
        assertThat(patch(member,rules(w)+"/"+id,Map.of("name","New owner")).statusCode()).isEqualTo(200);
    }
    @Test void longPauseSkipAppliesToUngeneratedDatesAfterResume()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(0))));String missed=day(120);
        assertThat(state(b,w,id,Map.of("state","PAUSED")).statusCode()).isEqualTo(200);advance(b,150);
        assertThat(state(b,w,id,Map.of("state","ACTIVE","missedDatesPolicy","SKIP")).statusCode()).isEqualTo(200);drain();
        assertThat(on(b,w,id,missed).get("status").asText()).isEqualTo("SKIPPED");assertThat(on(b,w,id,day(0)).get("status").asText()).isEqualTo("EXPECTED");
        var skipped=on(b,w,id,missed);assertThat(outcome(b,w,skipped,"outcome-reset",Map.of("reason","Review missed payment")).statusCode()).isEqualTo(200);assertThat(on(b,w,id,missed).get("status").asText()).isEqualTo("OVERDUE");
    }
    @Test void templateReferencesMustBeActiveAndBelongToArea()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),foreign=create(b,"FREELANCE"),foreignAccount=aid(account(b,foreign,"Business","BANK","0",day(-400)));
        var body=new HashMap<>(input(b,w,a,"MONTHLY",day(0)));body.put("template",template(b,w,foreignAccount,"100"));assertThat(b.post(rules(w),body).statusCode()).isEqualTo(404);
        body.put("template",Map.of("type","EXPENSE","accountId",a,"categoryId",category(b,w,"INCOME"),"amount","100","title","Mismatch"));assertThat(b.post(rules(w),body).statusCode()).isEqualTo(400);
        assertThat(patch(b,accounts(w)+"/"+a,Map.of("archived",true)).statusCode()).isEqualTo(200);body.put("template",template(b,w,a,"100"));assertThat(b.post(rules(w),body).statusCode()).isEqualTo(409);
    }
    @Test void capIncludesStoppedRulesAndQueriesStayBounded()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"YEARLY",day(0))));
        new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(s->{
            var source=recurringStore.get(UUID.fromString(w),UUID.fromString(id));var v=recurringStore.revision(source.id(),1);
            for(int n=1;n<100;n++){UUID next=UUID.randomUUID();recurringStore.insert(new com.tracker.finance.modules.recurring.application.RecurringStore.Rule(next,source.workspaceId(),source.ownerId(),"Plan "+n,source.state(),1,1,null,null,null),new com.tracker.finance.modules.recurring.application.RecurringStore.Revision(next,v.workspaceId(),1,v.validFrom(),null,v.schedule(),v.kind(),v.template(),v.summary(),null));}
        });
        assertThat(state(b,w,id,Map.of("state","STOPPED")).statusCode()).isEqualTo(200);assertThat(b.post(rules(w),input(b,w,a,"YEARLY",day(0))).statusCode()).isEqualTo(409);
        var all=b.get(rules(w)+"?limit=100");assertThat(node(all).get("items").size()).isEqualTo(100);assertThat(all.body().length()).isLessThan(150000);
    }
    @Test void revokedOwnerAndPausedRulesDoNotGenerateInBackground()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),a=aid(account(b,w,"Bank","BANK","0",day(-400))),id=aid(save(b,rules(w),input(b,w,a,"DAILY",day(-300))));
        assertThat(state(b,w,id,Map.of("state","PAUSED")).statusCode()).isEqualTo(200);drain();assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Long.class)).isEqualTo(100);
        assertThat(state(b,w,id,Map.of("state","ACTIVE","missedDatesPolicy","KEEP_EXPECTED")).statusCode()).isEqualTo(200);jdbc.update("update identity_users set status='DELETING' where id=?",b.actor);drain();
        assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Long.class)).isEqualTo(200);assertThat(cash()).isZero();
    }
}

