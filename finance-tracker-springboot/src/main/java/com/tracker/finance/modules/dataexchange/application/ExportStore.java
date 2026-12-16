package com.tracker.finance.modules.dataexchange.application;

import static com.tracker.finance.modules.dataexchange.application.ExportViews.*;
import java.time.Instant;
import java.util.*;

public interface ExportStore {
    record Job(UUID id, UUID requester, Kind kind, UUID workspace, Filters filters, List<Scope> scopes,
               long securityVersion, String state, UUID object, Instant snapshotAt, Integer byteCount,
               String digest, String errorCode, Instant createdAt, Instant expiresAt) {}
    List<Scope> scopes(UUID requester, UUID workspace);
    /** Nonlocking reads for a consistent read-only snapshot; check again after it closes. */
    void requireScope(Job job);
    void validateFilters(UUID workspace, Filters filters);
    void create(Job job);
    Optional<Job> find(UUID id);
    void running(UUID id);
    void ready(UUID id, UUID object, Instant snapshot, int bytes, String digest);
    void failed(UUID id, String code);
}
