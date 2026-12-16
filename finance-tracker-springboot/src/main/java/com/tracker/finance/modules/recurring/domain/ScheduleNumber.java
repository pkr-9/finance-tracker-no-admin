package com.tracker.finance.modules.recurring.domain;
import com.fasterxml.jackson.annotation.*;
import com.tracker.finance.shared.errors.PlatformException;
import tools.jackson.databind.JsonNode;
/** Strict integral JSON for both interval and day-of-month; the schedule applies their distinct bounds. */
public record ScheduleNumber(int value) {
    @JsonCreator public static ScheduleNumber read(JsonNode input) {
        if (input == null || !input.isIntegralNumber() || !input.canConvertToInt()) throw PlatformException.invalid("INVALID_SCHEDULE");
        return new ScheduleNumber(input.intValue());
    }
    @JsonValue public int value() { return value; }
}
