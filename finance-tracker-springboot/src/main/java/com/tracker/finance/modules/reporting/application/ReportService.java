package com.tracker.finance.modules.reporting.application;
import static com.tracker.finance.modules.reporting.application.ReportViews.*;
import static com.tracker.finance.modules.ledger.application.LedgerReportRead.*;
import com.tracker.finance.modules.ledger.application.LedgerReportRead;
import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.workspace.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Service
public final class ReportService {
    private final LedgerReportRead ledger;private final ActorContext actors;private final WorkspaceService workspaces;private final WorkspaceAccess access;
    private final ReportExtensions extensions;private final Clock clock;private final TransactionTemplate tx;
    public ReportService(LedgerReportRead ledger,ActorContext actors,WorkspaceService workspaces,WorkspaceAccess access,ReportExtensions extensions,Clock clock,PlatformTransactionManager manager){
        this.ledger=ledger;this.actors=actors;this.workspaces=workspaces;this.access=access;this.extensions=extensions;this.clock=clock;tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    private ReportScope scope(UUID w,String from,String to,UUID account){
        var area=workspaces.get(w);LocalDate today=FinancialDates.today(clock,ZoneId.of(area.timezone()));
        return dates(new ReportScope(w,area.name(),area.kind().name(),area.timezone(),"INR",from==null?today.withDayOfMonth(1):FinancialDates.day(from),to==null?today.withDayOfMonth(today.lengthOfMonth()):FinancialDates.day(to),account));
    }
    private ReportScope dates(ReportScope s){if(s.from().isAfter(s.to())||java.time.temporal.ChronoUnit.DAYS.between(s.from(),s.to())>365)throw PlatformException.invalid("INVALID_DATE_RANGE");return s;}
    private Range range(ReportScope s){return new Range(s.workspaceId(),s.from(),s.to(),s.accountId());}
    private Metric metric(ReportScope s,Measure measure,Money value,UUID category){
        boolean available=extensions.available(measure) && ("FREELANCE".equals(s.kind()) ||
            !Set.of(Measure.REIMBURSEMENT_RECOVERY,Measure.REIMBURSABLE_COST,Measure.CAPITAL_COST,Measure.TAX_PAYMENT).contains(measure));
        String definition=switch(measure){
            case INCOME -> "Actual income recorded in this area; excludes openings, transfers, refunds and expected receipts.";
            case CONSUMPTION -> "Recorded spending less refunds on their actual dates; excludes funding transfers and adjustments.";
            case PERIOD_SURPLUS -> "Actual income minus recorded spending; excludes capital, tax and reimbursable costs. This is not net worth or account balance.";
            case CASH_INFLOW -> s.accountId()==null?"Incoming actual money, including refunds; excludes openings, transfers and reconciliation adjustments.":"All positive movements in this account, including opening money, transfers and adjustments.";
            case CASH_OUTFLOW -> s.accountId()==null?"Outgoing actual money; excludes openings, transfers and reconciliation adjustments.":"All negative movements in this account, including opening debt, transfers and adjustments.";
            case NET_CASH_CHANGE -> "All signed account movements during the period; closing position minus starting position.";
            case OPENING_MOVEMENT -> "Signed opening balances effective during the period, after corrections.";
            case ADJUSTMENT_MOVEMENT -> "Signed reconciliation adjustments effective during the period.";
            case TRANSFER_MOVEMENT -> "Signed transfers; both sides within this area cancel, while transfers to another area change its position.";
            case REIMBURSEMENT_RECOVERY -> "Actual reimbursement recoveries, separate from income.";
            case CAPITAL_COST -> "Recorded equipment and capital purchases, separate from consumption.";
            case TAX_PAYMENT -> "Actual tax payments, separate from consumption.";
            case REIMBURSABLE_COST -> "Paid reimbursable costs, separate from expected recovery and consumption.";
        };
        return new Metric(available?value:null,available,definition,available?new DrillDown(s.workspaceId(),s.from(),s.to(),s.accountId(),category,measure):null);
    }
    private SummaryReport summarize(ReportScope s,UUID actor){
        var data=ledger.summary(range(s));var values=data.amounts();var context=new ReportContribution.Context(actor,s);
        var positions=data.positions().stream().map(p->new AccountPosition(p.id(),p.name(),p.type(),p.archived(),p.startingPosition(),p.position(),p.owedAmount(),s.to())).toList();
        Money starting=positions.stream().map(AccountPosition::startingPosition).reduce(Money.parse("0"),Money::plus),closing=positions.stream().map(AccountPosition::position).reduce(Money.parse("0"),Money::plus);
        return new SummaryReport(s,metric(s,Measure.INCOME,values.get(Measure.INCOME),null),metric(s,Measure.CASH_INFLOW,values.get(Measure.CASH_INFLOW),null),metric(s,Measure.CASH_OUTFLOW,values.get(Measure.CASH_OUTFLOW),null),metric(s,Measure.CONSUMPTION,values.get(Measure.CONSUMPTION),null),
            metric(s,Measure.REIMBURSEMENT_RECOVERY,values.get(Measure.REIMBURSEMENT_RECOVERY),null),metric(s,Measure.CAPITAL_COST,values.get(Measure.CAPITAL_COST),null),metric(s,Measure.TAX_PAYMENT,values.get(Measure.TAX_PAYMENT),null),metric(s,Measure.REIMBURSABLE_COST,values.get(Measure.REIMBURSABLE_COST),null),metric(s,Measure.PERIOD_SURPLUS,values.get(Measure.PERIOD_SURPLUS),null),
            metric(s,Measure.NET_CASH_CHANGE,values.get(Measure.NET_CASH_CHANGE),null),metric(s,Measure.OPENING_MOVEMENT,values.get(Measure.OPENING_MOVEMENT),null),metric(s,Measure.ADJUSTMENT_MOVEMENT,values.get(Measure.ADJUSTMENT_MOVEMENT),null),metric(s,Measure.TRANSFER_MOVEMENT,values.get(Measure.TRANSFER_MOVEMENT),null),starting,closing,positions,
            extensions.read(SectionGroup.EXPECTED,context),extensions.read(SectionGroup.OUTSTANDING,context),extensions.read(SectionGroup.HOUSEHOLD_SHARES,context),
            List.of("Expected recurring events, invoices and obligations are not actual cash.","Household consumption shares are separate from payments and are never inferred from the payer.","Period surplus excludes capital purchases, tax payments and reimbursable costs."),clock.instant());
    }
    public SummaryReport summary(UUID w,String from,String to,UUID account){return tx.execute(s->{UUID actor=actors.requireVerified();return summarize(scope(w,from,to,account),actor);});}
    public CategoryReport categories(UUID w,String from,String to,UUID account){return tx.execute(s->{
        var scope=scope(w,from,to,account);var rows=ledger.categories(range(scope)).stream().map(r->new CategoryRow(r.categoryId(),r.name(),r.archived(),metric(scope,Measure.INCOME,r.income(),r.categoryId()),metric(scope,Measure.CONSUMPTION,r.consumption(),r.categoryId()))).toList();return new CategoryReport(scope,rows,clock.instant());
    });}
    public TrendReport trends(UUID w,String from,String to,UUID account,Bucket bucket){return tx.execute(s->{
        var scope=scope(w,from,to,account);var rows=ledger.trends(range(scope),bucket).stream().map(r->{
            LocalDate start=r.start().isBefore(scope.from())?scope.from():r.start();LocalDate periodEnd=bucket==Bucket.DAY?r.start():r.start().withDayOfMonth(r.start().lengthOfMonth());LocalDate end=periodEnd.isAfter(scope.to())?scope.to():periodEnd;
            var part=new ReportScope(w,scope.name(),scope.kind(),scope.timezone(),"INR",start,end,account);
            return new TrendRow(r.start(),start,end,metric(part,Measure.INCOME,r.income(),null),metric(part,Measure.CONSUMPTION,r.consumption(),null),metric(part,Measure.PERIOD_SURPLUS,r.income().plus(r.consumption().negate()),null),metric(part,Measure.CASH_INFLOW,r.cashInflow(),null),metric(part,Measure.CASH_OUTFLOW,r.cashOutflow(),null),metric(part,Measure.NET_CASH_CHANGE,r.netCashChange(),null));
        }).toList();return new TrendReport(scope,bucket,rows,clock.instant());
    });}
    public OverviewReport overview(String from,String to){return tx.execute(s->{
        UUID actor=actors.requireVerified();LocalDate today=FinancialDates.today(clock,ZoneOffset.UTC);
        var root=dates(new ReportScope(null,"Your areas","OVERVIEW","UTC","INR",from==null?today.withDayOfMonth(1):FinancialDates.day(from),to==null?today.withDayOfMonth(today.lengthOfMonth()):FinancialDates.day(to),null));
        var areas=workspaces.list().items();areas.stream().map(WorkspaceViews.Workspace::id).sorted().forEach(access::requireMember);
        var reports=areas.stream().map(a->summarize(new ReportScope(a.id(),a.name(),a.kind().name(),a.timezone(),"INR",root.from(),root.to(),null),actor)).toList();
        return new OverviewReport(root.from(),root.to(),reports,extensions.read(SectionGroup.HOUSEHOLD_SHARES,new ReportContribution.Context(actor,root)),clock.instant());
    });}
}
