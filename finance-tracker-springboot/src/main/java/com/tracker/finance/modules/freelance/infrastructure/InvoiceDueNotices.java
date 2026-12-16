package com.tracker.finance.modules.freelance.infrastructure;
import com.tracker.finance.modules.platform.application.OutboxWriter;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Component
public final class InvoiceDueNotices {
    private final JdbcTemplate db;private final OutboxWriter outbox;private final TransactionTemplate tx;private final Clock clock;private final boolean enabled;
    public InvoiceDueNotices(JdbcTemplate db,OutboxWriter outbox,Clock clock,PlatformTransactionManager manager,Environment env) {
        this.db=db;this.outbox=outbox;this.clock=clock;this.tx=new TransactionTemplate(manager);this.tx.setTimeout(15);enabled=env.getProperty("app.jobs.enabled",Boolean.class,false);
    }
    @Scheduled(fixedDelay=60000) public void tick(){if(enabled)emitDue();}
    public int emitDue(){
        return tx.execute(status->{
            var ids=db.queryForList("""
                select i.id from invoices i join workspaces w on w.id=i.workspace_id join identity_users u on u.id=w.owner_user_id
                where i.due_notified_at is null and not i.draft and i.void_date is null and w.status='ACTIVE'
                and u.status='ACTIVE' and u.email_verified_at is not null and i.due_date <= (?::timestamptz at time zone w.timezone)::date
                order by i.due_date,i.id limit 50 for update of i skip locked
                """,UUID.class,Timestamp.from(clock.instant()));
            for(UUID id:ids){db.update("update invoices set due_notified_at=? where id=?",Timestamp.from(clock.instant()),id);outbox.append("INVOICE_DUE",id,1,id);}
            return ids.size();
        });
    }
}
