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
@Testcontainers @Import({LedgerIT.Providers.class,LedgerIT.Probe.class})
class LedgerIT {
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("ledger_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/ledger-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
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
    @RestController @com.tracker.finance.shared.errors.TargetApi @io.swagger.v3.oas.annotations.Hidden
    static class Probe {
        final LedgerWriter writer;final LedgerRead read;final LedgerCapacity capacity;
        final org.springframework.transaction.support.TransactionTemplate tx;
        Probe(LedgerWriter writer,LedgerRead read,LedgerCapacity capacity,org.springframework.transaction.PlatformTransactionManager manager){this.writer=writer;this.read=read;this.capacity=capacity;tx=new org.springframework.transaction.support.TransactionTemplate(manager);}
        record Post(List<Draft> drafts,UUID reservation) {}
        record Revision(List<Change> changes,String reason,boolean voiding) {}
        record Reservation(int count,Instant expiresAt) {}
        @PostMapping("/api/v1/ledger-probe/post") Object post(@RequestBody Post body){return tx.execute(s->writer.post(UUID.randomUUID(),"MANUAL",body.drafts(),body.reservation()));}
        @PostMapping("/api/v1/ledger-probe/revise") Object revise(@RequestBody Revision body){return tx.execute(s->body.voiding()?writer.voidGroup(body.changes(),body.reason()):writer.correct(body.changes(),body.reason()));}
        @PostMapping("/api/v1/ledger-probe/{w}/reservations/{id}") void reserve(@PathVariable UUID w,@PathVariable UUID id,@RequestBody Reservation body){tx.executeWithoutResult(s->capacity.reserve(w,id,body.count(),body.expiresAt()));}
        @DeleteMapping("/api/v1/ledger-probe/{w}/reservations/{id}") void release(@PathVariable UUID w,@PathVariable UUID id){tx.executeWithoutResult(s->capacity.release(w,id));}
        @GetMapping("/api/v1/ledger-probe/{w}/accounts/{id}") Object position(@PathVariable UUID w,@PathVariable UUID id,@RequestParam LocalDate date){return tx.execute(s->read.position(w,id,date));}
    }
    String accounts(String w){return "/workspaces/"+w+"/accounts";}
    String categories(String w){return "/workspaces/"+w+"/categories";}
    JsonNode account(Browser b,String w,String name,String type,String amount,String date)throws Exception {
        var r=b.post(accounts(w),Map.of("name",name,"type",type,"openingBalance",amount,"openingDate",date));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(201);return node(r);
    }
    String tag(Browser b,String path)throws Exception{return b.get(path).headers().firstValue("ETag").orElseThrow();}
    UUID category(Browser b,String w,String type)throws Exception {for(var c:node(b.get(categories(w))))if(c.get("applicableTo").asText().equals(type))return UUID.fromString(c.get("id").asText());throw new IllegalStateException();}
    Draft draft(String w,Kind kind,String account,UUID category,String amount,String date){
        Money m=Money.parse(amount);return new Draft(UUID.fromString(w),kind,LocalDate.parse(date),"Synthetic entry",null,m,List.of(new Posting(UUID.fromString(account),kind==Kind.EXPENSE?m.negate():m)),category==null?List.of():List.of(new Effect(category,kind==Kind.INCOME?"INCOME":"CONSUMPTION",m)));
    }
    JsonNode post(Browser b,List<Draft> drafts)throws Exception {var r=b.post("/ledger-probe/post",Map.of("drafts",drafts));assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);return node(r);}
    Change change(String w,JsonNode event,long version,Draft replacement){return new Change(UUID.fromString(w),UUID.fromString(event.get("eventId").asText()),version,replacement);}
    HttpResponse<String> revise(Browser b,List<Change> changes,boolean voiding,String reason)throws Exception{return b.post("/ledger-probe/revise",Map.of("changes",changes,"voiding",voiding,"reason",reason));}
    @Test void openingSignsExactMoneyAndHistory()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");
        var bank=account(b,w,"Bank","BANK","999999999.99","2024-01-01");var card=account(b,w,"Card","CREDIT_CARD","-1200.55","2024-01-01");
        assertThat(bank.get("position").asText()).isEqualTo("999999999.99");assertThat(card.get("owedAmount").asText()).isEqualTo("1200.55");
        assertThat(jdbc.queryForObject("select count(*) from report_effects",Integer.class)).isZero();
        String path=accounts(w)+"/"+card.get("id").asText(),key=UUID.randomUUID().toString(),etag=tag(b,path);
        var body=Map.of("openingDate","2023-12-31","openingBalance","250.25","reason","Correct statement credit");
        var r=b.write("POST",path+"/opening-correction",body,key,etag);assertThat(r.statusCode()).withFailMessage(r.body()).isEqualTo(200);
        assertThat(node(r).get("account").get("owedAmount").asText()).isEqualTo("0.00");
        assertThat(b.write("POST",path+"/opening-correction",body,key,etag).statusCode()).isEqualTo(200);
        assertThat(node(b.get(path)).get("openingHistory").size()).isEqualTo(2);
        assertThat(node(b.get("/ledger-probe/"+w+"/accounts/"+card.get("id").asText()+"?date=2023-12-31")).asText()).isEqualTo("250.25");
        assertThat(jdbc.queryForObject("select count(*) from account_postings where reversal_of is not null",Integer.class)).isEqualTo(1);
        assertThat(b.post(path+"/opening-correction",body).statusCode()).isEqualTo(428);
        assertThat(b.write("POST",path+"/opening-correction",body,UUID.randomUUID().toString(),etag).statusCode()).isEqualTo(412);
    }
    @Test void inputsAreStrictAndFailedCreationIsAtomic()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");
        for(Object amount:List.of(1,"1e2","1.001","1000000000","--1"))assertThat(b.post(accounts(w),Map.of("name","Invalid","type","CASH","openingDate","2024-01-01","openingBalance",amount)).statusCode()).isEqualTo(400);
        for(String date:List.of("2024-02-30","0000-01-01","9999-12-31","2024-1-01"))assertThat(b.post(accounts(w),Map.of("name","Invalid","type","CASH","openingDate",date,"openingBalance","0")).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from accounts",Integer.class)).isZero();assertThat(jdbc.queryForObject("select active_event_count from usage_counters",Integer.class)).isZero();
        var body=Map.of("name","Wallet","type","WALLET","openingDate","2024-01-01","openingBalance","0");String key=UUID.randomUUID().toString();
        assertThat(b.write("POST",accounts(w),body,null,null).statusCode()).isEqualTo(400);
        var first=b.write("POST",accounts(w),body,key,null);assertThat(first.statusCode()).isEqualTo(201);assertThat(node(b.write("POST",accounts(w),body,key,null)).get("id")).isEqualTo(node(first).get("id"));
        assertThat(b.post(accounts(w),Map.of("name"," wallet ","type","CASH","openingDate","2024-01-01","openingBalance","0")).statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(1);
    }
    @Test void ownerMemberAndForeignResourceBoundaries()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);String w=create(a,"HOUSEHOLD"),privateW=create(a,"PERSONAL");join(a,w,b);
        var account=account(a,w,"Shared cash","CASH","0","2024-01-01");String path=accounts(w)+"/"+account.get("id").asText();
        assertThat(b.get(accounts(w)).statusCode()).isEqualTo(200);assertThat(b.get(categories(w)).statusCode()).isEqualTo(200);
        assertThat(b.write("PATCH",path,Map.of("name","Changed"),null,tag(b,path)).statusCode()).isEqualTo(403);
        assertThat(b.get(accounts(privateW)).statusCode()).isEqualTo(404);assertThat(a.get(accounts(privateW)+"/"+account.get("id").asText()).statusCode()).isEqualTo(404);
        assertThat(b.post(categories(w),Map.of("name","New","applicableTo","EXPENSE")).statusCode()).isEqualTo(403);
        jdbc.update("update memberships set status='REMOVED' where workspace_id=? and user_id=?",UUID.fromString(w),b.actor);assertThat(b.get(path).statusCode()).isEqualTo(404);
        jdbc.update("update workspaces set status='CLOSING' where id=?",UUID.fromString(w));assertThat(a.write("PATCH",path,Map.of("archived",true),null,tag(a,path)).statusCode()).isEqualTo(409);
    }
    @Test void accountAndCategoryArchiveRenameAndStaleEdits()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");var a=account(b,w,"Cash","CASH","100","2024-01-01");String path=accounts(w)+"/"+a.get("id").asText(),etag=tag(b,path);
        assertThat(b.write("PATCH",path,Map.of("name","Pocket","archived",true),null,etag).statusCode()).isEqualTo(200);
        assertThat(node(b.get(accounts(w))).size()).isZero();assertThat(node(b.get(accounts(w)+"?includeArchived=true")).size()).isEqualTo(1);
        assertThat(b.write("PATCH",path,Map.of("name","Old"),null,etag).statusCode()).isEqualTo(412);
        assertThat(b.write("PATCH",path,Map.of(),null,tag(b,path)).statusCode()).isEqualTo(400);
        assertThat(b.write("PATCH",path,Map.of("type","BANK"),null,tag(b,path)).statusCode()).isEqualTo(400);
        assertThat(b.write("PATCH",path,Map.of("archived",false),null,tag(b,path)).statusCode()).isEqualTo(200);
        var c=b.post(categories(w),Map.of("name","Food","applicableTo","EXPENSE"));assertThat(c.statusCode()).isEqualTo(201);String cp=categories(w)+"/"+node(c).get("id").asText();
        assertThat(b.post(categories(w),Map.of("name"," food ","applicableTo","EXPENSE")).statusCode()).isEqualTo(409);
        assertThat(b.post(categories(w),Map.of("name","Food","applicableTo","INCOME")).statusCode()).isEqualTo(201);
        assertThat(b.write("PATCH",cp,Map.of("name","Groceries","archived",true),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(node(b.get(categories(w))).size()).isEqualTo(3);assertThat(node(b.get(categories(w)+"?includeArchived=true")).size()).isEqualTo(4);
        assertThat(b.write("PATCH",cp,Map.of("archived",false),null,"\"1\"").statusCode()).isEqualTo(412);
        assertThat(b.write("PATCH",categories(w)+"/"+category(b,w,"EXPENSE"),Map.of("archived",true),null,"\"1\"").statusCode()).isEqualTo(409);
        assertThat(b.write("PATCH",cp,Map.of(),null,"\"2\"").statusCode()).isEqualTo(400);
        assertThat(b.write("PATCH",cp,Map.of("name","Uncategorized"),null,"\"2\"").statusCode()).isEqualTo(409);
        assertThat(b.write("PATCH",cp,Map.of("archived",false),null,"\"2\"").statusCode()).isEqualTo(200);
    }
    @Test void correctionAndVoidReverseOnlyCurrentEffectsAtOriginalDates()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),id=account(b,w,"Cash","CASH","100","2024-01-01").get("id").asText();
        UUID cat=category(b,w,"EXPENSE");var first=post(b,List.of(draft(w,Kind.EXPENSE,id,cat,"10.10","2024-01-02"))).get(0);
        assertThat(revise(b,List.of(change(w,first,1,draft(w,Kind.EXPENSE,id,cat,"20.20","2024-01-03"))),false,"Correct amount and date").statusCode()).isEqualTo(200);
        assertThat(revise(b,List.of(change(w,first,2,draft(w,Kind.EXPENSE,id,cat,"30.30","2024-01-04"))),false,"Second correction").statusCode()).isEqualTo(200);
        assertThat(node(b.get("/ledger-probe/"+w+"/accounts/"+id+"?date=2024-01-03")).asText()).isEqualTo("100.00");
        assertThat(node(b.get(accounts(w)+"/"+id)).get("position").asText()).isEqualTo("69.70");
        assertThat(jdbc.queryForObject("select sum(signed_amount) from report_effects",java.math.BigDecimal.class)).isEqualByComparingTo("30.30");
        assertThat(revise(b,List.of(change(w,first,3,null)),true,"Duplicate record").statusCode()).isEqualTo(200);
        assertThat(node(b.get(accounts(w)+"/"+id)).get("position").asText()).isEqualTo("100.00");
        assertThat(jdbc.queryForObject("select sum(signed_amount) from report_effects",java.math.BigDecimal.class)).isEqualByComparingTo("0");
        assertThat(revise(b,List.of(change(w,first,4,null)),true,"Again").statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select active_event_count from usage_counters",Integer.class)).isEqualTo(1);
    }
    @Test void archivedReferencesCanBePreservedButNotNewlySelected()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),id=account(b,w,"Cash","CASH","0","2024-01-01").get("id").asText();UUID cat=UUID.fromString(node(b.post(categories(w),Map.of("name","Food","applicableTo","EXPENSE"))).get("id").asText());
        Draft d=draft(w,Kind.EXPENSE,id,cat,"1","2024-01-02");var event=post(b,List.of(d)).get(0);String path=accounts(w)+"/"+id;
        assertThat(b.write("PATCH",path,Map.of("archived",true),null,tag(b,path)).statusCode()).isEqualTo(200);
        assertThat(b.write("PATCH",categories(w)+"/"+cat,Map.of("archived",true),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(revise(b,List.of(change(w,event,1,d)),false,"Keep references").statusCode()).isEqualTo(200);
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(d))).statusCode()).isEqualTo(409);
        b.write("PATCH",path,Map.of("archived",false),null,tag(b,path));assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(d))).statusCode()).isEqualTo(409);
    }
    @Test void openingBoundaryAndCategoryTypePreventInvalidPostings()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),id=account(b,w,"Cash","CASH","0","2024-02-01").get("id").asText();UUID cat=category(b,w,"EXPENSE");
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(draft(w,Kind.EXPENSE,id,cat,"1","2024-01-31")))).statusCode()).isEqualTo(409);
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(draft(w,Kind.INCOME,id,cat,"1","2024-02-02")))).statusCode()).isEqualTo(400);
        post(b,List.of(draft(w,Kind.EXPENSE,id,cat,"1","2024-02-02")));String path=accounts(w)+"/"+id;
        assertThat(b.write("POST",path+"/opening-correction",Map.of("openingDate","2024-02-03","openingBalance","0","reason","Too late"),UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(409);
        assertThat(b.write("POST",path+"/opening-correction",Map.of("openingDate","2024-02-02","openingBalance","0","reason","Boundary"),UUID.randomUUID().toString(),tag(b,path)).statusCode()).isEqualTo(200);
    }
    @Test void crossAreaGroupsCommitCorrectAndVoidTogether()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),v=create(b,"FREELANCE");String a=account(b,w,"Bank","BANK","100","2024-01-01").get("id").asText(),c=account(b,v,"Work","BANK","0","2024-01-01").get("id").asText();
        Draft debit=new Draft(UUID.fromString(w),Kind.TRANSFER_LEG,LocalDate.parse("2024-01-02"),"Transfer",null,Money.parse("25"),List.of(new Posting(UUID.fromString(a),Money.parse("-25"))),List.of());
        Draft credit=draft(v,Kind.TRANSFER_LEG,c,null,"25","2024-01-02");var pair=post(b,List.of(debit,credit));
        assertThat(revise(b,List.of(change(w,pair.get(0),1,null)),true,"One side").statusCode()).isEqualTo(409);
        assertThat(revise(b,List.of(change(w,pair.get(0),1,debit),change(v,pair.get(1),1,credit)),false,"Pair correction").statusCode()).isEqualTo(200);
        assertThat(revise(b,List.of(change(w,pair.get(0),2,null),change(v,pair.get(1),2,null)),true,"Cancel pair").statusCode()).isEqualTo(200);
        assertThat(node(b.get(accounts(w)+"/"+a)).get("position").asText()).isEqualTo("100.00");assertThat(node(b.get(accounts(v)+"/"+c)).get("position").asText()).isEqualTo("0.00");
        Draft foreign=draft(v,Kind.TRANSFER_LEG,a,null,"25","2024-01-02");int count=jdbc.queryForObject("select count(*) from financial_events",Integer.class);
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(debit,foreign))).statusCode()).isEqualTo(404);assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(count);
    }
    @Test void databaseRejectsCrossWorkspaceAndHistoryMutation()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL"),v=create(b,"FREELANCE");account(b,w,"Cash","CASH","1","2024-01-01");account(b,v,"Cash","CASH","2","2024-01-01");
        assertThatThrownBy(()->jdbc.update("update account_postings set signed_amount=0")).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->jdbc.update("delete from event_revisions")).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->jdbc.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) select gen_random_uuid(),?,account_id,event_id,revision_id,signed_amount,effective_date from account_postings where workspace_id=?",UUID.fromString(v),UUID.fromString(w))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->jdbc.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date,reversal_of) select gen_random_uuid(),workspace_id,account_id,event_id,revision_id,99,effective_date,id from account_postings limit 1")).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void boundedCategoriesAndExpiredReservationsPreserveCapacity()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");String id=account(b,w,"Cash","CASH","0","2024-01-01").get("id").asText();
        jdbc.update("insert into categories(id,workspace_id,name,normalized_name,applicable_type) select gen_random_uuid(),?,'Fixture '||n,'fixture '||n,'EXPENSE' from generate_series(1,198) n",UUID.fromString(w));
        assertThat(node(b.get(categories(w))).size()).isEqualTo(200);assertThat(b.post(categories(w),Map.of("name","Overflow","applicableTo","INCOME")).statusCode()).isEqualTo(409);
        UUID reservation=UUID.randomUUID();String path="/ledger-probe/"+w+"/reservations/"+reservation;
        Instant expiry=Instant.now().plusSeconds(300).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        assertThat(b.post(path,Map.of("count",0,"expiresAt",expiry.toString())).statusCode()).isEqualTo(400);
        assertThat(b.post(path,Map.of("count",2001,"expiresAt",expiry.toString())).statusCode()).isEqualTo(400);
        assertThat(b.post(path,Map.of("count",1,"expiresAt",Instant.now().minusSeconds(1).toString())).statusCode()).isEqualTo(400);
        assertThat(b.post(path,Map.of("count",1,"expiresAt",Instant.now().plusSeconds(90000).toString())).statusCode()).isEqualTo(400);
        assertThat(b.post(path,Map.of("count",1,"expiresAt",expiry.toString())).statusCode()).isEqualTo(200);
        assertThat(b.post(path,Map.of("count",2,"expiresAt",expiry.toString())).statusCode()).isEqualTo(409);
        jdbc.update("update capacity_reservations set expires_at=now()-interval '1 second' where id=?",reservation);
        Draft income=draft(w,Kind.INCOME,id,category(b,w,"INCOME"),"1","2024-01-02");
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(income),"reservation",reservation)).statusCode()).isEqualTo(409);
        post(b,List.of(income));assertThat(jdbc.queryForObject("select active_event_count from usage_counters",Integer.class)).isEqualTo(2);
    }
    @Test void concurrentAccountCapAndCapacityReservations()throws Exception {
        var b=new Browser("owner",true);String w=create(b,"PERSONAL");for(int i=0;i<19;i++)account(b,w,"Account "+i,"CASH","0","2024-01-01");
        String csrf=node(b.get("/auth/csrf")).get("token").asText();
        try(var pool=Executors.newFixedThreadPool(2)){
            List<Future<Integer>> futures=new ArrayList<>();for(int i=0;i<2;i++){int n=i;futures.add(pool.submit(()->b.call("POST",accounts(w),Map.of("name","Concurrent "+n,"type","CASH","openingBalance","0","openingDate","2024-01-01"),UUID.randomUUID().toString(),null,csrf).statusCode()));}
            assertThat(List.of(futures.get(0).get(),futures.get(1).get())).containsExactlyInAnyOrder(201,409);
        }
        assertThat(jdbc.queryForObject("select account_count from usage_counters",Integer.class)).isEqualTo(20);
        String id=node(b.get(accounts(w))).get(0).get("id").asText();UUID cat=category(b,w,"INCOME"),reservation=UUID.randomUUID();String path="/ledger-probe/"+w+"/reservations/"+reservation;
        jdbc.update("update usage_counters set active_event_count=9998 where workspace_id=?",UUID.fromString(w));
        var reserve=Map.of("count",2,"expiresAt",Instant.now().plusSeconds(600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());assertThat(b.post(path,reserve).statusCode()).isEqualTo(200);assertThat(b.post(path,reserve).statusCode()).isEqualTo(200);
        Draft income=draft(w,Kind.INCOME,id,cat,"1","2024-01-02");assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(income))).statusCode()).isEqualTo(409);
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(income),"reservation",reservation)).statusCode()).isEqualTo(200);
        assertThat(b.write("DELETE",path,null,null,null).statusCode()).isEqualTo(200);post(b,List.of(income));
        assertThat(b.post("/ledger-probe/post",Map.of("drafts",List.of(income))).statusCode()).isEqualTo(409);
    }
}
