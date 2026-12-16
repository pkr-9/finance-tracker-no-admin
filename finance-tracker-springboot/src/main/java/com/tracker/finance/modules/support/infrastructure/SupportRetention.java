package com.tracker.finance.modules.support.infrastructure;
import com.tracker.finance.modules.platform.application.RetentionContributor;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.*;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Component
public final class SupportRetention implements RetentionContributor {
    private final JdbcTemplate db;private final TransactionTemplate tx;private final Clock clock;private final boolean enabled;private final MeterRegistry metrics;
    public SupportRetention(JdbcTemplate db,PlatformTransactionManager manager,Clock clock,Environment env,MeterRegistry metrics){
        this.db=db;this.clock=clock;this.tx=new TransactionTemplate(manager);this.metrics=metrics;enabled=env.getProperty("app.jobs.enabled",Boolean.class,false);
    }
    public String module(){return "SUPPORT";}
    @Scheduled(fixedDelay=60000) public void tick(){if(enabled)try{expireBefore(clock.instant(),100);}catch(RuntimeException ex){metrics.counter("platform.retention.failures").increment();}}
    private void valid(int batch){if(batch<1||batch>100)throw new IllegalArgumentException("Batch must be 1..100");}
    public int expireBefore(Instant cutoff,int batch){
        valid(batch);Instant until=cutoff.isBefore(clock.instant())?cutoff:clock.instant();
        return db.update("delete from support_requests where id in(select id from support_requests where expires_at<=? order by expires_at,id limit ?)",Timestamp.from(until),batch);
    }
    public boolean purgePrivateData(UUID user,int batch){
        valid(batch);return Boolean.TRUE.equals(tx.execute(status->{
            var states=db.queryForList("select status from identity_users where id=? for update",String.class,user);
            if(states.isEmpty())return true;if(!states.getFirst().equals("DELETING"))throw new IllegalStateException("Private purge requires a deleting identity");
            int removed=db.update("delete from support_requests where id in(select id from support_requests where requester_id=? order by id limit ?)",user,batch);
            return removed<batch;
        }));
    }
}
