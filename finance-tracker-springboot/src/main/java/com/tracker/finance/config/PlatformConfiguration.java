package com.tracker.finance.config;
import com.tracker.finance.modules.platform.application.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods=false)
public class PlatformConfiguration {
    @Bean static org.springframework.beans.factory.config.BeanFactoryPostProcessor validateBeforeDatabaseInitialization(org.springframework.core.env.Environment environment) {
        return beanFactory -> new EnvironmentSafety(environment).afterPropertiesSet();
    }
    @Bean CommandExecutor commandExecutor(JdbcTemplate jdbc, PlatformTransactionManager tx) { return new com.tracker.finance.modules.platform.infrastructure.JdbcCommandExecutor(jdbc,tx); }
    @Bean OutboxWriter outboxWriter(JdbcTemplate jdbc) { return new com.tracker.finance.modules.platform.infrastructure.JdbcOutboxWriter(jdbc); }
    @Bean AuditWriter auditWriter(JdbcTemplate jdbc) { return new com.tracker.finance.modules.platform.infrastructure.JdbcAuditWriter(jdbc); }
    @Bean JobStore jobStore(JdbcTemplate jdbc, PlatformTransactionManager tx) { return new com.tracker.finance.modules.platform.infrastructure.JdbcJobStore(jdbc,tx); }
    @Configuration(proxyBeanMethods=false)
    @ConditionalOnProperty(name="app.jobs.enabled",havingValue="true")
    @EnableScheduling
    static class Workers {
        @Bean JobRunner jobRunner(JobStore store, List<JobHandler> handlers, MeterRegistry registry, org.springframework.beans.factory.ObjectProvider<RuntimeFence> fences) { return new JobRunner(store,handlers,registry,()->fences.orderedStream().allMatch(RuntimeFence::ready)); }
    }
}
