package com.tracker.finance.modules.recurring.application;
import com.tracker.finance.modules.ledger.application.FinancialReferencePolicy;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public final class RecurringReferences implements FinancialReferencePolicy {
    private final RecurringStore store;public RecurringReferences(RecurringStore store){this.store=store;}
    public List<Blocker> blockers(UUID workspace,UUID event,Action action){
        CommandExecutor.requireTransaction();
        if(action==Action.REFUND||!store.linked(workspace,event))return List.of();
        return List.of(new Blocker("RECURRING_OUTCOME_LINKED","Reset the outcome on the Recurring page before correcting or voiding this transaction. Its cash will be preserved."));
    }
}
