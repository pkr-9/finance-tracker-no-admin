package com.tracker.finance.modules.ledger.application;
import java.time.YearMonth;
import java.util.*;
/** Runs after all original/reversal rows of a complete ledger operation, inside its transaction.
 * Failure must roll back the entire financial command. Never perform external delivery here. */
public interface LedgerConsumptionObserver {
    record Period(UUID workspaceId,YearMonth month) {}
    void changed(Set<Period> periods);
}
