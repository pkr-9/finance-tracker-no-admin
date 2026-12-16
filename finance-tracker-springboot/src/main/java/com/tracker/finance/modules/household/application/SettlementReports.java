package com.tracker.finance.modules.household.application;

import com.tracker.finance.modules.reporting.application.ReportContribution;
import com.tracker.finance.modules.reporting.application.ReportViews.*;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public final class SettlementReports implements ReportContribution {
    private final SettlementStore settlements;
    private final HouseholdStore households;
    private final WorkspaceAccess access;
    public SettlementReports(SettlementStore settlements,HouseholdStore households,WorkspaceAccess access) {
        this.settlements=settlements; this.households=households; this.access=access;
    }
    public String id() { return "HOUSEHOLD_OBLIGATIONS"; }
    public SectionGroup group() { return SectionGroup.OUTSTANDING; }
    public String coverageNote(Context context) {
        if ("FREELANCE".equals(context.scope().kind())) return "Household obligations are shown in personal and household reports.";
        if (context.scope().accountId()!=null) return "Choose the whole area to see household obligations. A payment account alone does not identify who owes whom.";
        return null;
    }
    public List<ProjectionItem> read(Context context) {
        var scope=context.scope();
        if(scope.accountId()!=null || "FREELANCE".equals(scope.kind())) return List.of();
        List<UUID> areas="HOUSEHOLD".equals(scope.kind())?List.of(scope.workspaceId()):households.memberHouseholds(context.actorId());
        var result=new ArrayList<ProjectionItem>();
        for(UUID w:areas) {
            access.requireMember(w); var me=households.ownParticipant(w,context.actorId());
            result.add(new ProjectionItem(households.workspaceName(w),settlements.balanceThrough(w,me.id(),scope.to()),
                "Your household balance through "+scope.to()+". Positive means owed to you. Includes confirmed payments and reversals."));
        }
        return List.copyOf(result);
    }
}
