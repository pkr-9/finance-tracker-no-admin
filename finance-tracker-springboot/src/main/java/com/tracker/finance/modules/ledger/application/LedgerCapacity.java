package com.tracker.finance.modules.ledger.application;
import java.time.Instant;
import java.util.UUID;
public interface LedgerCapacity {
    /** Caller transaction; use the durable import UUID. Repeating the same reservation is safe. */
    void reserve(UUID workspaceId, UUID reservationId, int count, Instant expiresAt);
    void release(UUID workspaceId, UUID reservationId);
}
