package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Collections;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
/** Short batches keep cleanup from consuming the interactive pool. Failed cleanup is observable and retried. */
public final class PlatformMaintenance {
    private final PrivateObjectStore objects;
    private final RateLimiter rates;
    private final JdbcTemplate jdbc;
    private final MeterRegistry metrics;
    public PlatformMaintenance(PrivateObjectStore objects,RateLimiter rates,JdbcTemplate jdbc,MeterRegistry metrics,
                               Set<String> registeredTypes) {
        this.objects=objects; this.rates=rates; this.jdbc=jdbc; this.metrics=metrics;
        metrics.gauge("platform.jobs.failed",jdbc,j->j.queryForObject("select count(*) from jobs where state='FAILED'",Long.class));
        metrics.gauge("platform.jobs.pending",jdbc,j->j.queryForObject("select count(*) from jobs where state in ('READY','RUNNING')",Long.class));
        metrics.gauge("platform.jobs.oldest.seconds",jdbc,j->j.queryForObject("select coalesce(extract(epoch from clock_timestamp()-min(available_at)),0) from jobs where state='READY' and available_at<=clock_timestamp()",Double.class));
        metrics.gauge("platform.mail.attempts.today",jdbc,j->j.queryForObject("select coalesce(sum(count),0) from rate_limit_windows where action='ALL_MAIL' and expires_at>clock_timestamp()",Double.class));
        // Match JdbcJobStore.dispatchOutbox. Other domain references are retained
        // for future consumers and must never be acknowledged by the monitor.
        if (registeredTypes.isEmpty()) throw new IllegalArgumentException("No registered job handlers");
        Object[] types = registeredTypes.toArray();
        String placeholders = String.join(",", Collections.nCopies(types.length, "?"));
        String pending = " from outbox_events where dispatched_at is null and event_type ";
        metrics.gauge("platform.outbox.oldest.seconds", jdbc, j -> j.queryForObject(
                "select coalesce(extract(epoch from clock_timestamp()-min(created_at)),0)" +
                pending + "in (" + placeholders + ")", Double.class, types));
        metrics.gauge("platform.outbox.unrouted", jdbc, j -> j.queryForObject(
                "select count(*)" + pending + "not in (" + placeholders + ")", Long.class, types));
    }
    @Scheduled(fixedDelayString="${app.retention.poll-ms:60000}")
    public void clean() {
        try { rates.expire(1000); objects.expire(100); }
        catch(RuntimeException ex) { metrics.counter("platform.retention.failures").increment(); }
        try {
            jdbc.update("delete from platform_audit where id in (select id from platform_audit where created_at<clock_timestamp()-interval '30 days' limit 1000)");
            // Keep job/outbox deduplication identities until their owner explicitly purges the business resource.
        } catch(RuntimeException ex) { metrics.counter("platform.retention.failures").increment(); }
    }
}
