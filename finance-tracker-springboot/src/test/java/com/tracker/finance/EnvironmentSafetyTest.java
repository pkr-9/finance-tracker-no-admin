package com.tracker.finance;
import com.tracker.finance.config.EnvironmentSafety;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;
class EnvironmentSafetyTest {
    @Test void unsafeConfigurationFailsBeforeAnyDatabaseOrProviderBeanCanStart() {
        var touched=new java.util.concurrent.atomic.AtomicBoolean();
        try(var context=new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("unsafe",java.util.Map.of("app.platform.environment","prod","spring.jpa.hibernate.ddl-auto","update")));
            context.registerBean("wouldTouchDatabase",Object.class,()->{touched.set(true);return new Object();});
            context.register(com.tracker.finance.config.PlatformConfiguration.class);
            assertThatThrownBy(context::refresh).hasMessageContaining("Unsafe or incomplete platform configuration");
            assertThat(touched).isFalse();
        }
    }
    private MockEnvironment safe() {
        return new MockEnvironment().withProperty("app.platform.environment","prod")
                .withProperty("spring.sql.init.mode","never")
                .withProperty("spring.jpa.hibernate.ddl-auto","validate").withProperty("spring.jpa.open-in-view","false")
                .withProperty("spring.flyway.enabled","false").withProperty("spring.datasource.url","jdbc:postgresql://db.internal/finance?sslmode=verify-full")
                .withProperty("app.mail.transport","resend").withProperty("app.providers.enabled","true")
                .withProperty("app.privacy.enabled","true").withProperty("app.privacy.startup-reconcile","true")
                .withProperty("app.privacy.manifest-dir","/independent/deletion-manifest").withProperty("app.privacy.key-file","/secrets/deletion-keys.properties")
                .withProperty("app.object-key-file","/secrets/object-keys.properties")
                .withProperty("app.frontend-origin","https://app.example.invalid").withProperty("app.api-public-url","https://api.example.invalid")
                .withProperty("app.cors.allowed-origins","https://app.example.invalid")
                .withProperty("app.storage.endpoint","https://synthetic.r2.cloudflarestorage.com")
                .withProperty("springdoc.api-docs.enabled","false").withProperty("springdoc.swagger-ui.enabled","false")
                .withProperty("management.server.address","127.0.0.1").withProperty("management.server.port","9090").withProperty("server.port","8080");
    }
    @Test void productionRegistrationDefaultsClosedAndAcceptsExplicitBooleans() {
        var yaml=new org.springframework.beans.factory.config.YamlPropertiesFactoryBean();
        yaml.setResources(new org.springframework.core.io.ClassPathResource("application-prod.yml"));
        String setting=yaml.getObject().getProperty("app.registration-open");
        for (String value : new String[]{null,"false","true"}) {
            var env=safe().withProperty("app.registration-open",setting);
            if (value!=null) env.setProperty("APP_REGISTRATION_OPEN",value);
            new EnvironmentSafety(env).afterPropertiesSet();
            assertThat(env.getRequiredProperty("app.registration-open",Boolean.class)).isEqualTo("true".equals(value));
        }
    }
    @Test void productionRejectsAmbiguousRegistrationSettings() {
        for (String value : new String[]{"yes","on","1","enabled","tru",""}) {
            var env=safe().withProperty("app.registration-open",value);
            assertThatThrownBy(()->new EnvironmentSafety(env).afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("APP_REGISTRATION_OPEN");
        }
    }
    @Test void productionRejectsUnsafeOverrides() {
        new EnvironmentSafety(safe()).afterPropertiesSet();
        for(String[] override:new String[][]{{"spring.jpa.hibernate.ddl-auto","update"},{"spring.sql.init.mode","always"},{"spring.flyway.enabled","true"},
                {"spring.flyway.baseline-on-migrate","true"},{"spring.jpa.show-sql","true"},{"spring.datasource.url","jdbc:postgresql://db/finance?sslmode=require"},
                {"app.mail.transport","smtp"},{"app.cors.allowed-origins","*"},{"app.storage.endpoint","http://localhost:9099"},
                {"management.server.address","0.0.0.0"},{"springdoc.api-docs.enabled","true"},
                {"app.privacy.enabled","false"},{"app.privacy.startup-reconcile","false"},{"app.privacy.manifest-dir",""},
                {"app.privacy.key-file","/secrets/object-keys.properties"}})
            assertThatThrownBy(()->new EnvironmentSafety(safe().withProperty(override[0],override[1])).afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
    }
    @Test void jdbcRuntimeNeedsNoOrmConfigurationButStillRejectsSchemaInitialization() {
        var jdbc=safe(); jdbc.getPropertySources().forEach(source->{if(source instanceof org.springframework.core.env.MapPropertySource map)map.getSource().remove("spring.jpa.hibernate.ddl-auto");});
        new EnvironmentSafety(jdbc).afterPropertiesSet();
        assertThatThrownBy(()->new EnvironmentSafety(jdbc.withProperty("spring.sql.init.mode","embedded")).afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
    }
    @Test void localModeCannotUseAProductionRelay() {
        MockEnvironment local=safe().withProperty("app.platform.environment","local").withProperty("app.mail.transport","smtp")
                .withProperty("spring.mail.host","smtp.example.com").withProperty("app.storage.endpoint","http://localhost:9099").withProperty("app.mail.from","local@example.invalid");
        assertThatThrownBy(()->new EnvironmentSafety(local).afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
        local.withProperty("spring.mail.host","127.0.0.1"); new EnvironmentSafety(local).afterPropertiesSet();
    }
}
