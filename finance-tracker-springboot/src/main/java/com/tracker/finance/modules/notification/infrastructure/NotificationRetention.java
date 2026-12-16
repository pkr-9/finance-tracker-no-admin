package com.tracker.finance.modules.notification.infrastructure;

import com.tracker.finance.modules.platform.application.RetentionContributor;
import java.time.*;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Bounded retention; identity deletion must revoke access before this contributor runs. */
@Component
public final class NotificationRetention implements RetentionContributor {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final boolean enabled;
    private final io.micrometer.core.instrument.MeterRegistry metrics;
    public NotificationRetention(JdbcTemplate db, PlatformTransactionManager manager,Clock clock,org.springframework.core.env.Environment env,io.micrometer.core.instrument.MeterRegistry metrics) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
        this.clock=clock;this.enabled=env.getProperty("app.jobs.enabled",Boolean.class,false);this.metrics=metrics;
    }
    public String module() { return "NOTIFICATIONS"; }
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=60000)
    public void tick(){if(enabled)try{expireBefore(clock.instant(),100);}catch(RuntimeException ex){metrics.counter("platform.retention.failures").increment();}}
    public int expireBefore(Instant cutoff, int batchSize) {
        valid(batchSize);
        Instant until=cutoff.isBefore(clock.instant())?cutoff:clock.instant();
        return tx.execute(status->{
            // A digest has a 24-hour send window but keeps delivery metadata for 30 days.
            db.update("update notification_digests set state='SUPPRESSED' where id in(select id from notification_digests where state in ('QUEUED','RETRY') and expires_at<=? order by expires_at limit ?)",Timestamp.from(until),batchSize);
            var ids=db.queryForList("select id from notifications where expires_at<=? order by expires_at,id limit ?",UUID.class,Timestamp.from(until),batchSize);
            ids.forEach(this::removeNotice);
            var digests=db.queryForList("select id from notification_digests where created_at<=? order by created_at,id limit ?",UUID.class,Timestamp.from(until.minus(Duration.ofDays(30))),batchSize-ids.size());
            digests.forEach(this::removeDigest);
            return ids.size()+digests.size();
        });
    }
    public boolean purgePrivateData(UUID userId, int batchSize) {
        valid(batchSize);
        return Boolean.TRUE.equals(tx.execute(status -> {
            var states = db.queryForList("select status from identity_users where id=? for update", String.class, userId);
            if (states.isEmpty()) return true;
            if (!states.getFirst().equals("DELETING")) throw new IllegalStateException("Private purge requires a deleting identity");
            var notices=db.queryForList("select id from notifications where recipient_id=? order by id limit ?",UUID.class,userId,batchSize);notices.forEach(this::removeNotice);
            var digests=db.queryForList("select id from notification_digests where user_id=? order by id limit ?",UUID.class,userId,batchSize-notices.size());digests.forEach(this::removeDigest);
            if(notices.size()+digests.size()==batchSize)return false;
            db.update("delete from notification_digest_clock where user_id=?",userId);
            db.update("delete from notification_preferences where user_id=?", userId);return true;
        }));
    }
    private void removeNotice(UUID id){db.update("delete from command_receipts where resource_type='NOTIFICATION' and resource_id=?",id);db.update("delete from notifications where id=?",id);}
    private void removeDigest(UUID id){db.update("delete from jobs where type='NOTIFICATION_DIGEST' and payload_reference=?",id);db.update("delete from notification_digests where id=?",id);}
    private void valid(int batch) {
        if (batch < 1 || batch > 100) throw new IllegalArgumentException("Batch must be 1..100");
    }
}
