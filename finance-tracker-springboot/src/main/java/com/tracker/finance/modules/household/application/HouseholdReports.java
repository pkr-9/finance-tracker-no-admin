package com.tracker.finance.modules.household.application;
import com.tracker.finance.modules.reporting.application.ReportContribution;
import com.tracker.finance.modules.reporting.application.ReportViews.*;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public final class HouseholdReports implements ReportContribution {
    private final HouseholdStore store;private final WorkspaceAccess access;
    public HouseholdReports(HouseholdStore store,WorkspaceAccess access) { this.store=store;this.access=access; }
    public String id() { return "HOUSEHOLD_SHARES"; }
    public SectionGroup group() { return SectionGroup.HOUSEHOLD_SHARES; }
    public List<ProjectionItem> read(Context context) {
        CommandExecutor.requireTransaction();
        // Personal and overview projections only; no household-wide total is added again.
        if(!Set.of("PERSONAL","OVERVIEW").contains(context.scope().kind()))return List.of();
        var result=new ArrayList<ProjectionItem>();
        for(UUID w:store.memberHouseholds(context.actorId())) {
            access.requireMember(w);result.add(new ProjectionItem(store.workspaceName(w),store.ownConsumption(w,context.actorId(),context.scope().from(),context.scope().to()),
                "Your consumption shares, including dependents assigned to you when recorded, less refunds. Separate from private-ledger spending and account cash; governed by household category budgets."));
        }
        return List.copyOf(result);
    }
}
