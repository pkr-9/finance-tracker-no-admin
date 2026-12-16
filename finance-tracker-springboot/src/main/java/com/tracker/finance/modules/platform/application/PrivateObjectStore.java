package com.tracker.finance.modules.platform.application;
import java.time.Duration;
import java.util.UUID;
public interface PrivateObjectStore {
    enum Purpose { IMPORT, EXPORT }
    /** Caller supplies an authorized immutable owner, never a request body's asserted owner. */
    UUID put(UUID owner, Purpose purpose, byte[] plaintext, Duration lifetime);
    byte[] read(UUID authorizedOwner, Purpose purpose, UUID objectId);
    void delete(UUID authorizedOwner, Purpose purpose, UUID objectId);
    int expire(int batch);
}
