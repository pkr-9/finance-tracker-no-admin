package com.tracker.finance.modules.household.application;
import com.tracker.finance.modules.ledger.application.FinancialReferencePolicy;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public final class HouseholdReferences implements FinancialReferencePolicy {
    private final HouseholdStore store;
    public HouseholdReferences(HouseholdStore store) { this.store=store; }
    public List<Blocker> blockers(UUID w,UUID event,Action action) {
        CommandExecutor.requireTransaction();
        if(store.linkedPrivate(w,event))return List.of(new Blocker("PRIVATE_FUNDING_LINKED","Unlink your funding on the household entry before changing this private movement. Cash will be preserved."));
        var saved=store.event(w,event);
        if(Set.of("SETTLEMENT","SETTLEMENT_REVERSAL").contains(saved.kind()))
            return List.of(new Blocker("SETTLEMENT_DECISION_REQUIRED","Use the settlement record. A reversal requires both parties."));
        if(saved.kind().equals("HOUSEHOLD_REFUND")&&action==Action.HOUSEHOLD_VOID&&store.hasLaterRefund(w,event))
            return List.of(new Blocker("LATER_REFUNDS_EXIST","Void later shared refunds first, so each recorded allocation delta can be reversed exactly."));
        if(Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND","CONTRIBUTION","ALLOWANCE_TRANSFER").contains(saved.kind())&&Set.of(Action.CORRECT,Action.VOID).contains(action))
            return List.of(new Blocker("SHARED_ACTION_REQUIRED","Use the household entry to review its allocations and record a correction or refund."));
        return List.of();
    }
}
