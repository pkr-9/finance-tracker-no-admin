package com.tracker.finance.modules.notification.application;

import com.tracker.finance.modules.notification.domain.NotificationSettings;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public final class NotificationPreferences {
    private NotificationPreferences() {}

    @Schema(name="NotificationPreferences")
    public record View(boolean inAppOptional, boolean emailDigest,
            @Schema(example="09:00", pattern="[0-9]{2}:[0-9]{2}") String digestLocalTime,
            @Schema(example="Asia/Kolkata") String timezone,
            @Schema(accessMode=Schema.AccessMode.READ_ONLY, description="Always true; optional preferences cannot disable security or recovery mail") boolean essentialSecurityMessages,
            long version) {
        public static View of(NotificationSettings settings, long version) {
            return new View(settings.inAppOptional(), settings.emailDigest(), settings.digestLocalTime(), settings.timezone(), true, version);
        }
    }

    @Schema(name="UpdateNotificationPreferences")
    public record Patch(Boolean inAppOptional, Boolean emailDigest,
            @Size(max=5) @Schema(example="09:00", pattern="[0-9]{2}:[0-9]{2}") String digestLocalTime,
            @Size(max=64) @Schema(example="Asia/Kolkata") String timezone) {
        public boolean empty() {
            return inAppOptional == null && emailDigest == null && digestLocalTime == null && timezone == null;
        }
        public NotificationSettings apply(NotificationSettings current) {
            return new NotificationSettings(inAppOptional == null ? current.inAppOptional() : inAppOptional,
                    emailDigest == null ? current.emailDigest() : emailDigest,
                    digestLocalTime == null ? current.digestLocalTime() : digestLocalTime,
                    timezone == null ? current.timezone() : timezone);
        }
    }
}
