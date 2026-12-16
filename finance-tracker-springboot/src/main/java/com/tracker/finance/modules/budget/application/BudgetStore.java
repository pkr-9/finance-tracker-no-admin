package com.tracker.finance.modules.budget.application;
import com.tracker.finance.shared.money.Money;
import java.time.YearMonth;
import java.util.*;
public interface BudgetStore {
    record Saved(UUID id,UUID workspaceId,UUID categoryId,YearMonth month,Money limit,int threshold,boolean alertsEnabled,Money lastSpent,long version) {}
    List<Saved> list(UUID workspaceId,YearMonth month);
    Saved get(UUID workspaceId,UUID id);
    void insert(Saved value,UUID actor);
    void update(Saved value);
    void delete(UUID workspaceId,UUID id);
    void observed(UUID workspaceId,UUID id,Money spent);
    Optional<UUID> crossing(Saved value,Money spent,String cause);
}
