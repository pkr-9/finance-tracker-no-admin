package com.tracker.finance.modules.notification.application;

import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.platform.application.AuditWriter;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.EntityTags;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class NotificationPreferenceService {
    private final ActorContext actors;
    private final NotificationPreferenceStore store;
    private final AuditWriter audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    public NotificationPreferenceService(ActorContext actors, NotificationPreferenceStore store,
            AuditWriter audit, Clock clock, PlatformTransactionManager manager) {
        this.actors = actors;
        this.store = store;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    public NotificationPreferences.View get() {
        return tx.execute(status -> {
            var saved = store.loadOrCreate(actors.requireVerified());
            return NotificationPreferences.View.of(saved.settings(), saved.version());
        });
    }

    public NotificationPreferences.View update(NotificationPreferences.Patch patch, String ifMatch, UUID requestId) {
        long expected = EntityTags.require(ifMatch);
        if (patch.empty()) throw PlatformException.invalid("INVALID_REQUEST");
        return tx.execute(status -> {
            UUID user = actors.requireVerified();
            var saved = store.loadOrCreate(user);
            EntityTags.check(ifMatch, saved.version());
            var settings = patch.apply(saved.settings());
            if (!store.update(user, expected, settings, clock.instant())) {
                throw new PlatformException(412, "STALE_VERSION", "Refresh your preferences before saving.");
            }
            audit.append(user, "NOTIFICATION_PREFERENCES_UPDATED", new ResourceReference("NOTIFICATION_PREFERENCES", user), requestId);
            return NotificationPreferences.View.of(settings, expected + 1);
        });
    }
}
