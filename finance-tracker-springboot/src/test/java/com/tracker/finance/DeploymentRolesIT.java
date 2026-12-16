package com.tracker.finance;

import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class DeploymentRolesIT {
    static final String PASSWORD="Synthetic restricted role password 42!";
    @Container static final PostgreSQLContainer DATABASE=new PostgreSQLContainer("postgres@sha256:266d3c257594e195b309ae9d1805e54c788f1d7b375f56bf6c367aac6c917e7b")
        .withDatabaseName("finance").withUsername("bootstrap").withPassword("synthetic");
    String sql(String file)throws Exception{
        try(var stream=getClass().getResourceAsStream("/db/operations/"+file)){
            return new String(stream.readAllBytes(),StandardCharsets.UTF_8).replace("\\set ON_ERROR_STOP on","")
                .replace(":'migrator_password'","'"+PASSWORD+"'").replace(":'runtime_password'","'"+PASSWORD+"'").replace(":'backup_password'","'"+PASSWORD+"'");
        }
    }
    Connection connect(String role)throws SQLException{return DriverManager.getConnection(DATABASE.getJdbcUrl(),role,PASSWORD);}
    @Test void realMigrationsAndRuntimeDmlWorkWithoutGivingTheApiDdlOrBackupWriteAccess()throws Exception{
        try(var admin=DriverManager.getConnection(DATABASE.getJdbcUrl(),DATABASE.getUsername(),DATABASE.getPassword());var statement=admin.createStatement()){
            statement.execute(sql("roles.sql"));
        }
        Flyway.configure().dataSource(DATABASE.getJdbcUrl(),"finance_migrator",PASSWORD).initSql("SET ROLE finance_owner")
            .locations("classpath:db/migration").baselineOnMigrate(false).cleanDisabled(true).load().migrate();
        try(var migration=connect("finance_migrator");var statement=migration.createStatement()){statement.execute(sql("runtime-grants.sql"));}
        try(var runtime=connect("finance_runtime");var statement=runtime.createStatement()){
            assertThat(statement.executeQuery("select count(*) from flyway_schema_history").next()).isTrue();
            assertThatThrownBy(()->statement.execute("create table forbidden(id int)")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->statement.execute("set role finance_owner")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->statement.execute("delete from flyway_schema_history")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->statement.execute("truncate identity_users cascade")).isInstanceOf(SQLException.class);
            for(String retired:java.util.List.of("users","transactions","budgets","recurring_expenses","legacy_migration_runs","legacy_migration_mappings")) {
                assertThatThrownBy(()->statement.executeQuery("select * from "+retired)).as(retired+" is offline only").isInstanceOf(SQLException.class);
                assertThatThrownBy(()->statement.execute("delete from "+retired)).isInstanceOf(SQLException.class);
            }
            try(var insert=runtime.prepareStatement("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at,status) values(?,?,?,?,?,now(),'PENDING_VERIFICATION')")){
                insert.setObject(1,UUID.randomUUID());insert.setString(2,"roles@example.invalid");insert.setString(3,"roles");insert.setString(4,"Synthetic roles");insert.setString(5,"synthetic-test-hash");assertThat(insert.executeUpdate()).isEqualTo(1);
            }
        }
        try(var backup=connect("finance_backup");var statement=backup.createStatement()){
            var rows=statement.executeQuery("select count(*) from identity_users");rows.next();assertThat(rows.getInt(1)).isEqualTo(1);
            assertThatThrownBy(()->statement.execute("delete from identity_users")).isInstanceOf(SQLException.class);
            assertThatThrownBy(()->statement.execute("set role finance_owner")).isInstanceOf(SQLException.class);
        }
    }
}
