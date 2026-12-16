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
import static org.assertj.core.api.Assertions.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true"})
@Testcontainers @Import({WorkspaceIT.Providers.class,WorkspaceIT.ScopeProbe.class})
class WorkspaceIT {
    static final String PASSWORD="Synthetic workspace phrase 41!",ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("workspace_tests").withUsername("synthetic").withPassword("synthetic");
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @org.springframework.web.bind.annotation.RestController @com.tracker.finance.shared.errors.TargetApi @io.swagger.v3.oas.annotations.Hidden
    static class ScopeProbe {
        private final com.tracker.finance.modules.workspace.application.ParticipantLookup participants;
        private final org.springframework.transaction.support.TransactionTemplate tx;
        ScopeProbe(com.tracker.finance.modules.workspace.application.ParticipantLookup participants,org.springframework.transaction.PlatformTransactionManager manager){this.participants=participants;tx=new org.springframework.transaction.support.TransactionTemplate(manager);}
        @org.springframework.web.bind.annotation.GetMapping("/api/v1/workspace-probe/{w}/{p}")
        Object get(@org.springframework.web.bind.annotation.PathVariable UUID w,@org.springframework.web.bind.annotation.PathVariable UUID p){return tx.execute(s->participants.requireActive(w,p));}
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{Path path=Path.of("target/workspace-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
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
    @Autowired com.tracker.finance.modules.workspace.application.WorkspaceAccess access;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;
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
    @Test void notificationReferenceDoesNotBlockWorkspaceActivity() throws Exception {
        var owner = new Browser("fanout", true);
        UUID workspace = UUID.fromString(create(owner, "HOUSEHOLD"));
        var tx = new org.springframework.transaction.support.TransactionTemplate(manager);
        // A concurrent notification insert holds this foreign-key lock until commit.
        // A FOR UPDATE workspace read would wait behind it and risk a lock cycle.
        tx.executeWithoutResult(status -> {
            jdbc.queryForObject("select id from workspaces where id=? for key share", UUID.class, workspace);
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var task = pool.submit(() -> tx.execute(inner -> {
                    jdbc.execute("set local lock_timeout='2s'");
                    return com.tracker.finance.modules.identity.application.BackgroundActor.run(owner.actor, 1,
                        () -> access.requireWritable(workspace).actorId());
                }));
                try {
                    assertThat(task.get(5, TimeUnit.SECONDS)).isEqualTo(owner.actor);
                } catch (Exception ex) {
                    throw new AssertionError("A notification FK check blocked workspace access", ex);
                }
            }
        });
    }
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
    @Test void privateAreasAreUniqueVerifiedAndIdempotent()throws Exception {
        var unverified=new Browser("pending",false);assertThat(unverified.get("/workspaces").statusCode()).isEqualTo(403);
        var a=new Browser("adult",true);var body=Map.of("kind","PERSONAL","name","My money","timezone","Asia/Kolkata");String key=UUID.randomUUID().toString();
        assertThat(a.write("POST","/workspaces",body,null,null).statusCode()).isEqualTo(400);
        var first=a.write("POST","/workspaces",body,key,null);assertThat(first.statusCode()).isEqualTo(201);
        assertThat(node(a.write("POST","/workspaces",body,key,null)).get("id")).isEqualTo(node(first).get("id"));
        assertThat(a.write("POST","/workspaces",Map.of("kind","FREELANCE","name","Other","timezone","Asia/Kolkata"),key,null).statusCode()).isEqualTo(409);
        assertThat(a.post("/workspaces",body).statusCode()).isEqualTo(409);create(a,"FREELANCE");assertThat(node(a.get("/workspaces")).get("items").size()).isEqualTo(2);
        assertThat(a.post("/workspaces",Map.of("kind","HOUSEHOLD","name","Bad","timezone","invalid","ownerUserId",UUID.randomUUID())).statusCode()).isEqualTo(400);
    }
    @Test void twoUsersAndHouseholdsCannotCrossScope()throws Exception {
        var a=new Browser("alpha",true);var b=new Browser("beta",true);String privateArea=create(a,"PERSONAL"),houseA=create(a,"HOUSEHOLD"),houseB=create(b,"HOUSEHOLD");
        assertThat(b.get("/workspaces/"+privateArea).statusCode()).isEqualTo(404);assertThat(b.get("/workspaces/"+houseA+"/members").statusCode()).isEqualTo(404);
        join(a,houseA,b);assertThat(b.get("/workspaces/"+houseA).statusCode()).isEqualTo(200);
        assertThat(b.get("/workspaces/"+houseA+"/invitations").statusCode()).isEqualTo(403);
        assertThat(a.get("/workspaces/"+houseB).statusCode()).isEqualTo(404);
        String members=b.get("/workspaces/"+houseA+"/members").body();assertThat(members).doesNotContain("@example.invalid","password","normalized_email");
        assertThat(a.get("/workspaces/"+privateArea+"/members").statusCode()).isEqualTo(404);
    }
    @Test void settingsNeedOwnerAndFreshEtag()throws Exception {
        var a=new Browser("alpha",true);var b=new Browser("beta",true);String w=create(a,"HOUSEHOLD");join(a,w,b);String path="/workspaces/"+w;
        assertThat(b.write("PATCH",path,Map.of("name","No"),null,etag(b,w)).statusCode()).isEqualTo(403);
        assertThat(a.write("PATCH",path,Map.of("name","New"),null,null).statusCode()).isEqualTo(428);
        String old=etag(a,w);assertThat(a.write("PATCH",path,Map.of("name","New","timezone","Europe/London"),null,old).statusCode()).isEqualTo(200);
        assertThat(a.write("PATCH",path,Map.of("name","Stale"),null,old).statusCode()).isEqualTo(412);
        assertThat(a.write("PATCH",path,Map.of("timezone","Invalid/Zone"),null,etag(a,w)).statusCode()).isEqualTo(400);
        assertThat(a.write("PATCH",path,Map.of(),null,etag(a,w)).statusCode()).isEqualTo(400);
    }
    @Test void encryptedInviteRequiresRecipientPreviewAndExplicitAcceptance()throws Exception {
        var owner=new Browser("owner",true);var recipient=new Browser("recipient",true);var stranger=new Browser("stranger",true);String w=create(owner,"HOUSEHOLD");String id=invite(owner,w,recipient.email);
        var saved=jdbc.queryForMap("select * from invitations where id=?",UUID.fromString(id));assertThat(saved.get("email_digest").toString()).doesNotContain(recipient.email);
        assertThat(new String((byte[])saved.get("email_cipher"),java.nio.charset.StandardCharsets.UTF_8)).doesNotContain(recipient.email);
        String token=token(recipient.email);assertThat(saved.get("token_digest")).isNotEqualTo(token);assertThat(owner.get("/workspaces/"+w+"/invitations").body()).doesNotContain(token);
        assertThat(stranger.post("/invitations/resolve",Map.of("token",token)).statusCode()).isEqualTo(400);
        var preview=recipient.post("/invitations/resolve",Map.of("token",token));assertThat(preview.statusCode()).isEqualTo(200);assertThat(preview.body()).contains("sharingSummary").doesNotContain(recipient.email,owner.email);
        assertThat(recipient.get("/workspaces/"+w).statusCode()).isEqualTo(404);
        assertThat(recipient.post("/invitations/acceptance",Map.of("token",token,"acknowledgedSharedVisibility",false)).statusCode()).isEqualTo(400);
        String key=UUID.randomUUID().toString();var body=Map.of("token",token,"acknowledgedSharedVisibility",true);
        assertThat(recipient.write("POST","/invitations/acceptance",body,key,null).statusCode()).isEqualTo(200);
        assertThat(recipient.write("POST","/invitations/acceptance",body,key,null).statusCode()).isEqualTo(200);
        assertThat(recipient.post("/invitations/acceptance",body).statusCode()).isEqualTo(400);
        assertThat(recipient.post("/invitations/resolve",Map.of("token",token)).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select envelope is null from invitation_mail where id=?",Boolean.class,UUID.fromString(id))).isTrue();
    }
    @Test void expiryRevocationAndEmailChangeInvalidateLinks()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);String w=create(a,"HOUSEHOLD"),id=invite(a,w,b.email),t=token(b.email);
        jdbc.update("update invitations set expires_at=now()-interval '1 second' where id=?",UUID.fromString(id));assertThat(b.post("/invitations/resolve",Map.of("token",t)).statusCode()).isEqualTo(400);
        jdbc.execute("truncate rate_limit_windows");String next=invite(a,w,b.email);String link=token(b.email);assertThat(next).isNotEqualTo(id);
        jdbc.update("update identity_users set normalized_email='changed@example.invalid' where id=?",b.actor);assertThat(b.post("/invitations/resolve",Map.of("token",link)).statusCode()).isEqualTo(400);
        jdbc.update("update identity_users set normalized_email=? where id=?",b.email,b.actor);
        assertThat(a.write("DELETE","/workspaces/"+w+"/invitations/"+next,null,null,"\"99\"").statusCode()).isEqualTo(412);
        assertThat(a.write("DELETE","/workspaces/"+w+"/invitations/"+next,null,null,"\"1\"").statusCode()).isEqualTo(204);
        assertThat(b.post("/invitations/acceptance",Map.of("token",link,"acknowledgedSharedVisibility",true)).statusCode()).isEqualTo(400);
    }
    @Test void revokedUndeliveredInviteCannotSendAndExpiredContactsAreCleared()throws Exception {
        var a=new Browser("owner",true);String w=create(a,"HOUSEHOLD"),id=invite(a,w,"recipient@example.invalid");
        assertThat(a.write("DELETE","/workspaces/"+w+"/invitations/"+id,null,null,"\"1\"").statusCode()).isEqualTo(204);
        var lease=jobs.claim("INVITATION_MAIL").orElseThrow();mail.handle(lease.payloadReference(),lease);jobs.complete(lease);assertThat(SENT).isEmpty();
        jdbc.update("update invitations set expires_at=now()-interval '31 days' where id=?",UUID.fromString(id));mail.cleanup();assertThat(jdbc.queryForObject("select email_cipher is null from invitations where id=?",Boolean.class,UUID.fromString(id))).isTrue();
    }
    @Test void householdLimitAppliesToCreationAndAcceptance()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);for(int i=0;i<3;i++)create(b,"HOUSEHOLD");String w=create(a,"HOUSEHOLD");invite(a,w,b.email);
        assertThat(b.post("/workspaces",Map.of("kind","HOUSEHOLD","name","Fourth","timezone","Asia/Kolkata")).statusCode()).isEqualTo(409);
        assertThat(b.post("/invitations/acceptance",Map.of("token",token(b.email),"acknowledgedSharedVisibility",true)).statusCode()).isEqualTo(409);
        assertThat(b.get("/workspaces/"+w).statusCode()).isEqualTo(404);
    }
    @Test void pendingInvitesReservePlacesAndRacingLastPlaceIsBounded()throws Exception {
        var a=new Browser("owner",true);String w=create(a,"HOUSEHOLD");for(int i=0;i<8;i++)invite(a,w,"r"+i+"@example.invalid");
        try(var pool=Executors.newFixedThreadPool(2)){
            var first=pool.submit(()->a.post("/workspaces/"+w+"/invitations",Map.of("email","last1@example.invalid")).statusCode());
            var second=pool.submit(()->a.post("/workspaces/"+w+"/invitations",Map.of("email","last2@example.invalid")).statusCode());
            assertThat(List.of(first.get(),second.get())).containsExactlyInAnyOrder(201,409);
        }
        assertThat(jdbc.queryForObject("select count(*) from invitations where workspace_id=? and state='PENDING'",Integer.class,UUID.fromString(w))).isEqualTo(9);
    }
    @Test void concurrentPrivateCreationCannotDuplicateArea()throws Exception {
        var a=new Browser("owner",true);var body=Map.of("kind","PERSONAL","name","Private","timezone","Asia/Kolkata");
        assertThat(a.get("/auth/csrf").statusCode()).isEqualTo(200); // Establish CSRF before racing domain writes.
        try(var pool=Executors.newFixedThreadPool(2)){var first=pool.submit(()->a.post("/workspaces",body).statusCode());var second=pool.submit(()->a.post("/workspaces",body).statusCode());assertThat(List.of(first.get(),second.get())).containsExactlyInAnyOrder(201,409);}
    }
    @Test void ownershipTransferIsRecentVersionedAtomicAndRevokesOwnerPowers()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);String w=create(a,"HOUSEHOLD");join(a,w,b);String path="/workspaces/"+w+"/ownership-transfer";var body=Map.of("newOwnerUserId",b.actor);
        assertThat(a.write("POST",path,body,UUID.randomUUID().toString(),etag(a,w)).statusCode()).isEqualTo(403);a.recent();
        assertThat(a.write("POST",path,body,UUID.randomUUID().toString(),"\"999\"").statusCode()).isEqualTo(412);
        assertThat(a.write("POST",path,Map.of("newOwnerUserId",UUID.randomUUID()),UUID.randomUUID().toString(),etag(a,w)).statusCode()).isEqualTo(400);
        String key=UUID.randomUUID().toString(),version=etag(a,w);var result=a.write("POST",path,body,key,version);assertThat(result.statusCode()).withFailMessage(result.body()).isEqualTo(200);
        assertThat(node(result).get("role").asText()).isEqualTo("MEMBER");assertThat(node(b.get("/workspaces/"+w)).get("role").asText()).isEqualTo("OWNER");
        assertThat(a.write("POST",path,body,key,version).statusCode()).isEqualTo(403);
        assertThat(a.get("/workspaces/"+w+"/invitations").statusCode()).isEqualTo(403);
        assertThat(jdbc.queryForObject("select count(*) from memberships where workspace_id=? and role='OWNER' and status='ACTIVE'",Integer.class,UUID.fromString(w))).isEqualTo(1);
        assertThatThrownBy(()->jdbc.update("update memberships set role='MEMBER' where workspace_id=? and user_id=?",UUID.fromString(w),b.actor)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void dependentsRequireSameHouseholdAdultAndPreserveArchivedIdentity()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);String w=create(a,"HOUSEHOLD"),foreign=create(b,"HOUSEHOLD");join(a,w,b);
        var adults=node(a.get("/workspaces/"+w+"/members")).get("adults");String responsible=adults.get(0).get("participantId").asText();String other=node(b.get("/workspaces/"+foreign+"/members")).get("adults").get(0).get("participantId").asText();String path="/workspaces/"+w+"/dependents";
        assertThat(a.post(path,Map.of("alias","Child alias","responsibleAdultParticipantId",other)).statusCode()).isEqualTo(400);
        assertThat(b.post(path,Map.of("alias","Child alias","responsibleAdultParticipantId",responsible)).statusCode()).isEqualTo(403);
        var created=a.post(path,Map.of("alias","Child alias","responsibleAdultParticipantId",responsible));assertThat(created.statusCode()).isEqualTo(201);String id=node(created).get("id").asText();
        assertThat(a.write("PATCH",path+"/"+id,Map.of("alias","Updated alias"),null,"\"1\"").statusCode()).isEqualTo(200);
        assertThat(a.write("DELETE",path+"/"+id,null,null,"\"1\"").statusCode()).isEqualTo(412);
        assertThat(a.write("DELETE",path+"/"+id,null,null,"\"2\"").statusCode()).isEqualTo(204);
        assertThat(node(a.get("/workspaces/"+w+"/members")).get("dependents").size()).isZero();assertThat(jdbc.queryForObject("select active from participants where id=?",Boolean.class,UUID.fromString(id))).isFalse();
    }
    @Test void dependentLimitIsSerializedAndForeignIdentifiersAreMasked()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("other",true);String w=create(a,"HOUSEHOLD"),foreign=create(b,"HOUSEHOLD");String adult=node(a.get("/workspaces/"+w+"/members")).get("adults").get(0).get("participantId").asText();
        String path="/workspaces/"+w+"/dependents";for(int i=0;i<9;i++)assertThat(a.post(path,Map.of("alias","Alias "+i,"responsibleAdultParticipantId",adult)).statusCode()).isEqualTo(201);
        try(var pool=Executors.newFixedThreadPool(2)){var first=pool.submit(()->a.post(path,Map.of("alias","Last A","responsibleAdultParticipantId",adult)).statusCode());var second=pool.submit(()->a.post(path,Map.of("alias","Last B","responsibleAdultParticipantId",adult)).statusCode());assertThat(List.of(first.get(),second.get())).containsExactlyInAnyOrder(201,409);}
        String id=node(a.get("/workspaces/"+w+"/members")).get("dependents").get(0).get("id").asText();
        assertThat(b.write("DELETE","/workspaces/"+foreign+"/dependents/"+id,null,null,"\"1\"").statusCode()).isEqualTo(404);
    }
    @Test void invitationPaginationIsActorAndWorkspaceBound()throws Exception {
        var a=new Browser("owner",true);String one=create(a,"HOUSEHOLD"),two=create(a,"HOUSEHOLD");invite(a,one,"one@example.invalid");invite(a,one,"two@example.invalid");
        var first=node(a.get("/workspaces/"+one+"/invitations?limit=1"));String cursor=first.get("nextCursor").asText();assertThat(first.get("items").size()).isEqualTo(1);
        assertThat(a.get("/workspaces/"+one+"/invitations?limit=1&cursor="+cursor).statusCode()).isEqualTo(200);
        assertThat(a.get("/workspaces/"+two+"/invitations?cursor="+cursor).statusCode()).isEqualTo(400);
        assertThat(a.get("/workspaces/"+one+"/invitations?limit=101").statusCode()).isEqualTo(400);
    }
    @Test void simultaneousAcceptanceCannotExceedHouseholdCap()throws Exception {
        var owner=new Browser("owner",true);var member=new Browser("member",true);create(member,"HOUSEHOLD");create(member,"HOUSEHOLD");
        String a=create(owner,"HOUSEHOLD"),b=create(owner,"HOUSEHOLD");invite(owner,a,member.email);String ta=token(member.email);
        jdbc.execute("truncate rate_limit_windows");invite(owner,b,member.email);String tb=token(member.email);assertThat(member.get("/auth/csrf").statusCode()).isEqualTo(200);
        try(var pool=Executors.newFixedThreadPool(2)){var first=pool.submit(()->member.post("/invitations/acceptance",Map.of("token",ta,"acknowledgedSharedVisibility",true)).statusCode());var second=pool.submit(()->member.post("/invitations/acceptance",Map.of("token",tb,"acknowledgedSharedVisibility",true)).statusCode());assertThat(List.of(first.get(),second.get())).containsExactlyInAnyOrder(200,409);}
        assertThat(node(member.get("/workspaces")).get("items").size()).isEqualTo(3);
    }
    @Test void participantPortRejectsForeignArchivedAndReadOnlyWrites()throws Exception {
        var owner=new Browser("owner",true);String w=create(owner,"HOUSEHOLD"),other=create(owner,"HOUSEHOLD");String adult=node(owner.get("/workspaces/"+w+"/members")).get("adults").get(0).get("participantId").asText();
        assertThat(owner.get("/workspace-probe/"+w+"/"+adult).statusCode()).isEqualTo(200);assertThat(owner.get("/workspace-probe/"+other+"/"+adult).statusCode()).isEqualTo(404);
        var created=owner.post("/workspaces/"+w+"/dependents",Map.of("alias","Child","responsibleAdultParticipantId",adult));String id=node(created).get("id").asText();
        owner.write("DELETE","/workspaces/"+w+"/dependents/"+id,null,null,"\"1\"");assertThat(owner.get("/workspace-probe/"+w+"/"+id).statusCode()).isEqualTo(409);
        assertThat(owner.write("PATCH","/workspaces/"+w+"/dependents/"+id,Map.of("alias","After archive"),null,"\"2\"").statusCode()).isEqualTo(409);
        jdbc.update("update workspaces set status='CLOSING' where id=?",UUID.fromString(w));assertThat(owner.get("/workspaces/"+w).statusCode()).isEqualTo(200);assertThat(owner.get("/workspace-probe/"+w+"/"+adult).statusCode()).isEqualTo(409);
        jdbc.update("update workspaces set status='CLOSED' where id=?",UUID.fromString(w));assertThat(owner.get("/workspaces/"+w).statusCode()).isEqualTo(404);
    }
    @Test void dependentResponsibilityCanChangeButEmptyAndAdultEditsAreRejected()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);String w=create(a,"HOUSEHOLD");join(a,w,b);
        var adults=node(a.get("/workspaces/"+w+"/members")).get("adults");String first=adults.get(0).get("participantId").asText(),second=adults.get(1).get("participantId").asText();String path="/workspaces/"+w+"/dependents";
        var created=a.post(path,Map.of("alias","Alias","responsibleAdultParticipantId",first));String id=node(created).get("id").asText();
        assertThat(a.write("PATCH",path+"/"+id,Map.of(),null,"\"1\"").statusCode()).isEqualTo(400);
        var changed=a.write("PATCH",path+"/"+id,Map.of("responsibleAdultParticipantId",second),null,"\"1\"");assertThat(changed.statusCode()).isEqualTo(200);assertThat(node(changed).get("responsibleAdultParticipantId").asText()).isEqualTo(second);
        assertThat(a.write("PATCH",path+"/"+first,Map.of("alias","Wrong kind"),null,"\"1\"").statusCode()).isEqualTo(404);
        assertThat(a.write("PATCH","/workspaces/"+w,Map.of("name","Bad\u0000name"),null,etag(a,w)).statusCode()).isEqualTo(400);
        a.recent();assertThat(a.write("POST","/workspaces/"+w+"/ownership-transfer",Map.of("newOwnerUserId",a.actor),UUID.randomUUID().toString(),etag(a,w)).statusCode()).isEqualTo(400);
    }
    @Test void invitationDuplicatesUnknownTokensAndRetentionHaveSafeResults()throws Exception {
        var a=new Browser("owner",true);var b=new Browser("member",true);String w=create(a,"HOUSEHOLD"),id=invite(a,w,b.email);
        assertThat(a.post("/workspaces/"+w+"/invitations",Map.of("email",b.email)).statusCode()).isEqualTo(409);
        assertThat(a.post("/workspaces/"+w+"/invitations",Map.of("email",a.email)).statusCode()).isEqualTo(409);
        assertThat(b.post("/invitations/resolve",Map.of("token","z".repeat(43))).statusCode()).isEqualTo(400);
        jdbc.update("update invitations set expires_at=now()-interval '31 days' where id=?",UUID.fromString(id));
        mail.cleanup();var list=node(a.get("/workspaces/"+w+"/invitations")).get("items").get(0);assertThat(list.get("status").asText()).isEqualTo("EXPIRED");assertThat(list.get("email").isNull()).isTrue();
        assertThat(a.get("/workspaces/"+UUID.randomUUID()).statusCode()).isEqualTo(404);
    }
    @Test void deliverySuppressesExpiredInvitationsAndAddressQuotaCannotBeBypassedAcrossAreas()throws Exception {
        var a=new Browser("owner",true);String first=create(a,"HOUSEHOLD"),second=create(a,"HOUSEHOLD"),id=invite(a,first,"invited@example.invalid");
        assertThat(a.post("/workspaces/"+second+"/invitations",Map.of("email","invited@example.invalid")).statusCode()).isEqualTo(429);
        jdbc.update("update invitations set expires_at=now()-interval '1 second' where id=?",UUID.fromString(id));
        var lease=jobs.claim("INVITATION_MAIL").orElseThrow();mail.handle(lease.payloadReference(),lease);jobs.complete(lease);assertThat(SENT).isEmpty();
        assertThat(jdbc.queryForObject("select envelope is null from invitation_mail where id=?",Boolean.class,UUID.fromString(id))).isTrue();
    }
}
