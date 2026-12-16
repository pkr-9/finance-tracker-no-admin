package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.Duration;
import org.springframework.transaction.support.TransactionSynchronizationManager;
public final class QuotaEmailSender implements EmailSender {
    private final EmailSender delegate;
    private final RateLimiter limiter;
    private final int daily, optional, reserve;
    public QuotaEmailSender(EmailSender delegate, RateLimiter limiter, int daily, int optional) {
        this(delegate,limiter,daily,optional,0);
    }
    public QuotaEmailSender(EmailSender delegate, RateLimiter limiter, int daily, int optional, int reserve) {
        if (daily<1 || daily>10000 || optional<0 || optional>=daily || reserve<0 || reserve>=daily || optional>daily-reserve) throw new IllegalArgumentException("Invalid email quotas");
        this.delegate=delegate; this.limiter=limiter; this.daily=daily; this.optional=optional; this.reserve=reserve;
    }
    @Override public String send(Message message) { return deliver(message,false); }
    @Override public String sendRecovery(Message message) { return deliver(message,true); }
    private String deliver(Message message, boolean recovery) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Send email only after business commit");
        if (!message.essential() && (optional==0 || !limiter.acquire("OPTIONAL_MAIL","application",optional,Duration.ofDays(1)).allowed())) throw PlatformException.unavailable("MAIL_QUOTA");
        // Normal traffic may never consume the last reserved attempts.
        if (!recovery && reserve>0 && !limiter.acquire("NON_RECOVERY_MAIL","application",daily-reserve,Duration.ofDays(1)).allowed()) throw PlatformException.unavailable("MAIL_QUOTA");
        if (!limiter.acquire("ALL_MAIL","application",daily,Duration.ofDays(1)).allowed()) throw PlatformException.unavailable("MAIL_QUOTA");
        // Attempts, including uncertain failures/retries, consume quota. No unsafe refund on timeout.
        return delegate.send(message);
    }
}
