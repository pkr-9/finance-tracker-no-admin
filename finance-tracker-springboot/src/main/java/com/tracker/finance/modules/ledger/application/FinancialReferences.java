package com.tracker.finance.modules.ledger.application;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.shared.errors.PlatformException;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
@Component
public final class FinancialReferences {
    private final ObjectProvider<FinancialReferencePolicy> policies;
    public FinancialReferences(ObjectProvider<FinancialReferencePolicy> policies){this.policies=policies;}
    public List<FinancialReferencePolicy.Blocker> blockers(UUID w,UUID event,FinancialReferencePolicy.Action action){
        CommandExecutor.requireTransaction();return policies.orderedStream().flatMap(p->p.blockers(w,event,action).stream()).distinct().toList();
    }
    public void requireClear(UUID w,UUID event,FinancialReferencePolicy.Action action){
        if(!blockers(w,event,action).isEmpty())throw new PlatformException(409,"LINKED_RECORDS_REQUIRE_REVIEW","Review the linked records before changing this transaction.");
    }
}
