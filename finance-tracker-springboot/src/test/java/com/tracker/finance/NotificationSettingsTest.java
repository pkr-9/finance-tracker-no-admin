package com.tracker.finance;

import com.tracker.finance.modules.notification.domain.NotificationSettings;
import com.tracker.finance.shared.errors.PlatformException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

class NotificationSettingsTest {
    @ParameterizedTest @NullAndEmptySource
    @ValueSource(strings={"9:00", "24:00", "12:60", "09:00:00", " 09:00", "09:00 ", "０９:００", "09:0a"})
    void rejectsAmbiguousOrInvalidLocalTimes(String time) {
        assertThatThrownBy(() -> new NotificationSettings(true, false, time, "Asia/Kolkata"))
                .isInstanceOfSatisfying(PlatformException.class, ex -> assertThat(ex.code()).isEqualTo("INVALID_DIGEST_TIME"));
    }
    @ParameterizedTest @NullAndEmptySource
    @ValueSource(strings={"+05:30", "GMT+05:30", "IST", "Mars/Olympus", " Asia/Kolkata", "asia/kolkata"})
    void requiresAnExplicitIanaZone(String zone) {
        assertThatThrownBy(() -> new NotificationSettings(true, false, "09:00", zone))
                .isInstanceOfSatisfying(PlatformException.class, ex -> assertThat(ex.code()).isEqualTo("INVALID_TIMEZONE"));
    }
    @Test void acceptsMinutePrecisionAndZonesWithDaylightSavingRules() {
        assertThat(new NotificationSettings(false, true, "00:00", "America/New_York").digestLocalTime()).isEqualTo("00:00");
        assertThat(new NotificationSettings(true, false, "23:59", "Asia/Kolkata").timezone()).isEqualTo("Asia/Kolkata");
    }
}
