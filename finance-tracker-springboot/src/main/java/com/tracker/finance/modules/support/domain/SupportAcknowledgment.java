package com.tracker.finance.modules.support.domain;
import java.time.*;
public final class SupportAcknowledgment {
    private SupportAcknowledgment(){}
    public static Instant target(Instant submitted){
        var at=submitted.atZone(ZoneId.of("Asia/Kolkata"));int days=0;
        while(days<2){at=at.plusDays(1);if(at.getDayOfWeek()!=DayOfWeek.SATURDAY&&at.getDayOfWeek()!=DayOfWeek.SUNDAY)days++;}
        return at.toInstant();
    }
}
