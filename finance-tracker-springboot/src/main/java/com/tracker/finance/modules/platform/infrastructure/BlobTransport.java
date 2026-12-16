package com.tracker.finance.modules.platform.infrastructure;
/** Ciphertext only. Implementations must enforce size bounds and must never expose public URLs. */
public interface BlobTransport {
    void put(String key, byte[] encrypted);
    byte[] get(String key, int maximumBytes);
    void delete(String key);
}
