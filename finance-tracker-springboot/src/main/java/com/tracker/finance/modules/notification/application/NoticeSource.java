package com.tracker.finance.modules.notification.application;

import java.time.Instant;
import java.util.*;

/** A producer resolves only its own current state. No financial text belongs in a notice. */
public interface NoticeSource {
    record Event(UUID reference, long version, UUID workspace, UUID recipient, UUID actor,
                 Instant happenedAt, String title, String path) {}
    Set<String> types();
    Optional<Event> resolve(String type, UUID reference);
    default boolean permits(Event event, UUID recipient) { return event.recipient() == null || event.recipient().equals(recipient); }
}
