package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;

import com.tracker.finance.shared.identifiers.Identifiers;
import java.time.*;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcRateLimiter implements RateLimiter {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final byte[] key;
    public JdbcRateLimiter(JdbcTemplate jdbc, Clock clock, byte[] key) {
        if (key.length < 32) throw new IllegalArgumentException("HMAC key must be at least 32 bytes");
        this.jdbc = jdbc; this.clock = clock; this.key = key.clone();
    }
    public Decision acquire(String action, String subject, int limit, Duration window) {
        Identifiers.symbol(action);
        if (subject == null || subject.length() > 1000 || limit < 1 || window.toSeconds() < 1 || window.toDays() > 1)
            throw new IllegalArgumentException("Invalid rate policy");
        long seconds = window.toSeconds(), now = clock.instant().getEpochSecond(), start = Math.floorDiv(now, seconds) * seconds;
        var rows = jdbc.queryForList("""
                insert into rate_limit_windows(scope_digest,action,window_start,count,expires_at) values (?,?,?,1,?)
                on conflict(scope_digest,action,window_start) do update set count=rate_limit_windows.count+1
                where rate_limit_windows.count<? returning count
                """, digest(action, subject), action, java.sql.Timestamp.from(Instant.ofEpochSecond(start)), java.sql.Timestamp.from(Instant.ofEpochSecond(start + seconds)), limit);
        return new Decision(!rows.isEmpty(), Math.max(1, start + seconds - now));
    }
    private String digest(String action, String subject) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("rate\n" + action + "\n" + subject).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    public int expire(int batch) {
        if (batch < 1 || batch > 1000) throw new IllegalArgumentException("Batch must be 1..1000");
        return jdbc.update("delete from rate_limit_windows where ctid in (select ctid from rate_limit_windows where expires_at<? limit ?)", java.sql.Timestamp.from(clock.instant()), batch);
    }
}
