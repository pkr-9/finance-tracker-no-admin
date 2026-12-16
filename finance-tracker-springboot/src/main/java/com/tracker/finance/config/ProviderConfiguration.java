package com.tracker.finance.config;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.*;
import com.tracker.finance.shared.identifiers.CursorCodec;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="app.providers.enabled",havingValue="true")
@DependsOn("environmentSafety")
public class ProviderConfiguration {
    @Bean @ConditionalOnProperty(name="app.jobs.enabled",havingValue="true")
    PlatformMaintenance platformMaintenance(PrivateObjectStore objects, RateLimiter rates, JdbcTemplate jdbc,
            io.micrometer.core.instrument.MeterRegistry metrics, List<JobHandler> handlers,
            List<com.tracker.finance.modules.notification.application.NoticeSource> notices) {
        Set<String> types = new HashSet<>();
        handlers.forEach(handler -> types.add(handler.type()));
        // A missing delivery handler must not silently turn a notice into a retained reference.
        for (var notice : notices) {
            if (!types.containsAll(notice.types())) throw new IllegalStateException("Missing notification handler");
        }
        return new PlatformMaintenance(objects,rates,jdbc,metrics,types);
    }
    @Bean RateLimiter rateLimiter(JdbcTemplate jdbc, Clock clock, @Value("${app.hmac-key-file}") String path) { return new com.tracker.finance.modules.platform.infrastructure.JdbcRateLimiter(jdbc,clock,SecretFiles.key(path)); }
    @Bean CursorCodec cursorCodec(Clock clock,@Value("${app.hmac-key-file}") String path) { return new CursorCodec(SecretFiles.key(path),clock); }
    @Bean ObjectCipher objectCipher(@Value("${app.object-key-file}") String path) {
        Properties props=SecretFiles.properties(path); Map<String,byte[]> keys=new HashMap<>();
        for(String name:props.stringPropertyNames()) if(!name.equals("active")) keys.put(name,Base64.getDecoder().decode(props.getProperty(name)));
        return new ObjectCipher(props.getProperty("active"),keys);
    }
    @Bean S3Client s3Client(Environment env) {
        Properties credentials=SecretFiles.properties(env.getRequiredProperty("app.storage.credentials-file"));
        return S3Client.builder().endpointOverride(URI.create(env.getRequiredProperty("app.storage.endpoint")))
                .region(Region.of(env.getProperty("app.storage.region","auto"))).forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(credentials.getProperty("accessKey"),credentials.getProperty("secretKey"))))
                .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(3)).socketTimeout(Duration.ofSeconds(10)))
                .overrideConfiguration(c->c.apiCallTimeout(Duration.ofSeconds(15)).apiCallAttemptTimeout(Duration.ofSeconds(10)).retryPolicy(r->r.numRetries(0)))
                .build();
    }
    @Bean PrivateObjectStore privateObjectStore(S3Client s3,ObjectCipher cipher,JdbcTemplate jdbc,PlatformTransactionManager tx,Clock clock,Environment env) {
        return new EncryptedObjectStore(new S3BlobTransport(s3,env.getRequiredProperty("app.storage.bucket")),cipher,jdbc,tx,clock,
                env.getProperty("app.storage.max-object-bytes",Integer.class,33554432),env.getProperty("app.storage.quota-bytes",Long.class,268435456L));
    }
    @Bean EmailSender emailSender(Environment env,RateLimiter limiter,org.springframework.beans.factory.ObjectProvider<JavaMailSender> smtp) {
        String from=env.getRequiredProperty("app.mail.from"); EmailSender transport;
        if("smtp".equals(env.getRequiredProperty("app.mail.transport"))) transport=new SmtpEmailSender(smtp.getObject(),from);
        else {
            var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
            factory.setReadTimeout(Duration.ofSeconds(10));
            RestClient client=RestClient.builder().baseUrl("https://api.resend.com").requestFactory(factory)
                    .defaultHeader("Authorization","Bearer "+SecretFiles.read(env.getRequiredProperty("app.mail.api-key-file"))).build();
            transport=new ResendEmailSender(client,from);
        }
        return new QuotaEmailSender(transport,limiter,env.getProperty("app.mail.daily-cap",Integer.class,90),env.getProperty("app.mail.optional-daily-cap",Integer.class,40),
                env.getProperty("app.mail.recovery-reserve",Integer.class,0));
    }
}
