package com.tracker.finance.modules.notification.application;

import java.time.*;
import java.util.*;

public interface NoticeStore {
    record Recipient(UUID id, long securityVersion, String email) {}
    record Notice(UUID id,long sequence,UUID user,long securityVersion,UUID workspace,Long membershipVersion,
                  String type,UUID reference,long version,boolean inApp,boolean emailEligible,Instant createdAt,Instant expiresAt,Instant readAt) {}
    Optional<Recipient> lockRecipient(UUID user);
    void insert(Notice notice);
    Optional<Notice> find(UUID user,UUID notice);
    List<Notice> page(UUID user,long before,boolean unread,int limit,Instant now);
    void read(UUID user,UUID notice,Instant now);
}
