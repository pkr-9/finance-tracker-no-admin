package com.tracker.finance.modules.freelance.application;
import com.tracker.finance.modules.reporting.application.ReportContribution;
import static com.tracker.finance.modules.reporting.application.ReportViews.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public final class InvoiceReports implements ReportContribution {
    private final FreelanceStore store;
    public InvoiceReports(FreelanceStore store){this.store=store;}
    public String id(){return "INVOICE_RECEIVABLES";}
    public java.util.Set<com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure> actualMeasures(){
        return java.util.Set.of(com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure.REIMBURSEMENT_RECOVERY,
            com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure.CAPITAL_COST,
            com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure.TAX_PAYMENT,
            com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure.REIMBURSABLE_COST);
    }
    public SectionGroup group(){return SectionGroup.OUTSTANDING;}
    public boolean supports(Context context){return "FREELANCE".equals(context.scope().kind());}
    public List<ProjectionItem> read(Context context){
        var s=context.scope();
        if(s.accountId()!=null)return List.of();
        return List.of(new ProjectionItem("Invoice receivables",store.outstandingThrough(s.workspaceId(),s.to()),"Unpaid invoice amount through the report end date."),
            new ProjectionItem("Recorded withholding",store.withholding(s.workspaceId(),s.from(),s.to()),"User-recorded noncash withholding dated within this period."));
    }
    public String coverageNote(Context c){return c.scope().accountId()==null?null:"Choose the whole freelance area for invoice balances and dated withholding.";}
}
