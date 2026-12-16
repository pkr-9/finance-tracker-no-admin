package com.tracker.finance.modules.platform.application;
import java.time.Duration;
public interface RateLimiter {
    record Decision(boolean allowed, long retryAfterSeconds) {}
    Decision acquire(String action, String subject, int limit, Duration window);
    int expire(int batch);
}
