package com.tracker.finance.modules.freelance.domain;

import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.LocalDate;

public final class InvoiceAmounts {
    private InvoiceAmounts() {}
    public static Money allocation(Money cash,Money withheld,String date,String reference,LocalDate today){
        Money sum=cash.input(true,false).plus(withheld.input(true,false));
        if(sum.value().signum()==0)throw PlatformException.invalid("EMPTY_ALLOCATION");
        boolean hasWithholding=withheld.value().signum()>0;
        if(hasWithholding!=(date!=null) || date!=null && FinancialDates.day(date).isAfter(today))
            throw PlatformException.invalid("INVALID_WITHHOLDING_DATE");
        if(!hasWithholding && reference!=null && !reference.isBlank())throw PlatformException.invalid("WITHHOLDING_REFERENCE_WITHOUT_AMOUNT");
        return sum;
    }
    public static void requireCash(Money allocated,Money received){
        if(allocated.value().compareTo(received.value())>0)
            throw new PlatformException(409,"RECEIPT_CASH_LIMIT","Allocated cash exceeds the cash received.");
    }
    public static void requireOutstanding(Money replacement,Money remaining,Money previous){
        if(replacement.value().compareTo(remaining.plus(previous).value())>0)
            throw new PlatformException(409,"INVOICE_ALLOCATION_LIMIT","The allocation exceeds this invoice's outstanding amount.");
    }
    public static void requireAdjustment(Money original,Money priorAdjustments,Money remaining,Money adjustment){
        adjustment.input(false,true);
        if(original.plus(priorAdjustments).plus(adjustment).value().signum()<=0 || remaining.plus(adjustment).value().signum()<0)
            throw new PlatformException(409,"ADJUSTMENT_LIMIT","The effective total must stay positive and cover all allocations.");
    }
}
