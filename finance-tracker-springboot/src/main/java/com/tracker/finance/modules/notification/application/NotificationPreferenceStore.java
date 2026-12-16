package com.tracker.finance.modules.notification.application;

import com.tracker.finance.modules.notification.domain.NotificationSettings;
import java.time.Instant;
import java.util.UUID;
import java.util.Optional;

public interface NotificationPreferenceStore {
    record Saved(NotificationSettings settings, long version) {}
    /** Caller has locked and authorized the identity in the current transaction. */
    Saved loadOrCreate(UUID user);
    Optional<Saved> find(UUID user);
    boolean update(UUID user, long expectedVersion, NotificationSettings settings, Instant changedAt);
}
