package com.tracker.finance.modules.freelance.infrastructure;

import com.tracker.finance.modules.platform.application.OutboxWriter;
import java.time.Clock;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public final class TaxDueNotices {
    private final JdbcTemplate db;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final boolean enabled;
    public TaxDueNotices(JdbcTemplate db,OutboxWriter outbox,PlatformTransactionManager manager,Clock clock,@Value("${app.jobs.enabled:false}") boolean enabled){
        this.db=db;this.outbox=outbox;this.clock=clock;this.enabled=enabled;
        tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    @Scheduled(fixedDelayString="${app.tax.poll-ms:60000}")
    public void tick(){if(enabled)emitDue();}
    public int emitDue(){
        var ids=db.queryForList("""
            select d.id from tax_planned_payments d join workspaces w on w.id=d.workspace_id
            join identity_users u on u.id=w.owner_user_id
            where not d.deleted and d.completed_payment_id is null and d.notified_at is null
            and w.status='ACTIVE' and u.status='ACTIVE' and u.email_verified_at is not null
            and d.due_date <= (?::timestamptz at time zone w.timezone)::date
            order by d.due_date,d.id limit 50
            """,UUID.class,Timestamp.from(clock.instant()));
        int count=0;
        for(UUID id:ids) {
            count+=tx.execute(status->{
                var hints=db.queryForList("select w.id,w.owner_user_id from tax_planned_payments d join workspaces w on w.id=d.workspace_id where d.id=?",id);
                if(hints.isEmpty())return 0;
                var hint=hints.getFirst();Object owner=hint.get("owner_user_id"),w=hint.get("id");
                var user=db.queryForList("select id from identity_users where id=? and status='ACTIVE' and email_verified_at is not null for update",owner);
                if(user.isEmpty())return 0;
                var area=db.queryForList("select id from workspaces where id=? and owner_user_id=? and status='ACTIVE' for update",w,owner);
                if(area.isEmpty()||db.queryForObject("select count(*) from memberships where workspace_id=? and user_id=? and role='OWNER' and status='ACTIVE'",Integer.class,w,owner)!=1)return 0;
                int changed=db.update("""
                    update tax_planned_payments d set notified_at=? from workspaces w
                    where d.id=? and w.id=d.workspace_id and not d.deleted and d.completed_payment_id is null and d.notified_at is null
                    and d.due_date <= (?::timestamptz at time zone w.timezone)::date
                    """,Timestamp.from(clock.instant()),id,Timestamp.from(clock.instant()));
                if(changed==1)outbox.append("TAX_PAYMENT_DUE",id,1,id);
                return changed;
            });
        }
        return count;
    }
}
