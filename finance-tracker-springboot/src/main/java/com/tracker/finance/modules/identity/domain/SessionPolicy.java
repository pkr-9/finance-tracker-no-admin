package com.tracker.finance.modules.identity.domain;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.Instant;
/** Pure boundary decisions; JDBC ownership lookup and locking remain in ActorContext's adapter. */
public final class SessionPolicy {
    private SessionPolicy() {}
    public static void requireLive(long identityVersion,long sessionVersion,Instant absolute,Instant activity,Instant now) {
        if(identityVersion!=sessionVersion || !absolute.isAfter(now) || !activity.plusSeconds(1800).isAfter(now))
            throw new PlatformException(401,"AUTHENTICATION_REQUIRED","Sign in to continue.");
    }
    public static void requireVerified(boolean verified) {
        if(!verified) throw new PlatformException(403,"EMAIL_VERIFICATION_REQUIRED","Verify your email before using financial features.");
    }
    public static void requireRecent(Instant at,Instant now) {
        if(at==null || !at.plusSeconds(300).isAfter(now)) throw new PlatformException(403,"REAUTHENTICATION_REQUIRED","Confirm your password to continue.");
    }
}
