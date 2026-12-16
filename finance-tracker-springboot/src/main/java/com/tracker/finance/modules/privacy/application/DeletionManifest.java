package com.tracker.finance.modules.privacy.application;
import java.time.Instant;
import java.util.*;
/** Independent encrypted suppression evidence, never stored in the application database backup. */
public interface DeletionManifest {
    record Entry(UUID subject,UUID request,String kind,Instant requestedAt,Instant readableUntil,Instant purgeDueAt,Instant completedAt){}
    Entry record(Entry entry);
    List<Entry> entries();
    void expire(Instant now);
}
