package com.tracker.finance.modules.budget.infrastructure;
import com.tracker.finance.modules.notification.application.NoticeSource;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class BudgetNoticeSource implements NoticeSource {
    private final JdbcTemplate db;
    public BudgetNoticeSource(JdbcTemplate db){this.db=db;}
    public Set<String> types(){return Set.of("BUDGET_THRESHOLD_CROSSED");}
    public Optional<Event> resolve(String type,UUID reference){
        return db.query("""
            select c.workspace_id,c.created_at,c.month_start from budget_threshold_crossings c join monthly_budgets b on b.id=c.budget_id
            where c.id=? and b.deleted_at is null and b.alerts_enabled and b.alert_threshold_percent=c.threshold_percent
            and ((b.limit_amount=0 and b.last_spent>0) or (b.limit_amount>0 and b.last_spent*100>=b.limit_amount*b.alert_threshold_percent))
            """,(r,n)->new Event(reference,1,r.getObject(1,UUID.class),null,null,r.getTimestamp(2).toInstant(),
                "A budget threshold has been reached","/w/"+r.getObject(1)+"/budgets?month="+r.getDate(3).toLocalDate().toString().substring(0,7)),reference).stream().findFirst();
    }
}
