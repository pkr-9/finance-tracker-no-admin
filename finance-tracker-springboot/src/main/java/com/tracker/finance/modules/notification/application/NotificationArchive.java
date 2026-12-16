package com.tracker.finance.modules.notification.application;

import java.time.Instant;
import java.util.*;

/** Requester-only data; source references are deliberately absent. */
public interface NotificationArchive {
    record Item(UUID id,String type,Instant createdAt,Instant expiresAt,Instant readAt,String path) {}
    List<Item> retained(UUID user);
}
