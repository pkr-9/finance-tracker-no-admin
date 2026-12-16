package com.tracker.finance.modules.budget.infrastructure;
import com.tracker.finance.modules.budget.application.BudgetStore;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class JdbcBudgetStore implements BudgetStore {
    private final JdbcTemplate jdbc;public JdbcBudgetStore(JdbcTemplate jdbc){this.jdbc=jdbc;}
    private Saved map(ResultSet r,int n)throws SQLException{return new Saved(r.getObject("id",UUID.class),r.getObject("workspace_id",UUID.class),r.getObject("category_id",UUID.class),YearMonth.from(r.getObject("month_start",LocalDate.class)),new Money(r.getBigDecimal("limit_amount")),r.getInt("alert_threshold_percent"),r.getBoolean("alerts_enabled"),new Money(r.getBigDecimal("last_spent")),r.getLong("version"));}
    public List<Saved> list(UUID w,YearMonth month){CommandExecutor.requireTransaction();return jdbc.query("select * from monthly_budgets where workspace_id=? and month_start=? and deleted_at is null order by category_id,id",this::map,w,month.atDay(1));}
    public Saved get(UUID w,UUID id){CommandExecutor.requireTransaction();var rows=jdbc.query("select * from monthly_budgets where workspace_id=? and id=? and deleted_at is null for update",this::map,w,id);if(rows.isEmpty())throw new PlatformException(404,"RESOURCE_NOT_FOUND","This budget is not available.");return rows.getFirst();}
    public void insert(Saved v,UUID actor){
        CommandExecutor.requireTransaction();int count=jdbc.update("insert into monthly_budgets(id,workspace_id,category_id,month_start,limit_amount,alert_threshold_percent,alerts_enabled,last_spent,created_by) values (?,?,?,?,?,?,?,?,?) on conflict(workspace_id,category_id,month_start) where deleted_at is null do nothing",v.id(),v.workspaceId(),v.categoryId(),v.month().atDay(1),v.limit().value(),v.threshold(),v.alertsEnabled(),v.lastSpent().value(),actor);
        if(count==0)throw new PlatformException(409,"BUDGET_EXISTS","This category already has a budget for that month.");
    }
    public void update(Saved v){CommandExecutor.requireTransaction();jdbc.update("update monthly_budgets set limit_amount=?,alert_threshold_percent=?,alerts_enabled=?,last_spent=?,version=?,updated_at=current_timestamp where workspace_id=? and id=?",v.limit().value(),v.threshold(),v.alertsEnabled(),v.lastSpent().value(),v.version(),v.workspaceId(),v.id());}
    public void delete(UUID w,UUID id){CommandExecutor.requireTransaction();jdbc.update("update monthly_budgets set deleted_at=current_timestamp,updated_at=current_timestamp,version=version+1 where workspace_id=? and id=?",w,id);}
    public void observed(UUID w,UUID id,Money spent){CommandExecutor.requireTransaction();jdbc.update("update monthly_budgets set last_spent=? where workspace_id=? and id=?",spent.value(),w,id);}
    public Optional<UUID> crossing(Saved v,Money spent,String cause){
        CommandExecutor.requireTransaction();UUID id=UUID.randomUUID();int inserted=jdbc.update("insert into budget_threshold_crossings(id,workspace_id,budget_id,month_start,threshold_percent,budget_version,category_id,limit_amount,spent_amount,cause) values (?,?,?,?,?,?,?,?,?,?) on conflict(budget_id,month_start,threshold_percent) do nothing",id,v.workspaceId(),v.id(),v.month().atDay(1),v.threshold(),v.version(),v.categoryId(),v.limit().value(),spent.value(),cause);return inserted==0?Optional.empty():Optional.of(id);
    }
}
