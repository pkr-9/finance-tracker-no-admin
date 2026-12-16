package com.tracker.finance.modules.support.application;
import java.time.Instant;
import java.util.*;
public interface SupportStore {
    record Archive(UUID id,String category,String message,String contactEmail,UUID requestId,String state,Instant createdAt,Instant acknowledgedAt,Instant resolvedAt) {}
    void create(UUID id,UUID user,SupportViews.Create input,Instant now);
    List<Archive> archive(UUID user);
}
