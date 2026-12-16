package com.tracker.finance.modules.recurring.domain;

import com.tracker.finance.shared.errors.PlatformException;
import java.time.*;
import java.time.temporal.ChronoUnit;

/** Calendar arithmetic anchored to the original date, never to a previously clamped occurrence. */
public final class RecurrenceCalendar {
    private RecurrenceCalendar() {}
    public static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);
    public enum Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }
    public record Schedule(Frequency frequency, int interval, LocalDate startDate, LocalDate endDate,
                           Integer dayOfMonth, String timezone) {
        public Schedule {
            if (frequency == null || interval < 1 || interval > 12 || startDate == null
                || startDate.getYear() < 1 || startDate.getYear() > 9999
                || endDate != null && (endDate.isBefore(startDate) || endDate.getYear() > 9999)
                || frequency != Frequency.MONTHLY && dayOfMonth != null
                || dayOfMonth != null && (dayOfMonth < 1 || dayOfMonth > 31))
                throw PlatformException.invalid("INVALID_SCHEDULE");
            try { if (!ZoneId.getAvailableZoneIds().contains(timezone)) throw new DateTimeException("Use an IANA timezone"); ZoneId.of(timezone); } catch (DateTimeException | NullPointerException ex) {
                throw PlatformException.invalid("INVALID_TIMEZONE");
            }
        }
    }
    public static LocalDate plusDays(LocalDate day, int count) {
        return day.isAfter(LAST_DAY.minusDays(count)) ? LAST_DAY : day.plusDays(count);
    }
    private static long ceiling(long value, long step) { return (value + step - 1) / step; }
    public static LocalDate next(Schedule schedule, LocalDate from) {
        LocalDate floor = from.isBefore(schedule.startDate()) ? schedule.startDate() : from;
        if (floor.isAfter(LAST_DAY) || schedule.endDate() != null && floor.isAfter(schedule.endDate())) return null;
        LocalDate start = schedule.startDate(), candidate;
        try {
            candidate = switch (schedule.frequency()) {
                case DAILY, WEEKLY -> {
                    long step = schedule.interval() * (schedule.frequency() == Frequency.WEEKLY ? 7L : 1L);
                    yield start.plusDays(ceiling(ChronoUnit.DAYS.between(start, floor), step) * step);
                }
                case MONTHLY -> {
                    YearMonth anchor = YearMonth.from(start), month = YearMonth.from(floor);
                    long step = ceiling(ChronoUnit.MONTHS.between(anchor, month), schedule.interval()) * schedule.interval();
                    month = anchor.plusMonths(step);
                    int day = schedule.dayOfMonth() == null ? start.getDayOfMonth() : schedule.dayOfMonth();
                    LocalDate value = month.atDay(Math.min(day, month.lengthOfMonth()));
                    if (value.isBefore(floor)) { month = month.plusMonths(schedule.interval()); value = month.atDay(Math.min(day, month.lengthOfMonth())); }
                    yield value;
                }
                case YEARLY -> {
                    long year = start.getYear() + ceiling(floor.getYear() - start.getYear(), schedule.interval()) * schedule.interval();
                    YearMonth month = YearMonth.of(Math.toIntExact(year), start.getMonth());
                    LocalDate value = month.atDay(Math.min(start.getDayOfMonth(), month.lengthOfMonth()));
                    if (value.isBefore(floor)) { month = month.plusYears(schedule.interval()); value = month.atDay(Math.min(start.getDayOfMonth(), month.lengthOfMonth())); }
                    yield value;
                }
            };
        } catch (DateTimeException | ArithmeticException ex) { return null; }
        return candidate.isAfter(LAST_DAY) || schedule.endDate() != null && candidate.isAfter(schedule.endDate()) ? null : candidate;
    }
}
