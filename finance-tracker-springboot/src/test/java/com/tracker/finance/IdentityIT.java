package com.tracker.finance;

import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.identity.infrastructure.*;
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
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.*;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true","app.registration-open=true"})
@Testcontainers @Import({IdentityIT.Providers.class,IdentityIT.VerifiedProbe.class})
class IdentityIT {
    static final String PASSWORD="Synthetic private phrase 39!";
    static final String ORIGIN="http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b").withDatabaseName("identity_tests").withUsername("synthetic").withPassword("synthetic");
    @Container static final GenericContainer<?> MAIL=new GenericContainer<>("axllent/mailpit@sha256:030f06031ce5c60913ac9363da1ab0d4be6fd2a78147dd0e1ca0fcac665d6b34").withExposedPorts(1025,8025);
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url",DATABASE::getJdbcUrl);properties.add("spring.datasource.username",DATABASE::getUsername);properties.add("spring.datasource.password",DATABASE::getPassword);
        properties.add("app.hmac-key-file",()->{
            try {Path path=Path.of("target/identity-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}
            catch(java.io.IOException ex){throw new IllegalStateException(ex);}
        });
    }
    static final class TestClock extends Clock {
        volatile Instant instant=Instant.now(); public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return instant;}
        void advance(Duration duration){instant=instant.plus(duration);}
    }
    static final List<EmailSender.Message> SENT=new CopyOnWriteArrayList<>();
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean @Primary TestClock testClock(){return new TestClock();}
        @Bean RateLimiter limiter(JdbcTemplate jdbc,TestClock clock){return new JdbcRateLimiter(jdbc,clock,new byte[32]);}
        @Bean ObjectCipher cipher(){return new ObjectCipher("test",Map.of("test",new byte[32]));}
        @Bean CursorCodec cursors(TestClock clock){return new CursorCodec(new byte[32],clock);}
        @Bean EmailSender sender(){
            var client=new JavaMailSenderImpl();client.setHost(MAIL.getHost());client.setPort(MAIL.getMappedPort(1025));
            var smtp=new SmtpEmailSender(client,"synthetic@example.invalid");
            return message->{SENT.add(message);return smtp.send(message);};
        }
    }
    @RestController @io.swagger.v3.oas.annotations.Hidden static class VerifiedProbe {
        private final ActorContext actors; VerifiedProbe(ActorContext actors){this.actors=actors;}
        @GetMapping("/api/v1/identity-test-probe") String get(){return actors.requireVerified().toString();}
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired IdentityPasswords passwords;
    @Autowired JsonMapper json;
    @Autowired TestClock clock;
    @Autowired JobStore jobs;
    @Autowired IdentityMail mail;
    @Autowired com.tracker.finance.modules.privacy.application.PrivacyStore privacy;
    @BeforeEach void reset(){
        jdbc.execute("truncate identity_users,policy_acceptances,session_metadata,identity_tokens,identity_mail,identity_login_attempts,spring_session,spring_session_attributes,command_receipts,platform_audit,private_objects,jobs,outbox_events,rate_limit_windows cascade");
        SENT.clear();clock.instant=Instant.now();
    }
    class Browser {
        final CookieManager cookies=new CookieManager(null,CookiePolicy.ACCEPT_ALL);
        final HttpClient client=HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(5)).build();
        HttpResponse<String> call(String method,String path,Object body,String csrf,String origin) throws Exception {
            var builder=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).timeout(Duration.ofSeconds(15)).header("Accept","application/json");
            if(origin!=null)builder.header("Origin",origin);if(csrf!=null)builder.header("X-CSRF-TOKEN",csrf);
            if(body!=null)builder.header("Content-Type","application/json");
            return client.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
        }
        HttpResponse<String> get(String path)throws Exception{return call("GET",path,null,null,ORIGIN);}
        String csrf()throws Exception {var response=get("/api/v1/auth/csrf");assertThat(response.statusCode()).isEqualTo(200);return json.readTree(response.body()).get("token").asText();}
        HttpResponse<String> write(String method,String path,Object body)throws Exception{return call(method,path,body,csrf(),ORIGIN);}
        HttpResponse<String> login(String identifier)throws Exception{return write("POST","/api/v1/auth/login",Map.of("identifier",identifier,"password",PASSWORD));}
        String cookie(){return cookies.getCookieStore().getCookies().stream().filter(c->c.getName().equals("PFT_LOCAL_SESSION")).findFirst().orElseThrow().getValue();}
    }
    UUID fixture(String email,boolean verified){
        UUID id=UUID.randomUUID();jdbc.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,email_verified_at,status) values (?,?,?,?,?,?,?,?)",id,email,email.split("@")[0],"Synthetic Adult",passwords.encode(PASSWORD),java.sql.Timestamp.from(clock.instant()),verified?java.sql.Timestamp.from(clock.instant()):null,verified?"ACTIVE":"PENDING_VERIFICATION");return id;
    }
    Map<String,Object> registration(String email,String username){return Map.of("email",email,"username",username,"displayName","Synthetic Adult","password",PASSWORD,"adultAttested",true,"acceptedTermsVersion","2026-12-15.1","acceptedPrivacyVersion","2026-12-15.1");}
    String deliveredToken()throws Exception{
        Optional<JobStore.Lease> lease;
        while((lease=jobs.claim("IDENTITY_MAIL")).isPresent()){mail.handle(lease.get().payloadReference(),lease.get());jobs.complete(lease.get());}
        var match=java.util.regex.Pattern.compile("#token=([A-Za-z0-9_-]{43})").matcher(SENT.getLast().text());assertThat(match.find()).isTrue();return match.group(1);
    }
    @Test void closedRegistrationRejectsNewUsersButAllowsSignIn(
            @Autowired org.springframework.core.env.ConfigurableEnvironment env) throws Exception {
        fixture("existing@example.invalid",true);
        Browser browser=new Browser();
        String info="/api/v1/service-info";
        assertThat(json.readTree(browser.get(info).body()).get("registrationOpen").asBoolean()).isTrue();
        var sources=env.getPropertySources();
        sources.addFirst(new org.springframework.core.env.MapPropertySource("closedRegistration",
                Map.of("app.registration-open","false")));
        try {
            assertThat(json.readTree(browser.get(info).body()).get("registrationOpen").asBoolean()).isFalse();
            var response=browser.write("POST","/api/v1/auth/register",registration("new@example.invalid","new-user"));
            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(response.body()).contains("REGISTRATION_CLOSED");
            assertThat(jdbc.queryForObject("select count(*) from identity_users",Integer.class)).isEqualTo(1);
            assertThat(browser.login("existing").statusCode()).isEqualTo(200);
        } finally {
            sources.remove("closedRegistration");
        }
    }
    @Test void registrationVerificationAndLocalMailUseOneTimeHashedSecrets()throws Exception{
        Browser browser=new Browser();var registered=browser.write("POST","/api/v1/auth/register",registration("adult@example.invalid","adult"));
        assertThat(registered.statusCode()).isEqualTo(202);
        assertThat(jdbc.queryForObject("select password_hash from identity_users",String.class)).startsWith("{argon2}$argon2id$v=19$m=19456,t=2,p=1$");
        assertThat(jdbc.queryForObject("select count(*) from policy_acceptances",Integer.class)).isEqualTo(1);
        assertThat(browser.login("adult").statusCode()).isEqualTo(200);
        assertThat(browser.get("/api/v1/identity-test-probe").statusCode()).isEqualTo(403);
        String token=deliveredToken();
        assertThat(jdbc.queryForObject("select digest from identity_tokens",String.class)).hasSize(64).doesNotContain(token);
        assertThat(jdbc.queryForObject("select envelope from identity_mail",byte[].class)).isNull();
        assertThat(browser.get("/api/v1/auth/email-verification?token="+token).statusCode()).isNotEqualTo(204);
        assertThat(browser.write("POST","/api/v1/auth/email-verification",Map.of("token",token)).statusCode()).isEqualTo(204);
        assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
        assertThat(browser.write("POST","/api/v1/auth/email-verification",Map.of("token",token)).statusCode()).isEqualTo(400);
        assertThat(browser.login("adult").statusCode()).isEqualTo(200);
        assertThat(browser.get("/api/v1/identity-test-probe").statusCode()).isEqualTo(200);
        var messages=HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://"+MAIL.getHost()+":"+MAIL.getMappedPort(8025)+"/api/v1/messages")).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(messages.body()).contains("verify your email");
    }
    @Test void csrfOriginCookieRotationCorsAndLegacyRoutesFailClosed()throws Exception{
        fixture("adult@example.invalid",true);Browser browser=new Browser();String csrf=browser.csrf(), pre=browser.cookie();
        var credentials=Map.of("identifier","adult","password",PASSWORD);
        assertThat(browser.call("POST","/api/v1/auth/login",credentials,null,ORIGIN).statusCode()).isEqualTo(403);
        assertThat(browser.call("POST","/api/v1/auth/login",credentials,csrf,null).statusCode()).isEqualTo(403);
        assertThat(browser.call("POST","/api/v1/auth/login",credentials,csrf,"https://evil.example").statusCode()).isEqualTo(403);
        var login=browser.call("POST","/api/v1/auth/login",credentials,csrf,ORIGIN);assertThat(login.statusCode()).isEqualTo(200);assertThat(browser.cookie()).isNotEqualTo(pre);
        assertThat(login.headers().firstValue("Set-Cookie").orElseThrow()).contains("HttpOnly","SameSite=Lax","Path=/").doesNotContain("Domain=");
        assertThat(browser.call("POST","/api/v1/auth/logout",null,csrf,ORIGIN).body()).contains("CSRF_INVALID");
        var preflight=browser.client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/profile")).header("Origin",ORIGIN).header("Access-Control-Request-Method","PATCH").header("Access-Control-Request-Headers","X-CSRF-TOKEN,If-Match,X-User-Activity").method("OPTIONS",HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());
        assertThat(preflight.statusCode()).isEqualTo(200);assertThat(preflight.headers().firstValue("Access-Control-Allow-Origin")).contains(ORIGIN);
        assertThat(browser.get("/api/profile/me").statusCode()).isEqualTo(403);
        assertThat(browser.write("DELETE","/api/profile/delete",null).statusCode()).isEqualTo(403);
        assertThat(browser.get("/api/transactions").statusCode()).isEqualTo(403);
        var bearer=browser.client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/auth/session")).header("Authorization","Bearer legacy.fixture.token").GET().build(),HttpResponse.BodyHandlers.ofString());assertThat(bearer.statusCode()).isEqualTo(401);
        assertThat(browser.write("POST","/api/v1/auth/logout",null).statusCode()).isEqualTo(204);assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
    }
    @Test void recoveryResendAndRegistrationDoNotDiscloseWhetherAnAddressExists()throws Exception{
        fixture("adult@example.invalid",true);Browser browser=new Browser();
        var known=browser.write("POST","/api/v1/auth/password-recovery",Map.of("email","adult@example.invalid"));
        var unknown=browser.write("POST","/api/v1/auth/password-recovery",Map.of("email","absent@example.invalid"));
        assertThat(known.statusCode()).isEqualTo(202);assertThat(unknown.body()).isEqualTo(known.body());
        assertThat(jdbc.queryForObject("select count(*) from jobs",Integer.class)).isEqualTo(1);
        var existing=browser.write("POST","/api/v1/auth/register",registration("adult@example.invalid","adult"));
        var fresh=browser.write("POST","/api/v1/auth/register",registration("new@example.invalid","new-adult"));
        assertThat(existing.body()).isEqualTo(fresh.body());
        var resend=browser.write("POST","/api/v1/auth/email-verification/resend",Map.of("email","absent@example.invalid"));assertThat(resend.statusCode()).isEqualTo(202);
    }
    @Test void resetRevokesAllCookiesAndDoesNotVerifyAnUnverifiedAddress()throws Exception{
        UUID id=fixture("adult@example.invalid",false);Browser first=new Browser(),second=new Browser();assertThat(first.login("adult").statusCode()).isEqualTo(200);assertThat(second.login("adult").statusCode()).isEqualTo(200);
        assertThat(first.write("POST","/api/v1/auth/password-recovery",Map.of("email","adult@example.invalid")).statusCode()).isEqualTo(202);
        String token=deliveredToken();assertThat(first.write("POST","/api/v1/auth/password-reset",Map.of("token",token,"newPassword","Another synthetic phrase 48!")).statusCode()).isEqualTo(204);
        assertThat(first.get("/api/v1/auth/session").statusCode()).isEqualTo(401);assertThat(second.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select email_verified_at from identity_users where id=?",Object.class,id)).isNull();
        assertThat(first.write("POST","/api/v1/auth/password-reset",Map.of("token",token,"newPassword",PASSWORD)).statusCode()).isEqualTo(400);
    }
    @Test void profileEtagPreferencesAndUnknownFieldsAreEnforced()throws Exception{
        fixture("adult@example.invalid",true);Browser browser=new Browser();browser.login("adult");var profile=browser.get("/api/v1/profile");
        assertThat(profile.statusCode()).isEqualTo(200);assertThat(profile.body()).doesNotContain("password","securityVersion");
        var body=Map.of("displayName","A new name","timezone","Europe/London");
        assertThat(browser.write("PATCH","/api/v1/profile",body).statusCode()).isEqualTo(428);
        String csrf=browser.csrf();String etag=profile.headers().firstValue("ETag").orElseThrow();
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/profile")).header("Origin",ORIGIN).header("X-CSRF-TOKEN",csrf).header("If-Match",etag).header("Content-Type","application/json").method("PATCH",HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        assertThat(browser.client.send(request,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        assertThat(browser.client.send(request,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(412);
        assertThat(browser.write("PATCH","/api/v1/profile",Map.of("username","other")).statusCode()).isEqualTo(400);
    }
    @Test void sessionIdsArePublicAliasesAndOtherUsersCannotRevokeThem()throws Exception{
        fixture("adult@example.invalid",true);fixture("other@example.invalid",true);Browser first=new Browser(),second=new Browser(),other=new Browser();first.login("adult");second.login("adult");other.login("other");
        var sessions=first.get("/api/v1/auth/sessions");assertThat(sessions.statusCode()).isEqualTo(200);assertThat(sessions.body()).doesNotContain(first.cookie(),second.cookie(),"session_id");
        var items=json.readTree(sessions.body()).get("items");assertThat(items.size()).isEqualTo(2);
        String target="";for(var item:items)if(!item.get("current").asBoolean())target=item.get("id").asText();
        assertThat(other.write("DELETE","/api/v1/auth/sessions/"+target,null).statusCode()).isEqualTo(204);assertThat(second.get("/api/v1/auth/session").statusCode()).isEqualTo(200);
        assertThat(first.write("DELETE","/api/v1/auth/sessions/"+target,null).statusCode()).isEqualTo(204);assertThat(second.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
        assertThat(first.get("/api/v1/auth/sessions?limit=101").statusCode()).isEqualTo(400);
    }
    @Test void reauthenticationExpiresAndCredentialChangeRevokesCurrentAndOtherSessions()throws Exception{
        fixture("adult@example.invalid",true);Browser first=new Browser(),second=new Browser();first.login("adult");second.login("adult");
        assertThat(first.write("POST","/api/v1/auth/password-change",Map.of("newPassword",PASSWORD)).body()).contains("REAUTHENTICATION_REQUIRED");
        assertThat(first.write("POST","/api/v1/auth/reauthentication",Map.of("password",PASSWORD)).statusCode()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(6));
        assertThat(first.write("POST","/api/v1/auth/sessions/revoke-others",null).statusCode()).isEqualTo(403);
        assertThat(first.write("POST","/api/v1/auth/reauthentication",Map.of("password",PASSWORD)).statusCode()).isEqualTo(200);
        assertThat(first.write("POST","/api/v1/auth/sessions/revoke-others",null).body()).contains("\"revokedCount\":1");
        assertThat(second.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
        assertThat(first.write("POST","/api/v1/auth/password-change",Map.of("newPassword","Changed synthetic phrase 90!")).statusCode()).isEqualTo(204);
        assertThat(first.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
    }
    @Test void emailConfirmationChangesAddressOnlyAfterProofAndNotifiesOldAddress()throws Exception{
        UUID id=fixture("adult@example.invalid",true);Browser browser=new Browser();browser.login("adult");browser.write("POST","/api/v1/auth/reauthentication",Map.of("password",PASSWORD));
        assertThat(browser.write("POST","/api/v1/auth/email-change",Map.of("newEmail","new@example.invalid")).statusCode()).isEqualTo(202);
        assertThat(jdbc.queryForObject("select normalized_email from identity_users where id=?",String.class,id)).isEqualTo("adult@example.invalid");
        String token=deliveredToken();assertThat(browser.write("POST","/api/v1/auth/email-change/confirm",Map.of("token",token)).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select normalized_email from identity_users where id=?",String.class,id)).isEqualTo("new@example.invalid");
        var lease=jobs.claim("IDENTITY_MAIL").orElseThrow();mail.handle(lease.payloadReference(),lease);jobs.complete(lease);
        assertThat(SENT.getLast().recipient()).isEqualTo("adult@example.invalid");assertThat(SENT.getLast().text()).doesNotContain(token,PASSWORD);
        assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
    }
    @Test void tokensExpireAndReissueInvalidatesEarlierLinks()throws Exception{
        fixture("adult@example.invalid",false);Browser browser=new Browser();browser.write("POST","/api/v1/auth/email-verification/resend",Map.of("email","adult@example.invalid"));String first=deliveredToken();
        clock.advance(Duration.ofMinutes(2));browser.write("POST","/api/v1/auth/email-verification/resend",Map.of("email","adult@example.invalid"));String second=deliveredToken();
        assertThat(first).isNotEqualTo(second);assertThat(browser.write("POST","/api/v1/auth/email-verification",Map.of("token",first)).statusCode()).isEqualTo(400);
        clock.advance(Duration.ofHours(25));assertThat(browser.write("POST","/api/v1/auth/email-verification",Map.of("token",second)).statusCode()).isEqualTo(400);
        browser.write("POST","/api/v1/auth/password-recovery",Map.of("email","adult@example.invalid"));String reset=deliveredToken();clock.advance(Duration.ofMinutes(31));
        assertThat(browser.write("POST","/api/v1/auth/password-reset",Map.of("token",reset,"newPassword",PASSWORD)).statusCode()).isEqualTo(400);
    }
    @Test void idleDeadlineDoesNotSlideWithPollingAndAbsoluteExpiryStillWins()throws Exception{
        fixture("adult@example.invalid",true);Browser browser=new Browser();browser.login("adult");clock.advance(Duration.ofMinutes(29));assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(2));assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
        browser.login("adult");jdbc.update("update session_metadata set absolute_expires_at=?",java.sql.Timestamp.from(clock.instant().minusSeconds(1)));
        assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
    }
    @Test void failedLoginLimitsPersistAndSuccessResetsIdentifierFailures()throws Exception{
        fixture("adult@example.invalid",true);Browser browser=new Browser();
        for(int i=0;i<5;i++){clock.advance(Duration.ofSeconds(32));assertThat(browser.write("POST","/api/v1/auth/login",Map.of("identifier","adult","password","wrong password phrase")).statusCode()).isEqualTo(401);}
        var limited=browser.login("adult");assertThat(limited.statusCode()).isEqualTo(429);assertThat(limited.headers().firstValue("Retry-After")).isPresent();
        assertThat(jdbc.queryForObject("select digest from identity_login_attempts",String.class)).hasSize(64).doesNotContain("adult");
        clock.advance(Duration.ofMinutes(16));assertThat(browser.login("adult").statusCode()).isEqualTo(200);assertThat(jdbc.queryForObject("select count(*) from identity_login_attempts",Integer.class)).isZero();
    }
    @Test void legacyBcryptFixtureUpgradesWithoutChangingUuid()throws Exception{
        UUID id=fixture("adult@example.invalid",true);String legacy=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(PASSWORD);jdbc.update("update identity_users set password_hash=? where id=?",legacy,id);
        Browser browser=new Browser();assertThat(browser.login("adult").body()).contains(id.toString());assertThat(jdbc.queryForObject("select password_hash from identity_users where id=?",String.class,id)).startsWith("{argon2}");
    }
    @Test void concurrentTokenConsumersCannotBothSucceed()throws Exception{
        fixture("adult@example.invalid",false);Browser browser=new Browser();browser.write("POST","/api/v1/auth/email-verification/resend",Map.of("email","adult@example.invalid"));String token=deliveredToken();
        Browser one=new Browser(),two=new Browser();String csrfOne=one.csrf(),csrfTwo=two.csrf();
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var first=pool.submit(()->one.call("POST","/api/v1/auth/email-verification",Map.of("token",token),csrfOne,ORIGIN).statusCode());
            var second=pool.submit(()->two.call("POST","/api/v1/auth/email-verification",Map.of("token",token),csrfTwo,ORIGIN).statusCode());
            assertThat(List.of(first.get(),second.get())).containsExactlyInAnyOrder(204,400);
        }
    }
    @Test void concurrentRegistrationCannotExceedLaunchCapacity()throws Exception{
        for(int i=0;i<99;i++)jdbc.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at) values (?,?,?,?,?,current_timestamp)",UUID.randomUUID(),"fixture"+i+"@example.invalid","fixture"+i,"Fixture","unusable");
        Browser first=new Browser(),second=new Browser();String one=first.csrf(),two=second.csrf();
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var a=pool.submit(()->first.call("POST","/api/v1/auth/register",registration("one@example.invalid","one"),one,ORIGIN).statusCode());
            var b=pool.submit(()->second.call("POST","/api/v1/auth/register",registration("two@example.invalid","two"),two,ORIGIN).statusCode());
            assertThat(List.of(a.get(),b.get())).containsExactlyInAnyOrder(202,503);
        }
        assertThat(jdbc.queryForObject("select count(*) from identity_users",Integer.class)).isEqualTo(100);
        assertThat(json.readTree(first.get("/api/v1/service-info").body()).get("registrationOpen").asBoolean()).isFalse();
    }
    @Test void validActivityExtendsIdleButCannotResurrectAnExpiredSession()throws Exception{
        fixture("adult@example.invalid",true);Browser browser=new Browser();assertThat(browser.login("adult").statusCode()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(29));
        var active=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/auth/session")).header("X-User-Activity","1").GET().build();
        assertThat(browser.client.send(active,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(29));assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(200);
        clock.advance(Duration.ofMinutes(2));assertThat(browser.client.send(active,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
    }
    @Test void emailUniquenessIsRecheckedAtConfirmationAndCurrentRevocationWorks()throws Exception{
        UUID id=fixture("adult@example.invalid",true);Browser browser=new Browser();browser.login("adult");browser.write("POST","/api/v1/auth/reauthentication",Map.of("password",PASSWORD));
        browser.write("POST","/api/v1/auth/email-change",Map.of("newEmail","taken@example.invalid"));String token=deliveredToken();fixture("taken@example.invalid",true);
        assertThat(browser.write("POST","/api/v1/auth/email-change/confirm",Map.of("token",token)).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select normalized_email from identity_users where id=?",String.class,id)).isEqualTo("adult@example.invalid");
        String publicId=json.readTree(browser.get("/api/v1/auth/sessions").body()).get("items").get(0).get("id").asText();
        assertThat(browser.write("DELETE","/api/v1/auth/sessions/"+publicId,null).statusCode()).isEqualTo(204);assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
    }
    @Test void resendQuotasSuppressDuplicateDeliveryAndReturnRetryAfter()throws Exception{
        fixture("adult@example.invalid",false);Browser browser=new Browser();
        for(int i=0;i<3;i++)assertThat(browser.write("POST","/api/v1/auth/email-verification/resend",Map.of("email","adult@example.invalid")).statusCode()).isEqualTo(202);
        assertThat(jdbc.queryForObject("select count(*) from jobs",Integer.class)).isEqualTo(1);
        var limited=browser.write("POST","/api/v1/auth/email-verification/resend",Map.of("email","adult@example.invalid"));assertThat(limited.statusCode()).isEqualTo(429);assertThat(limited.headers().firstValue("Retry-After")).isPresent();
    }
    @Test void staleSecurityVersionAndDeletingIdentityAreRejected()throws Exception{
        UUID id=fixture("adult@example.invalid",true);Browser browser=new Browser();browser.login("adult");jdbc.update("update identity_users set security_version=security_version+1 where id=?",id);
        assertThat(browser.get("/api/v1/auth/session").statusCode()).isEqualTo(401);
        assertThat(browser.login("adult").statusCode()).isEqualTo(200);jdbc.update("update identity_users set status='DELETING' where id=?",id);
        assertThat(browser.get("/api/v1/profile").statusCode()).isEqualTo(401);
    }
    @Test void expiredPendingMailIsNeverSentAndSensitiveEnvelopesAreRemoved()throws Exception{
        fixture("adult@example.invalid",false);Browser browser=new Browser();browser.write("POST","/api/v1/auth/password-recovery",Map.of("email","adult@example.invalid"));
        clock.advance(Duration.ofMinutes(31));var lease=jobs.claim("IDENTITY_MAIL").orElseThrow();mail.handle(lease.payloadReference(),lease);jobs.complete(lease);
        assertThat(SENT).isEmpty();assertThat(jdbc.queryForObject("select envelope from identity_mail",byte[].class)).isNull();
        clock.advance(Duration.ofDays(31));mail.cleanup();privacy.securityCleanup(100);assertThat(jdbc.queryForObject("select count(*) from identity_tokens",Integer.class)).isZero();
    }
    @Test void policyAndProfileValidationRejectUnattestedOrUnsupportedValues()throws Exception{
        Browser browser=new Browser();var input=new HashMap<>(registration("adult@example.invalid","adult"));input.put("adultAttested",false);
        assertThat(browser.write("POST","/api/v1/auth/register",input).statusCode()).isEqualTo(400);
        input.put("adultAttested",true);input.put("acceptedPrivacyVersion","stale");assertThat(browser.write("POST","/api/v1/auth/register",input).statusCode()).isEqualTo(400);
        fixture("adult@example.invalid",true);browser.login("adult");String token=browser.csrf();
        for(var body:List.of(Map.of("timezone","Not/AZone"),Map.of("displayName","   "),Map.of())) {
            var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/profile")).header("Origin",ORIGIN).header("X-CSRF-TOKEN",token).header("If-Match","\"1\"").header("Content-Type","application/json").method("PATCH",HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            assertThat(browser.client.send(request,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);
        }
        assertThat(browser.write("POST","/api/v1/auth/reauthentication",Map.of("password","incorrect synthetic phrase")).statusCode()).isEqualTo(400);
    }
}

