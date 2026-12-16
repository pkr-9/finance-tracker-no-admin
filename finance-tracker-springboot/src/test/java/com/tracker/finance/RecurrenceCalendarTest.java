package com.tracker.finance;
import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar;
import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar.*;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class RecurrenceCalendarTest {
    Schedule schedule(Frequency f,int interval,String start,String end,Integer day){return new Schedule(f,interval,LocalDate.parse(start),end==null?null:LocalDate.parse(end),day,"Asia/Kolkata");}
    @Test void monthlyClampingNeverDriftsAndIntervalsRemainAnchored(){
        var s=schedule(Frequency.MONTHLY,1,"2024-01-31",null,31);
        assertThat(RecurrenceCalendar.next(s,LocalDate.of(2024,2,1))).isEqualTo("2024-02-29");
        assertThat(RecurrenceCalendar.next(s,LocalDate.of(2024,3,1))).isEqualTo("2024-03-31");
        assertThat(RecurrenceCalendar.next(s,LocalDate.of(2025,2,1))).isEqualTo("2025-02-28");
        var two=schedule(Frequency.MONTHLY,2,"2024-01-20",null,1);
        assertThat(RecurrenceCalendar.next(two,LocalDate.of(2024,1,1))).isEqualTo("2024-03-01");
        assertThat(RecurrenceCalendar.next(two,LocalDate.of(2024,3,2))).isEqualTo("2024-05-01");
    }
    @Test void annualLeapDatesAndCalendarCenturyBoundariesAreStable(){
        var s=schedule(Frequency.YEARLY,1,"2024-02-29",null,null);
        assertThat(RecurrenceCalendar.next(s,LocalDate.of(2025,1,1))).isEqualTo("2025-02-28");
        assertThat(RecurrenceCalendar.next(s,LocalDate.of(2028,1,1))).isEqualTo("2028-02-29");
        var century=schedule(Frequency.YEARLY,4,"2096-02-29",null,null);
        assertThat(RecurrenceCalendar.next(century,LocalDate.of(2100,1,1))).isEqualTo("2100-02-28");
        assertThat(RecurrenceCalendar.next(century,LocalDate.of(2100,3,1))).isEqualTo("2104-02-29");
    }
    @Test void dailyWeeklyAndEndBoundariesDoNotDependOnDurationOrDst(){
        var daily=schedule(Frequency.DAILY,2,"2024-03-09","2024-03-13",null);
        assertThat(RecurrenceCalendar.next(daily,LocalDate.of(2024,3,10))).isEqualTo("2024-03-11");
        assertThat(RecurrenceCalendar.next(daily,LocalDate.of(2024,3,13))).isEqualTo("2024-03-13");
        assertThat(RecurrenceCalendar.next(daily,LocalDate.of(2024,3,14))).isNull();
        var weekly=schedule(Frequency.WEEKLY,2,"2024-03-10",null,null);
        assertThat(RecurrenceCalendar.next(weekly,LocalDate.of(2024,3,11))).isEqualTo("2024-03-24");
        Instant at=Instant.parse("2024-03-10T04:30:00Z");
        assertThat(LocalDate.ofInstant(at,ZoneId.of("America/New_York"))).isEqualTo("2024-03-09");
        assertThat(LocalDate.ofInstant(at,ZoneId.of("Asia/Kolkata"))).isEqualTo("2024-03-10");
    }
    @Test void allSupportedIntervalsStayMonotonicAndBounded(){
        for(Frequency f:Frequency.values())for(int interval=1;interval<=12;interval++){
            var s=schedule(f,interval,"2023-01-31","2035-12-31",f==Frequency.MONTHLY?31:null);
            LocalDate previous=LocalDate.of(2023,1,1);
            for(int i=0;i<100;i++){LocalDate next=RecurrenceCalendar.next(s,previous);if(next==null)break;
                assertThat(next).isAfterOrEqualTo(previous).isAfterOrEqualTo(s.startDate()).isBeforeOrEqualTo(s.endDate());
                assertThat(RecurrenceCalendar.next(s,next)).isEqualTo(next);previous=next.plusDays(1);
            }
        }
    }
    @Test void invalidSchedulesAndLastSupportedYearAreHandled(){
        for(int n:new int[]{0,13})assertThatThrownBy(()->schedule(Frequency.DAILY,n,"2024-01-01",null,null)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->schedule(Frequency.WEEKLY,1,"2024-01-01",null,1)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->schedule(Frequency.MONTHLY,1,"2024-01-01",null,32)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->schedule(Frequency.DAILY,1,"2024-02-01","2024-01-01",null)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->new Schedule(Frequency.DAILY,1,LocalDate.now(),null,null,"not-a-zone")).isInstanceOf(PlatformException.class);
        assertThat(RecurrenceCalendar.next(schedule(Frequency.YEARLY,1,"9999-01-01",null,null),LocalDate.of(9999,1,2))).isNull();
        assertThat(RecurrenceCalendar.next(schedule(Frequency.MONTHLY,12,"9999-01-01",null,null),LocalDate.of(9999,1,2))).isNull();
        assertThat(RecurrenceCalendar.plusDays(LocalDate.of(9999,12,20),90)).isEqualTo("9999-12-31");
        assertThat(RecurrenceCalendar.plusDays(LocalDate.of(2024,2,28),1)).isEqualTo("2024-02-29");
    }
}
