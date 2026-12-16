package com.tracker.finance.modules.notification.domain;
import java.time.*;
public final class DigestSchedule {
    private DigestSchedule() {}
    public static Instant slot(LocalDate day,NotificationSettings settings) {
        // Java moves a gap forward and selects the earlier overlap offset; a date has one slot.
        return day.atTime(LocalTime.parse(settings.digestLocalTime())).atZone(ZoneId.of(settings.timezone())).toInstant();
    }
    public static boolean eligible(Instant now,Instant lastReserved) {
        return lastReserved==null||!now.isBefore(lastReserved.plus(Duration.ofHours(24)));
    }
}
