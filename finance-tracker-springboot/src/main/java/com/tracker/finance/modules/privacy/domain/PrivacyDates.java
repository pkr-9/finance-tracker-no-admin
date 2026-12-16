package com.tracker.finance.modules.privacy.domain;
import java.time.*;
public final class PrivacyDates {
    private PrivacyDates(){}
    public static Instant purgeDue(Instant requested){return requested.plus(Duration.ofDays(30));}
    public static Instant backupExpiry(Instant created){return created.plus(Duration.ofDays(35));}
    public static boolean manifestExpired(Instant completed,Instant now){return completed!=null&&!completed.plus(Duration.ofDays(42)).isAfter(now);}
    public static Instant inactiveSince(Instant now){return now.atZone(ZoneOffset.UTC).minusMonths(24).toInstant();}
}
