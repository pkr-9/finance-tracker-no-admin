package com.tracker.finance.modules.ledger.application;
import com.tracker.finance.shared.money.Money;
import java.time.YearMonth;
import java.util.*;
/** Authorized, bounded ledger projections for monthly category budgets. Caller owns the transaction. */
public interface LedgerBudgetRead {
    record Category(UUID id,String name,boolean expense,boolean archived) {}
    List<Category> categories(UUID workspaceId);
    Map<UUID,Money> consumption(UUID workspaceId,YearMonth month);
}
