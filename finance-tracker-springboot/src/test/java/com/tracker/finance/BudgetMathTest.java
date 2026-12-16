package com.tracker.finance;
import com.tracker.finance.modules.budget.domain.*;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.errors.PlatformException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class BudgetMathTest {
    Money m(String value){return Money.parse(value);}
    @Test void exactReachedExceededAndRefundProgress(){
        assertThat(BudgetMath.progress(m("1000"),m("800")).state()).isEqualTo(BudgetMath.State.BELOW);
        assertThat(BudgetMath.progress(m("1000"),m("1000")).state()).isEqualTo(BudgetMath.State.REACHED);
        var over=BudgetMath.progress(m("1000"),m("1000.01"));assertThat(over.state()).isEqualTo(BudgetMath.State.EXCEEDED);assertThat(over.remaining()).isEqualTo(m("-0.01"));
        var refund=BudgetMath.progress(m("1000"),m("-250"));assertThat(refund.remaining()).isEqualTo(m("1250"));assertThat(refund.percentUsed()).isEqualTo("-25.00");
        assertThat(BudgetMath.progress(m("3"),m("1")).percentUsed()).isEqualTo("33.33");
    }
    @Test void zeroLimitNeverDividesAndDoesNotAlertWithoutPositiveSpending(){
        assertThat(BudgetMath.progress(m("0"),m("0")).state()).isEqualTo(BudgetMath.State.REACHED);assertThat(BudgetMath.progress(m("0"),m("0.01")).percentUsed()).isNull();
        assertThat(BudgetMath.progress(m("0"),m("-1")).state()).isEqualTo(BudgetMath.State.BELOW);
        assertThat(BudgetMath.eligible(m("0"),m("0"),80,true)).isFalse();assertThat(BudgetMath.eligible(m("0"),m("1"),80,true)).isTrue();
        assertThat(BudgetMath.eligible(m("100"),m("100"),80,false)).isFalse();
    }
    @Test void crossingUsesExactComparisonNotRoundedDisplayedPercent(){
        assertThat(BudgetMath.eligible(m("1000"),m("799.99"),80,true)).isFalse();assertThat(BudgetMath.eligible(m("1000"),m("800"),80,true)).isTrue();
        assertThat(BudgetMath.eligible(m("0.03"),m("0.02"),67,true)).isFalse();
        assertThat(BudgetMath.progress(m("0.01"),m("99999999999999999.99")).percentUsed()).isEqualTo("999999999999999999900.00");
        for(int i=1;i<=100;i++){
            new ThresholdPercent(i);BigDecimal limit=new BigDecimal("123.45"),spent=limit.multiply(BigDecimal.valueOf(i)).divide(BigDecimal.valueOf(100),2,java.math.RoundingMode.UP);
            assertThat(BudgetMath.eligible(new Money(limit),new Money(spent),i,true)).isTrue();
        }
        for(int invalid:new int[]{0,-1,101})assertThatThrownBy(()->new ThresholdPercent(invalid)).isInstanceOf(PlatformException.class);
    }
}
