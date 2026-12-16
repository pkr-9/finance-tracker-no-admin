package com.tracker.finance.config;
import org.flywaydb.core.Flyway;
/** One-shot entry point: only this process receives migration credentials. Never creates an automatic baseline. */
public final class DatabaseMigrations {
    private DatabaseMigrations() {}
    public static void main(String[] args) {
        String mode=System.getenv("APP_MIGRATION_ENV");
        String url=System.getenv("APP_MIGRATION_URL");
        if (!java.util.Set.of("local","prod").contains(mode==null?"":mode) || url==null
                || (mode.equals("prod") && !EnvironmentSafety.verifiedDatabase(url)))
            throw new IllegalStateException("Explicit migration environment and verified database URL required");
        var configuration=Flyway.configure().dataSource(url,SecretFiles.read(System.getenv("APP_MIGRATION_USER_FILE")),SecretFiles.read(System.getenv("APP_MIGRATION_PASSWORD_FILE")))
                .locations("classpath:db/migration").baselineOnMigrate(false).cleanDisabled(true).validateMigrationNaming(true);
        // The migrator can assume the non-login schema owner; the API cannot.
        if(mode.equals("prod")||"true".equals(System.getenv("APP_MIGRATION_RESTRICTED_ROLES")))configuration.initSql("SET ROLE finance_owner");
        configuration.load().migrate();
    }
}
