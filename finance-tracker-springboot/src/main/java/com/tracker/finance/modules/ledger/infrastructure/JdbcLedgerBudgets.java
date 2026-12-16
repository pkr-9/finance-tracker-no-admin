package com.tracker.finance.modules.ledger.infrastructure;
import com.tracker.finance.modules.ledger.application.LedgerBudgetRead;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.YearMonth;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class JdbcLedgerBudgets implements LedgerBudgetRead {
    private final JdbcTemplate jdbc;private final WorkspaceAccess access;
    public JdbcLedgerBudgets(JdbcTemplate jdbc,WorkspaceAccess access){this.jdbc=jdbc;this.access=access;}
    public List<Category> categories(UUID w){CommandExecutor.requireTransaction();access.requireMember(w);return jdbc.query("select id,name,applicable_type,archived from categories where workspace_id=? order by normalized_name,id",(r,n)->new Category(r.getObject("id",UUID.class),r.getString("name"),"EXPENSE".equals(r.getString("applicable_type")),r.getBoolean("archived")),w);}
    public Map<UUID,Money> consumption(UUID w,YearMonth month){
        CommandExecutor.requireTransaction();access.requireMember(w);if(month==null||month.getYear()<1||month.getYear()>9999)throw PlatformException.invalid("INVALID_MONTH");
        var values=new HashMap<UUID,Money>();jdbc.query("select category_id,sum(amount) as amount from ledger_report_contributions where workspace_id=? and effective_date between ? and ? and report_scope='AREA' and measure='CONSUMPTION' group by category_id",r->{values.put(r.getObject("category_id",UUID.class),new Money(r.getBigDecimal("amount")));},w,month.atDay(1),month.atEndOfMonth());return Map.copyOf(values);
    }
}
