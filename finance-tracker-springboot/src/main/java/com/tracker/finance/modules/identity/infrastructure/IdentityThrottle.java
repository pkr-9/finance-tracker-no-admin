package com.tracker.finance.modules.identity.infrastructure;

import com.tracker.finance.config.SecretFiles;
import com.tracker.finance.modules.platform.application.RateLimiter;
import com.tracker.finance.shared.errors.PlatformException;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public final class IdentityThrottle {
    private final JdbcTemplate jdbc;
    private final ObjectProvider<RateLimiter> rates;
    private final Clock clock;
    private final Environment env;
    private final TransactionTemplate tx;
    public IdentityThrottle(JdbcTemplate jdbc,ObjectProvider<RateLimiter> rates,Clock clock,Environment env,PlatformTransactionManager manager) {
        this.jdbc=jdbc; this.rates=rates; this.clock=clock; this.env=env;
        tx=new TransactionTemplate(manager); tx.setPropagationBehavior(3); // REQUIRES_NEW: rejected attempts must persist.
    }
    public String digest(String value) {
        try {
            byte[] key=SecretFiles.key(env.getRequiredProperty("app.hmac-key-file"));
            Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key,"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("identity-login\n"+value).getBytes(StandardCharsets.UTF_8)));
        } catch(java.security.GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    public void check(String action,String subject,int maximum,Duration window,HttpServletResponse response) {
        if(rates.getIfAvailable()==null) throw PlatformException.unavailable("IDENTITY_UNAVAILABLE");
        var result=rates.getObject().acquire(action,subject,maximum,window);
        if(!result.allowed()) reject(result.retryAfterSeconds(),response);
    }
    public boolean deliveryAllowed(String email) { return rates.getObject().acquire("IDENTITY_DELIVERY",email,1,Duration.ofMinutes(1)).allowed(); }
    public String reserveLogin(String identifier,HttpServletResponse response) {
        String digest=digest(identifier); Instant now=clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Long wait=tx.execute(s->{
            jdbc.update("insert into identity_login_attempts values (?,0,?,?) on conflict do nothing",digest,stamp(now.plusSeconds(900)),stamp(now));
            var row=jdbc.queryForMap("select * from identity_login_attempts where digest=? for update",digest);
            Instant expiry=((java.sql.Timestamp)row.get("expires_at")).toInstant();
            int attempts=((Number)row.get("attempts")).intValue();
            Instant next=((java.sql.Timestamp)row.get("next_allowed_at")).toInstant();
            if(!expiry.isAfter(now)) { attempts=0; expiry=now.plusSeconds(900); next=now; }
            if(attempts>=5) return Math.max(1,Duration.between(now,expiry).toSeconds());
            if(next.isAfter(now)) return Math.max(1,Duration.between(now,next).toSeconds()+1);
            jdbc.update("update identity_login_attempts set attempts=?,expires_at=?,next_allowed_at=? where digest=?",attempts+1,stamp(expiry),stamp(now.plusSeconds(1L<<attempts)),digest);
            return 0L;
        });
        if(wait!=null&&wait>0) reject(wait,response);
        return digest;
    }
    public void success(String digest) { tx.executeWithoutResult(s->jdbc.update("delete from identity_login_attempts where digest=?",digest)); }
    private void reject(long wait,HttpServletResponse response) {
        response.setHeader("Retry-After",Long.toString(wait));
        throw new PlatformException(429,"RATE_LIMITED","Too many attempts. Wait before trying again.");
    }
    private static java.sql.Timestamp stamp(Instant value) { return java.sql.Timestamp.from(value); }
}
