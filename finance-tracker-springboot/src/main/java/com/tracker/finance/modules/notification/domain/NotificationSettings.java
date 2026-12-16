package com.tracker.finance.modules.notification.domain;

import com.tracker.finance.shared.errors.PlatformException;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;

/** Optional channels only. Security and recovery messages cannot be disabled here. */
public record NotificationSettings(boolean inAppOptional, boolean emailDigest, String digestLocalTime, String timezone) {
    public NotificationSettings {
        if (timezone == null || !ZoneId.getAvailableZoneIds().contains(timezone)) {
            throw PlatformException.invalid("INVALID_TIMEZONE");
        }
        try {
            if (digestLocalTime == null || !digestLocalTime.matches("[0-9]{2}:[0-9]{2}")) {
                throw new DateTimeException("Invalid time shape");
            }
            LocalTime.parse(digestLocalTime);
        } catch (DateTimeException ex) {
            throw PlatformException.invalid("INVALID_DIGEST_TIME");
        }
    }
}
