package com.tracker.finance.modules.ledger.infrastructure;
import com.tracker.finance.modules.ledger.application.LedgerReportRead;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class JdbcLedgerReports implements LedgerReportRead {
    private final NamedParameterJdbcTemplate jdbc;private final WorkspaceAccess access;
    private static final String FILTER=" workspace_id=:w and effective_date between :fromDay and :toDay and report_scope=:scope and (cast(:account as uuid) is null or account_id=:account) ";
    public JdbcLedgerReports(JdbcTemplate jdbc,WorkspaceAccess access){this.jdbc=new NamedParameterJdbcTemplate(jdbc);this.access=access;}
    private Map<String,Object> parameters(Range r){
        CommandExecutor.requireTransaction();access.requireMember(r.workspaceId());
        if(r.from()==null||r.to()==null||r.from().isAfter(r.to())||java.time.temporal.ChronoUnit.DAYS.between(r.from(),r.to())>365)throw PlatformException.invalid("INVALID_DATE_RANGE");
        var p=new HashMap<String,Object>();p.put("w",r.workspaceId());p.put("fromDay",r.from());p.put("toDay",r.to());p.put("account",r.accountId());p.put("scope",r.accountId()==null?"AREA":"ACCOUNT");
        if(r.accountId()!=null&&jdbc.queryForObject("select count(*) from accounts where workspace_id=:w and id=:account",p,Integer.class)==0)throw new PlatformException(404,"RESOURCE_NOT_FOUND","This account is not available.");
        return p;
    }
    @Override public Totals summary(Range r){
        var p=parameters(r);Map<Measure,Money> totals=new EnumMap<>(Measure.class);for(var m:Measure.values())totals.put(m,Money.parse("0"));
        jdbc.query("select measure,sum(amount) as amount from ledger_report_contributions where "+FILTER+" group by measure",p,rs->{String measure=rs.getString("measure");if(!"ADJUSTMENT".equals(measure))totals.put(Measure.valueOf(measure),new Money(rs.getBigDecimal("amount")));});
        var positions=jdbc.query("""
            select a.id,a.name,a.type,a.archived,coalesce(sum(p.signed_amount) filter(where p.effective_date<:fromDay),0) as starting,
            coalesce(sum(p.signed_amount),0) as position from accounts a left join account_postings p
            on p.workspace_id=a.workspace_id and p.account_id=a.id and p.effective_date<=:toDay
            where a.workspace_id=:w and (cast(:account as uuid) is null or a.id=:account)
            group by a.id order by a.normalized_name,a.id
            """,p,(rs,n)->{BigDecimal balance=rs.getBigDecimal("position");return new Position(rs.getObject("id",UUID.class),rs.getString("name"),rs.getString("type"),rs.getBoolean("archived"),new Money(rs.getBigDecimal("starting")),new Money(balance),new Money("CREDIT_CARD".equals(rs.getString("type"))?balance.negate().max(BigDecimal.ZERO):BigDecimal.ZERO));});
        return new Totals(Map.copyOf(totals),positions);
    }
    @Override public List<CategoryTotal> categories(Range r){
        var p=parameters(r);
        return jdbc.query("""
            select f.category_id,c.name,c.archived,
            coalesce(sum(f.amount) filter(where measure='INCOME'),0) as income,
            coalesce(sum(f.amount) filter(where measure='CONSUMPTION'),0) as consumption
            from ledger_report_contributions f join categories c on c.workspace_id=f.workspace_id and c.id=f.category_id
            where f.workspace_id=:w and effective_date between :fromDay and :toDay and report_scope=:scope
            and (cast(:account as uuid) is null or f.account_id=:account) and measure in ('INCOME','CONSUMPTION')
            group by f.category_id,c.name,c.archived,c.normalized_name order by c.normalized_name,f.category_id
            """,p,(rs,n)->new CategoryTotal(rs.getObject("category_id",UUID.class),rs.getString("name"),rs.getBoolean("archived"),new Money(rs.getBigDecimal("income")),new Money(rs.getBigDecimal("consumption"))));
    }
    @Override public List<TrendTotal> trends(Range r,Bucket bucket){
        var p=parameters(r);p.put("bucket",bucket==Bucket.DAY?"day":"month");p.put("step",bucket==Bucket.DAY?"1 day":"1 month");
        return jdbc.query("""
            with totals as (
                select date_trunc(:bucket,effective_date)::date as day,measure,sum(amount) as amount
                from ledger_report_contributions where
            """+FILTER+"""
                group by day,measure
            ) select series.day::date as day,
            coalesce(sum(amount) filter(where measure='INCOME'),0) as income,
            coalesce(sum(amount) filter(where measure='CONSUMPTION'),0) as consumption,
            coalesce(sum(amount) filter(where measure='CASH_INFLOW'),0) as cash_in,
            coalesce(sum(amount) filter(where measure='CASH_OUTFLOW'),0) as cash_out,
            coalesce(sum(amount) filter(where measure='NET_CASH_CHANGE'),0) as cash_change
            from generate_series(date_trunc(:bucket,cast(:fromDay as timestamp)),date_trunc(:bucket,cast(:toDay as timestamp)),cast(:step as interval)) series(day)
            left join totals t on t.day=series.day group by series.day order by series.day
            """,p,(rs,n)->new TrendTotal(rs.getObject("day",LocalDate.class),new Money(rs.getBigDecimal("income")),new Money(rs.getBigDecimal("consumption")),new Money(rs.getBigDecimal("cash_in")),new Money(rs.getBigDecimal("cash_out")),new Money(rs.getBigDecimal("cash_change"))));
    }
}
