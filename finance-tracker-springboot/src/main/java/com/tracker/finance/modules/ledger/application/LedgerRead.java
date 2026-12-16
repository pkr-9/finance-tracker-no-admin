package com.tracker.finance.modules.ledger.application;
import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import java.util.UUID;
public interface LedgerRead {
    /** Requires caller transaction; authorization is always checked. Includes exact historical reversals. */
    Money position(UUID workspaceId, UUID accountId, LocalDate asOf);
}
