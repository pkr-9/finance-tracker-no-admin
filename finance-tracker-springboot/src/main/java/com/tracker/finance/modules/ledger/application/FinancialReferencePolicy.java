package com.tracker.finance.modules.ledger.application;
import java.util.List;
import java.util.UUID;
/** Owning modules register checks inside the authorized, locked business transaction.
 * Import provenance alone is not a financial dependency. Never expose private bridge identifiers. */
public interface FinancialReferencePolicy {
    enum Action { CORRECT, VOID, REFUND, HOUSEHOLD_CORRECT, HOUSEHOLD_LINK, HOUSEHOLD_VOID }
    record Blocker(String code,String guidance) {}
    List<Blocker> blockers(UUID workspaceId,UUID eventId,Action action);
}
