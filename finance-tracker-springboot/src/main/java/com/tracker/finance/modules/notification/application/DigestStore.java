package com.tracker.finance.modules.notification.application;
import java.time.*;
import java.util.*;
public interface DigestStore {
    record Schedule(Instant lastReserved) {}
    record Digest(UUID id,UUID user,long securityVersion,String state,Instant expiresAt) {}
    List<UUID> candidates(Instant now);
    Schedule schedule(UUID user,Instant now);
    void checkAt(UUID user,Instant at);
    List<NoticeStore.Notice> pending(UUID user,Instant now);
    void suppressItem(UUID notice);
    Optional<Digest> find(UUID id);
    List<NoticeStore.Notice> items(UUID id);
    boolean reserve(UUID id,NoticeStore.Recipient recipient,LocalDate day,String timezone,Instant now,List<UUID> notices);
    void attempt(UUID id,int attempt,Instant now);
    void state(UUID id,String state,int attempt,Instant now,String providerReference);
}
