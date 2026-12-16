package com.tracker.finance;
import com.tracker.finance.modules.freelance.domain.InvoiceAmounts;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class InvoiceAmountsTest {
    private static final LocalDate TODAY=LocalDate.of(2024,2,29);
    private static Money m(String value){return Money.parse(value);}
    @Test void distinguishesCashWithholdingAndDatedNoncash(){
        assertThat(InvoiceAmounts.allocation(m("9000"),m("1000"),"2024-02-29","TDS",TODAY)).isEqualTo(m("10000"));
        assertThat(InvoiceAmounts.allocation(m("0"),m("500"),"2024-02-01",null,TODAY)).isEqualTo(m("500"));
        for(String ref:new String[]{null," "})assertThat(InvoiceAmounts.allocation(m("0.01"),m("0"),null,ref,TODAY)).isEqualTo(m("0.01"));
        assertThatThrownBy(()->InvoiceAmounts.allocation(m("0"),m("0"),null,null,TODAY)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->InvoiceAmounts.allocation(m("1"),m("1"),null,null,TODAY)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->InvoiceAmounts.allocation(m("1"),m("1"),"2024-03-01",null,TODAY)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->InvoiceAmounts.allocation(m("1"),m("0"),"2024-02-29",null,TODAY)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->InvoiceAmounts.allocation(m("1"),m("0"),null,"ref",TODAY)).isInstanceOf(PlatformException.class);
    }
    @Test void replacementAndAdjustmentLimitsAreExactToThePaise(){
        InvoiceAmounts.requireCash(m("100.01"),m("100.01"));
        assertThatThrownBy(()->InvoiceAmounts.requireCash(m("100.02"),m("100.01"))).isInstanceOf(PlatformException.class);
        InvoiceAmounts.requireOutstanding(m("10.01"),m("0.01"),m("10"));
        assertThatThrownBy(()->InvoiceAmounts.requireOutstanding(m("10.02"),m("0.01"),m("10"))).isInstanceOf(PlatformException.class);
        InvoiceAmounts.requireAdjustment(m("100"),m("-10"),m("10"),m("-10"));
        assertThatThrownBy(()->InvoiceAmounts.requireAdjustment(m("100"),m("-10"),m("10"),m("-10.01"))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->InvoiceAmounts.requireAdjustment(m("100"),m("0"),m("100"),m("-100"))).isInstanceOf(PlatformException.class);
    }
}
