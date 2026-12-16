package com.tracker.finance.modules.freelance.application;
import com.tracker.finance.modules.ledger.application.FinancialReferencePolicy;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public final class FreelanceReferences implements FinancialReferencePolicy {
    private final FreelanceStore store;
    public FreelanceReferences(FreelanceStore store){this.store=store;}
    public List<Blocker> blockers(UUID workspace,UUID event,Action action){
        if(!store.allocated(workspace,event))return List.of();
        return List.of(new Blocker("RECEIPT_ALLOCATED","Replace the receipt allocations before changing this financial entry."));
    }
}
