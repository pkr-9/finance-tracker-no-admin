package com.tracker.finance.modules.reporting.application;
import static com.tracker.finance.modules.reporting.application.ReportViews.*;
import com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
@Component
public final class ReportExtensions {
    private final ObjectProvider<ReportContribution> providers;
    public ReportExtensions(ObjectProvider<ReportContribution> providers){this.providers=providers;}
    public boolean available(Measure measure){
        if(!Set.of(Measure.REIMBURSEMENT_RECOVERY,Measure.CAPITAL_COST,Measure.TAX_PAYMENT,Measure.REIMBURSABLE_COST).contains(measure))return true;
        return providers.orderedStream().anyMatch(p->p.actualMeasures().contains(measure));
    }
    public Supplement read(SectionGroup group,ReportContribution.Context context){
        CommandExecutor.requireTransaction();
        if(group==SectionGroup.HOUSEHOLD_SHARES&&context.scope().accountId()!=null)return new Supplement(group,Availability.EXCLUDED_BY_ACCOUNT_FILTER,List.of());
        var sources=providers.orderedStream().filter(p->p.group()==group && p.supports(context)).map(p->{
            var rows=List.copyOf(p.read(context));if(rows.size()>100)throw new IllegalStateException("Report contribution exceeds bounded contract");return new ContributionSource(p.id(),rows,p.complete(context),p.coverageNote(context));
        }).toList();
        if(sources.stream().map(ContributionSource::id).distinct().count()!=sources.size())throw new IllegalStateException("Duplicate report contribution owner");
        return new Supplement(group,sources.isEmpty()?Availability.NOT_AVAILABLE:Availability.AVAILABLE,sources);
    }
}
