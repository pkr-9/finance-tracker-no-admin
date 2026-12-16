package com.tracker.finance;

import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"spring.config.location=classpath:application-test.yml","spring.flyway.enabled=true"})
@Testcontainers @Import(LedgerIT.Providers.class)
class LegacyMigrationIT {
    static final String PASSWORD="Synthetic legacy migration phrase 42!";
    static final UUID ALICE=UUID.fromString("00000000-0000-0000-0000-000000000001");
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b")
        .withDatabaseName("migration_tests").withUsername("synthetic").withPassword("synthetic");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p){
        p.add("spring.datasource.url",DATABASE::getJdbcUrl);p.add("spring.datasource.username",DATABASE::getUsername);p.add("spring.datasource.password",DATABASE::getPassword);
        p.add("app.hmac-key-file",()->{try{var path=Path.of("target/migration-test-hmac.key");Files.createDirectories(path.getParent());Files.writeString(path,Base64.getEncoder().encodeToString(new byte[32]));return path.toAbsolutePath().toString();}catch(Exception ex){throw new IllegalStateException(ex);}});
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @LocalServerPort int port;
    Connection connect(String database)throws Exception{return DriverManager.getConnection(DATABASE.getJdbcUrl().replace("/migration_tests","/"+database),DATABASE.getUsername(),DATABASE.getPassword());}
    String resource(String path)throws Exception{try(var in=getClass().getResourceAsStream(path)){return new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}}
    final HttpClient browser=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    HttpResponse<String> request(String path,Object body,String csrf)throws Exception{
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).timeout(Duration.ofSeconds(30)).header("Origin","http://localhost:4173");
        if(body==null)request.GET();else request.header("Content-Type","application/json").header("X-CSRF-TOKEN",csrf).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return browser.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test void sourceExportAtomicConversionReplayAndCurrentApiPreserveOwnershipAndExactMoney()throws Exception{
        Path root=Path.of(System.getProperty("pft.repository.root","..")).toAbsolutePath().normalize();
        Path output=Path.of("target/migration-rehearsal-"+UUID.randomUUID()).toAbsolutePath();Files.createDirectories(output);
        try(var connection=connect("migration_tests");var statement=connection.createStatement()){statement.execute("create database legacy_fixture");}
        String hash=new BCryptPasswordEncoder().encode(PASSWORD);
        String sourceJson;
        try(var source=connect("legacy_fixture");var statement=source.createStatement()){
            statement.execute(resource("/fixtures/legacy/schema.sql"));statement.execute(resource("/fixtures/legacy/seed.sql"));
            try(var update=source.prepareStatement("update users set password=?")){update.setString(1,hash);update.executeUpdate();}
            String export=Files.readString(root.resolve("scripts/migration/export.sql"));
            String query=export.substring(export.indexOf("SELECT json_build_object"),export.lastIndexOf("COMMIT;"));
            try(var rows=statement.executeQuery(query)){assertThat(rows.next()).isTrue();sourceJson=rows.getString(1);}
        }
        var source=json.readTree(sourceJson);
        Map<String,Object> proofs=new TreeMap<>(),categories=new TreeMap<>();String at="2026-12-11T00:00:00Z";
        for(var user:source.get("users"))proofs.put(user.get("id").asText(),Map.of("adultAttestedAt",at,"emailVerifiedAt",at,"policyAcceptedAt",at,"termsVersion","local-preview-2026-12-03","privacyVersion","local-preview-2026-12-03"));
        for(String table:List.of("transactions","budgets","recurring_expenses"))for(var row:source.get(table)){
            String kind=table.equals("transactions")?row.get("type").asText():"EXPENSE",name=row.get("category").asText();
            categories.put(json.writeValueAsString(List.of(row.get("user_id").asText(),kind,name)),name);
        }
        Files.writeString(output.resolve("source.json"),sourceJson);
        Files.writeString(output.resolve("decisions.json"),json.writeValueAsString(Map.of("format",1,"synthetic",true,"cutoverAt",at,"users",proofs,"categories",categories)));
        var process=new ProcessBuilder(System.getProperty("os.name").startsWith("Windows")?"python":"python3",root.resolve("scripts/legacy-migrate.py").toString(),"plan",
            "--source",output.resolve("source.json").toString(),"--decisions",output.resolve("decisions.json").toString(),"--output",output.resolve("package").toString())
            .redirectErrorStream(true).redirectOutput(output.resolve("planner.log").toFile()).start();
        assertThat(process.waitFor(30,TimeUnit.SECONDS)).isTrue();assertThat(process.exitValue()).withFailMessage(Files.readString(output.resolve("planner.log"))).isZero();
        var review=json.readTree(Files.readString(output.resolve("package/review.json")));
        assertThat(review.get("ready").asBoolean()).isTrue();
        assertThat(review.get("controls").get(ALICE.toString()).get("2024-02").get("expense").asText()).isEqualTo("123.55");
        String sql=Files.readString(output.resolve("package/load.sql"));
        try(var connection=connect("migration_tests");var statement=connection.createStatement()){
            // No approval means no writes. A late failure rolls back the whole package.
            assertThatThrownBy(()->statement.execute(sql)).isInstanceOf(SQLException.class);statement.execute("ROLLBACK");
            statement.execute("SET app.legacy_rehearsal='approved-synthetic'");
            assertThatThrownBy(()->statement.execute(sql.replace("SET CONSTRAINTS ALL IMMEDIATE;","SELECT 1/0;"))).isInstanceOf(SQLException.class);statement.execute("ROLLBACK");
            assertThat(jdbc.queryForObject("select count(*) from identity_users",Integer.class)).isZero();
            statement.execute(sql);statement.execute(sql);
            assertThatThrownBy(()->statement.execute(sql.replace("IF EXISTS(SELECT 1 FROM legacy_migration_runs", "IF false AND EXISTS(SELECT 1 FROM legacy_migration_runs"))).isInstanceOf(SQLException.class);statement.execute("ROLLBACK");
        }
        assertThat(jdbc.queryForObject("select count(*) from identity_users",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from financial_events",Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("select count(*) from legacy_migration_runs",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from recurring_rules where state='PAUSED'",Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from recurring_occurrences",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select last_spent from monthly_budgets",java.math.BigDecimal.class)).isEqualByComparingTo("123.55");
        assertThat(jdbc.queryForObject("select count(*) from monthly_budgets where alerts_enabled",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select password_hash from identity_users where id=?",String.class,ALICE)).isEqualTo(hash);
        String csrf=json.readTree(request("/api/v1/auth/csrf",null,null).body()).get("token").asText();
        assertThat(request("/api/v1/auth/login",Map.of("identifier","fixture-alice","password",PASSWORD),csrf).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select password_hash from identity_users where id=?",String.class,ALICE)).startsWith("{argon2}");
        String workspace=jdbc.queryForObject("select id::text from workspaces where owner_user_id=?",String.class,ALICE);
        var accounts=request("/api/v1/workspaces/"+workspace+"/accounts",null,null);
        assertThat(accounts.statusCode()).isEqualTo(200);var account=json.readTree(accounts.body()).get(0);
        assertThat(account.get("position").asText()).isEqualTo("776.56");assertThat(account.get("legacyReconstructed").asBoolean()).isTrue();
        String other=jdbc.queryForObject("select id::text from workspaces where owner_user_id<>?",String.class,ALICE);
        var forbidden=request("/api/v1/workspaces/"+other+"/accounts",null,null);
        assertThat(forbidden.statusCode()).isIn(403,404);assertThat(forbidden.body()).doesNotContain("999.99");
        try(var old=connect("legacy_fixture");var statement=old.createStatement();var rows=statement.executeQuery("select count(*),sum(amount) from transactions")){
            rows.next();assertThat(rows.getInt(1)).isEqualTo(5);assertThat(rows.getBigDecimal(2)).isEqualByComparingTo("2223.63");
        }
        // Only the target API is advertised, even while immutable migration fixtures remain.
        var openapi=request("/v3/api-docs",null,null);assertThat(openapi.statusCode()).isEqualTo(200);
        Files.writeString(Path.of("target/generated-openapi.json"),openapi.body());
    }
}
