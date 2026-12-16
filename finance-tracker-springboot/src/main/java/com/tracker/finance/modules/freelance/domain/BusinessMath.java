package com.tracker.finance.modules.freelance.domain;

import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.math.RoundingMode;
import java.time.LocalDate;

public final class BusinessMath {
    private BusinessMath() {}
    public static Money percent(Money value) {
        value.input(true,false);
        if(value.value().compareTo(new java.math.BigDecimal("100"))>0)
            throw PlatformException.invalid("INVALID_BUSINESS_SHARE");
        return value;
    }
    public static Money share(Money amount,Money percent) {
        return new Money(amount.value().multiply(percent(percent).value()).movePointLeft(2).setScale(2,RoundingMode.HALF_UP));
    }
    public static LocalDate start(int year) {
        if(year<2000 || year>9998)throw PlatformException.invalid("INVALID_TAX_YEAR");
        return LocalDate.of(year,4,1);
    }
    public static LocalDate end(int year){return start(year).plusYears(1).minusDays(1);}
    public static void inYear(LocalDate day,int year) {
        if(day.isBefore(start(year))||day.isAfter(end(year)))throw PlatformException.invalid("DATE_OUTSIDE_TAX_YEAR");
    }
    public static void range(LocalDate from,LocalDate to) {
        if(from.isAfter(to)||java.time.temporal.ChronoUnit.DAYS.between(from,to)>365)throw PlatformException.invalid("INVALID_DATE_RANGE");
    }
}
