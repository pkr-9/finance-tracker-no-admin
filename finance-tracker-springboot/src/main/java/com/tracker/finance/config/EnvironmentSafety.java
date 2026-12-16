package com.tracker.finance.config;
import java.net.URI;
import java.util.Set;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Fail closed before exposing a service with development providers or schema mutation enabled. */
@Component
public final class EnvironmentSafety implements InitializingBean {
    private final Environment env;
    public EnvironmentSafety(Environment env) { this.env=env; }
    private String get(String key) { return env.getProperty(key,""); }
    private void require(boolean condition) { if(!condition) throw new IllegalStateException("Unsafe or incomplete platform configuration; review the environment contract"); }
    @Override public void afterPropertiesSet() {
        String mode=get("app.platform.environment");
        require(Set.of("local","test","prod").contains(mode));
        require(!env.matchesProfiles("prod") || mode.equals("prod"));
        // JDBC is the only persistence runtime. Still reject stale overrides that
        // could re-enable schema mutation if an ORM dependency is reintroduced.
        require(Set.of("", "none", "validate").contains(get("spring.jpa.hibernate.ddl-auto")));
        require("never".equals(get("spring.sql.init.mode")));
        require(!env.getProperty("spring.jpa.show-sql",Boolean.class,false));
        require(!env.getProperty("spring.jpa.open-in-view",Boolean.class,false));
        require(!env.getProperty("spring.flyway.baseline-on-migrate",Boolean.class,false));
        if(mode.equals("prod")) {
            require(env.getProperty("app.privacy.enabled",Boolean.class,false));
            require(env.getProperty("app.privacy.startup-reconcile",Boolean.class,true));
            require(!get("app.privacy.manifest-dir").isBlank());
            require(!get("app.privacy.key-file").isBlank()&&!get("app.privacy.key-file").equals(get("app.object-key-file")));
            require(!env.matchesProfiles("local", "test"));
            require(!env.getProperty("spring.flyway.enabled",Boolean.class,true));
            require(verifiedDatabase(get("spring.datasource.url")));
            require("resend".equals(get("app.mail.transport")));
            require(env.getProperty("app.providers.enabled",Boolean.class,false));
            require(httpsOrigin(get("app.frontend-origin")) && httpsOrigin(get("app.api-public-url")));
            require(get("app.cors.allowed-origins").equals(get("app.frontend-origin")));
            require(get("app.storage.endpoint").matches("https://[a-z0-9]+\\.r2\\.cloudflarestorage\\.com"));
            require(!env.getProperty("springdoc.api-docs.enabled",Boolean.class,true));
            require(!env.getProperty("springdoc.swagger-ui.enabled",Boolean.class,true));
            require("127.0.0.1".equals(get("management.server.address")));
            require("9090".equals(get("management.server.port")));
            require(!get("management.server.port").equals(get("server.port")));
            String registration=env.getProperty("app.registration-open","false");
            if (!"true".equalsIgnoreCase(registration) && !"false".equalsIgnoreCase(registration))
                throw new IllegalStateException("APP_REGISTRATION_OPEN must be true or false");
        }
        if(mode.equals("local") && env.getProperty("app.providers.enabled",Boolean.class,false)) {
            require("smtp".equals(get("app.mail.transport")));
            require(Set.of("127.0.0.1","localhost").contains(get("spring.mail.host")));
            require(get("app.storage.endpoint").matches("http://(127\\.0\\.0\\.1|localhost):[0-9]+"));
            require(get("app.mail.from").endsWith("@example.invalid"));
        }
    }
    public static boolean verifiedDatabase(String url) {
        if (!url.startsWith("jdbc:postgresql://") || !url.contains("?")) return false;
        String query=url.substring(url.indexOf('?')+1);
        var modes=java.util.Arrays.stream(query.split("&")).filter(p->p.startsWith("sslmode=")).toList();
        return modes.equals(java.util.List.of("sslmode=verify-full"))
                && !query.toLowerCase(java.util.Locale.ROOT).contains("sslfactory=");
    }
    private boolean httpsOrigin(String value) {
        try { URI uri=URI.create(value); return "https".equals(uri.getScheme()) && uri.getHost()!=null && uri.getUserInfo()==null && uri.getQuery()==null && uri.getFragment()==null && (uri.getPath().isEmpty() || "/".equals(uri.getPath())); }
        catch (IllegalArgumentException ex) { return false; }
    }
}
