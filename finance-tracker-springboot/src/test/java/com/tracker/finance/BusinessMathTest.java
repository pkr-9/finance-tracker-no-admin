package com.tracker.finance;
import com.tracker.finance.modules.freelance.domain.BusinessMath;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class BusinessMathTest {
    @Test void mixedUseRoundsOnceToTheNearestPaise(){
        assertThat(BusinessMath.share(Money.parse("100.05"),Money.parse("50"))).isEqualTo(Money.parse("50.03"));
        assertThat(BusinessMath.share(Money.parse("0.01"),Money.parse("0"))).isEqualTo(Money.parse("0"));
        assertThat(BusinessMath.percent(Money.parse("100"))).isEqualTo(Money.parse("100"));
        assertThatThrownBy(()->BusinessMath.percent(Money.parse("100.01"))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->BusinessMath.percent(Money.parse("-0.01"))).isInstanceOf(PlatformException.class);
    }
    @Test void planningYearsIncludeLeapDaysAndKeepAprilBoundary(){
        assertThat(BusinessMath.start(2023)).isEqualTo(LocalDate.of(2023,4,1));
        assertThat(BusinessMath.end(2023)).isEqualTo(LocalDate.of(2024,3,31));
        BusinessMath.inYear(LocalDate.of(2024,2,29),2023);
        assertThatThrownBy(()->BusinessMath.inYear(LocalDate.of(2023,3,31),2023)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->BusinessMath.inYear(LocalDate.of(2024,4,1),2023)).isInstanceOf(PlatformException.class);
        for(int year:new int[]{1999,9999})assertThatThrownBy(()->BusinessMath.start(year)).isInstanceOf(PlatformException.class);
    }
}
