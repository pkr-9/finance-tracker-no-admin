package com.tracker.finance.modules.budget.application;
import com.tracker.finance.modules.budget.domain.BudgetMath;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.shared.money.Money;
import java.util.*;
import org.springframework.stereotype.Component;
@Component
public final class BudgetThresholds implements LedgerConsumptionObserver {
    private final BudgetStore store;private final LedgerBudgetRead ledger;private final OutboxWriter outbox;
    public BudgetThresholds(BudgetStore store,LedgerBudgetRead ledger,OutboxWriter outbox){this.store=store;this.ledger=ledger;this.outbox=outbox;}
    public void evaluate(BudgetStore.Saved value,boolean previouslyEligible,Money spent,String cause){
        CommandExecutor.requireTransaction();
        if(!previouslyEligible&&eligible(value,spent))store.crossing(value,spent,cause).ifPresent(id->outbox.append("BUDGET_THRESHOLD_CROSSED",value.id(),value.version(),id));
        store.observed(value.workspaceId(),value.id(),spent);
    }
    public static boolean eligible(BudgetStore.Saved value,Money spent){return BudgetMath.eligible(value.limit(),spent,value.threshold(),value.alertsEnabled());}
    @Override public void changed(Set<Period> periods){
        CommandExecutor.requireTransaction();
        for(var period:periods.stream().sorted(Comparator.comparing(Period::workspaceId).thenComparing(Period::month)).toList()){
            // The ledger read reauthorizes before any budget data is read; workspace locks serialize every path.
            var spending=ledger.consumption(period.workspaceId(),period.month());
            for(var budget:store.list(period.workspaceId(),period.month()))evaluate(budget,eligible(budget,budget.lastSpent()),spending.getOrDefault(budget.categoryId(),Money.parse("0")),"LEDGER_CHANGED");
        }
    }
}
