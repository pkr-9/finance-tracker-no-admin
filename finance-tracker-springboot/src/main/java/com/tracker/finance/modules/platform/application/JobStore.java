package com.tracker.finance.modules.platform.application;
import java.util.*;
public interface JobStore {
    enum Weight { LIGHT, HEAVY }
    record Lease(UUID id, UUID token, UUID payloadReference, int attempt) {}
    record Diagnostic(UUID id, String type, int attempts, String errorCode) {}
    void enqueue(String type, Weight weight, UUID businessKey, UUID reference);
    int dispatchOutbox(Map<String, Weight> registeredTypes);
    Optional<Lease> claim(String type);
    boolean renew(Lease lease);
    void requireOwned(Lease lease);
    boolean complete(Lease lease);
    boolean fail(Lease lease, boolean retryable, String safeCode);
    List<Diagnostic> failures(int limit);
}
