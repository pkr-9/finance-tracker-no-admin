package com.tracker.finance.modules.platform.application;
import java.time.Instant;
import java.util.UUID;
/** Implementations are restartable and bounded; report incomplete work so M18 can checkpoint/retry. */
public interface RetentionContributor {
    String module();
    int expireBefore(Instant cutoff, int batchSize);
    boolean purgePrivateData(UUID userId, int batchSize);
}
