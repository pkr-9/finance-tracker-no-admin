package com.tracker.finance;

import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.modules.notification.infrastructure.NotificationRetention;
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
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={"spring.config.location=classpath:application-test.yml", "spring.flyway.enabled=true"})
@Testcontainers @Import(NotificationPreferencesIT.Providers.class)
class NotificationPreferencesIT {
    static final String PASSWORD = "Synthetic preference phrase 41!", ORIGIN = "http://localhost:4173";
    @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b")
            .withDatabaseName("notification_tests").withUsername("synthetic").withPassword("synthetic");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", DATABASE::getJdbcUrl);
        p.add("spring.datasource.username", DATABASE::getUsername);
        p.add("spring.datasource.password", DATABASE::getPassword);
        p.add("app.hmac-key-file", () -> {
            try {
                Path path = Path.of("target/notification-test-hmac.key");
                Files.createDirectories(path.getParent());
                Files.writeString(path, Base64.getEncoder().encodeToString(new byte[32]));
                return path.toAbsolutePath().toString();
            } catch (Exception ex) { throw new IllegalStateException(ex); }
        });
    }
    @TestConfiguration(proxyBeanMethods=false) static class Providers {
        @Bean RateLimiter rates(JdbcTemplate db, Clock clock) { return new JdbcRateLimiter(db, clock, new byte[32]); }
        @Bean ObjectCipher cipher() { return new ObjectCipher("test", Map.of("test", new byte[32])); }
        @Bean CursorCodec cursors(Clock clock) { return new CursorCodec(new byte[32], clock); }
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper json;
    @Autowired IdentityPasswords passwords;
    @Autowired NotificationRetention retention;
    @MockitoSpyBean AuditWriter audit;
    String hash;

    @BeforeEach void reset() {
        db.execute("truncate identity_users,spring_session,command_receipts,jobs,outbox_events,rate_limit_windows,platform_audit,private_objects cascade");
        if (hash == null) hash = passwords.encode(PASSWORD);
    }
    class Browser {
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
            if (etag != null) builder.header("If-Match", etag);
            if (csrf != null) builder.header("X-CSRF-TOKEN", csrf);
            if (body != null) builder.header("Content-Type", "application/json");
            return client.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
        }
        HttpResponse<String> get(String path) throws Exception { return request("GET", path, null, null, null, ORIGIN); }
        String csrf() throws Exception { return node(get("/auth/csrf")).get("token").asText(); }
        HttpResponse<String> write(String method, String path, Object body, String etag) throws Exception { return request(method, path, body, etag, csrf(), ORIGIN); }
        HttpResponse<String> patch(Object body, String etag) throws Exception { return write("PATCH", "/notification-preferences", body, etag); }
    }
    JsonNode node(HttpResponse<String> response) { return json.readTree(response.body()); }
    void code(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(status);
        assertThat(node(response).get("code").asText()).isEqualTo(code);
    }

    @Test void defaultsAreStablePrivateAndDoNotOptIntoEmail() throws Exception {
        var first = new Browser("first", true);
        db.update("update identity_users set preferred_timezone='America/New_York' where id=?", first.user);
        var initial = first.get("/notification-preferences");
        assertThat(initial.statusCode()).isEqualTo(200);
        assertThat(initial.headers().firstValue("ETag")).contains("\"1\"");
        assertThat(initial.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
        assertThat(node(initial).get("emailDigest").asBoolean()).isFalse();
        assertThat(node(initial).get("inAppOptional").asBoolean()).isTrue();
        assertThat(node(initial).get("essentialSecurityMessages").asBoolean()).isTrue();
        assertThat(node(initial).get("digestLocalTime").asText()).isEqualTo("09:00");
        assertThat(node(initial).get("timezone").asText()).isEqualTo("America/New_York");
        db.update("update identity_users set preferred_timezone='Europe/London' where id=?", first.user);
        assertThat(node(first.get("/notification-preferences"))).isEqualTo(node(initial));
        var changed = first.patch(Map.of("emailDigest", true, "inAppOptional", false, "digestLocalTime", "20:15"), "\"1\"");
        assertThat(changed.statusCode()).isEqualTo(200);
        assertThat(changed.headers().firstValue("ETag")).contains("\"2\"");
        assertThat(node(changed).get("emailDigest").asBoolean()).isTrue();
        assertThat(node(changed).get("inAppOptional").asBoolean()).isFalse();
        assertThat(node(changed).get("timezone").asText()).isEqualTo("America/New_York");
        var second = new Browser("second", true);
        var other = node(second.get("/notification-preferences"));
        assertThat(other.get("emailDigest").asBoolean()).isFalse();
        assertThat(other.get("timezone").asText()).isEqualTo("Asia/Kolkata");
        assertThat(db.queryForObject("select count(*) from notification_preferences", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from jobs where type like '%DIGEST%'", Integer.class)).isZero();
        assertThat(node(first.patch(Map.of("emailDigest", false, "timezone", "Europe/London"), "\"2\"")).get("essentialSecurityMessages").asBoolean()).isTrue();
    }

    @Test void requiresFreshEtagAndRejectsInvalidOrSpoofedFields() throws Exception {
        var b = new Browser("validation", true);
        b.get("/notification-preferences");
        code(b.patch(Map.of("emailDigest", true), null), 428, "PRECONDITION_REQUIRED");
        code(b.patch(Map.of("emailDigest", true), "W/\"1\""), 400, "INVALID_ETAG");
        code(b.patch(Map.of("emailDigest", true), "\"2\""), 412, "STALE_VERSION");
        code(b.patch(Map.of(), "\"1\""), 400, "INVALID_REQUEST");
        code(b.patch(Map.of("timezone", "+05:30"), "\"1\""), 400, "INVALID_TIMEZONE");
        code(b.patch(Map.of("digestLocalTime", "24:00"), "\"1\""), 400, "INVALID_DIGEST_TIME");
        for (var body : List.of(Map.of("userId", UUID.randomUUID()), Map.of("essentialSecurityMessages", false), Map.of("digestLocalTime", "09:00:00"))) {
            assertThat(b.patch(body, "\"1\"").statusCode()).isEqualTo(400);
        }
        assertThat(node(b.get("/notification-preferences")).get("version").asLong()).isEqualTo(1);
        assertThat(db.queryForObject("select count(*) from platform_audit where action='NOTIFICATION_PREFERENCES_UPDATED'", Integer.class)).isZero();
    }

    @Test void verifiedSessionCsrfAndOriginAreRequired() throws Exception {
        var anonymous = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/notification-preferences")).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(anonymous.statusCode()).isEqualTo(401);
        var unverified = new Browser("unverified", false);
        assertThat(unverified.get("/notification-preferences").statusCode()).isEqualTo(403);
        assertThat(unverified.patch(Map.of("emailDigest", true), "\"1\"").statusCode()).isEqualTo(403);
        var verified = new Browser("verified", true);
        assertThat(verified.request("PATCH", "/notification-preferences", Map.of("emailDigest", true), "\"1\"", null, ORIGIN).statusCode()).isEqualTo(403);
        assertThat(verified.request("PATCH", "/notification-preferences", Map.of("emailDigest", true), "\"1\"", verified.csrf(), "https://untrusted.invalid").statusCode()).isEqualTo(403);
        assertThat(db.queryForObject("select count(*) from notification_preferences", Integer.class)).isZero();
    }

    @Test void concurrentEditsHaveExactlyOneWinner() throws Exception {
        var b = new Browser("concurrent", true);
        b.get("/notification-preferences");
        String csrf = b.csrf();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return b.request("PATCH", "/notification-preferences", Map.of("timezone", "Europe/London"), "\"1\"", csrf, ORIGIN).statusCode(); });
            var two = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return b.request("PATCH", "/notification-preferences", Map.of("timezone", "America/New_York"), "\"1\"", csrf, ORIGIN).statusCode(); });
            assertThat(List.of(one.get(25, TimeUnit.SECONDS), two.get(25, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 412);
        }
        assertThat(node(b.get("/notification-preferences")).get("version").asLong()).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from platform_audit where action='NOTIFICATION_PREFERENCES_UPDATED'", Integer.class)).isEqualTo(1);
    }

    @Test void auditFailureRollsBackPreferenceChange() throws Exception {
        var b = new Browser("rollback", true);
        var before = node(b.get("/notification-preferences"));
        doThrow(new IllegalStateException("synthetic audit failure")).when(audit).append(eq(b.user), eq("NOTIFICATION_PREFERENCES_UPDATED"), any(), any());
        assertThat(b.patch(Map.of("emailDigest", true), "\"1\"").statusCode()).isEqualTo(500);
        assertThat(node(b.get("/notification-preferences"))).isEqualTo(before);
    }

    @Test void deletionPurgeIsGuardedRepeatableAndDoesNotChangeOtherUsers() throws Exception {
        var b = new Browser("deleting", true);
        var other = new Browser("retained", true);
        b.get("/notification-preferences");
        other.get("/notification-preferences");
        assertThat(retention.module()).isEqualTo("NOTIFICATIONS");
        assertThat(retention.expireBefore(Instant.now().plus(Duration.ofDays(365)), 1)).isZero();
        assertThatThrownBy(() -> retention.purgePrivateData(b.user, 1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> retention.purgePrivateData(b.user, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> retention.expireBefore(Instant.now(), 101)).isInstanceOf(IllegalArgumentException.class);
        db.update("update identity_users set status='DELETING',security_version=security_version+1 where id=?", b.user);
        // The shared verified-route guard denies a revoked session before the preference service runs.
        code(b.get("/notification-preferences"), 403, "ACTION_FORBIDDEN");
        assertThat(b.get("/auth/session").statusCode()).isEqualTo(401);
        assertThat(retention.purgePrivateData(b.user, 1)).isTrue();
        assertThat(retention.purgePrivateData(b.user, 1)).isTrue();
        assertThat(retention.purgePrivateData(UUID.randomUUID(), 1)).isTrue();
        assertThat(db.queryForList("select user_id from notification_preferences", UUID.class)).containsExactly(other.user);
    }
}
