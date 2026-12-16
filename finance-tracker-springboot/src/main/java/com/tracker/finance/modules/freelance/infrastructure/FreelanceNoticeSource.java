package com.tracker.finance.modules.freelance.infrastructure;
import com.tracker.finance.modules.notification.application.NoticeSource;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class FreelanceNoticeSource implements NoticeSource {
    private final JdbcTemplate db;private final Clock clock;
    public FreelanceNoticeSource(JdbcTemplate db,Clock clock){this.db=db;this.clock=clock;}
    public Set<String> types(){return Set.of("INVOICE_DUE","TAX_PAYMENT_DUE");}
    public Optional<Event> resolve(String type,UUID reference){
        if(type.equals("INVOICE_DUE"))return db.query("""
            select i.workspace_id,root.due_notified_at from invoice_positions i join invoices root on root.id=i.id join workspaces w on w.id=i.workspace_id
            where i.id=? and not i.draft and i.void_date is null and i.outstanding>0 and root.due_notified_at is not null
            and i.due_date <= (?::timestamptz at time zone w.timezone)::date
            """,(r,n)->new Event(reference,1,r.getObject(1,UUID.class),null,null,r.getTimestamp(2).toInstant(),
                "An invoice has an outstanding amount due","/w/"+r.getObject(1)+"/invoices/"+reference),reference,Timestamp.from(clock.instant())).stream().findFirst();
        return db.query("""
            select d.workspace_id,d.notified_at from tax_planned_payments d join workspaces w on w.id=d.workspace_id
            where d.id=? and not d.deleted and d.completed_payment_id is null and d.notified_at is not null
            and d.due_date <= (?::timestamptz at time zone w.timezone)::date
            """,(r,n)->new Event(reference,1,r.getObject(1,UUID.class),null,null,r.getTimestamp(2).toInstant(),
                "A planned tax payment is due","/w/"+r.getObject(1)+"/tax"),reference,Timestamp.from(clock.instant())).stream().findFirst();
    }
}
