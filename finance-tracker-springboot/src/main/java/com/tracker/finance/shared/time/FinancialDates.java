package com.tracker.finance.shared.time;

import com.tracker.finance.shared.errors.PlatformException;
import java.time.*;

public final class FinancialDates {
    private FinancialDates() {}
    public static LocalDate day(String value) {
        try {
            if (value == null || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeException("shape");
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() == 0) throw new DateTimeException("year");
            return date;
        } catch (DateTimeException ex) { throw PlatformException.invalid("INVALID_DATE"); }
    }
    public static YearMonth month(String value) {
        try {
            if (value == null || !value.matches("[0-9]{4}-[0-9]{2}")) throw new DateTimeException("shape");
            YearMonth month = YearMonth.parse(value);
            if (month.getYear() == 0) throw new DateTimeException("year");
            return month;
        } catch (DateTimeException ex) { throw PlatformException.invalid("INVALID_MONTH"); }
    }
    public static LocalDate today(Clock clock, ZoneId workspaceZone) { return LocalDate.now(clock.withZone(workspaceZone)); }
}
