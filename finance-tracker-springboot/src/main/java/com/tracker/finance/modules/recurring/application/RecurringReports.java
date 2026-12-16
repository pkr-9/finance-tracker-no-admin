package com.tracker.finance.modules.recurring.application;
import com.tracker.finance.modules.reporting.application.*;
import com.tracker.finance.modules.reporting.application.ReportViews.*;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public final class RecurringReports implements ReportContribution {
    private final RecurringStore store;private final WorkspaceAccess access;private final Clock clock;
    public RecurringReports(RecurringStore store,WorkspaceAccess access,Clock clock){this.store=store;this.access=access;this.clock=clock;}
    public String id(){return "RECURRING";}
    public SectionGroup group(){return SectionGroup.EXPECTED;}
    private RecurringStore.Expected amounts(Context context){CommandExecutor.requireTransaction();var scope=context.scope();access.requireMember(scope.workspaceId());return store.expected(scope.workspaceId(),scope.from(),scope.to(),scope.accountId(),clock.instant());}
    public List<ProjectionItem> read(Context context){var value=amounts(context);String coverage=value.complete()?"":" Partial total: generation is pending or the range exceeds the prepared horizon.";return List.of(
        new ProjectionItem("Expected income",value.income(),"Unrecorded scheduled receipts in this range; excludes paused rules and actual income."+coverage),
        new ProjectionItem("Expected expenses",value.expense(),"Unrecorded scheduled payments in this range; excludes paused rules and actual spending."+coverage));}
    public boolean complete(Context context){return amounts(context).complete();}
    public String coverageNote(Context context){return "Plans are generated through the next 90 days. If marked partial, generation is pending or the selected range extends beyond that horizon. Review the Recurring page; these amounts never change actual balances or budgets.";}
}
