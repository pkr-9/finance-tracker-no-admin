package com.tracker.finance.modules.budget.domain;
import com.tracker.finance.shared.money.Money;
import java.math.*;
public final class BudgetMath {
    private BudgetMath() {}
    public enum State { BELOW,REACHED,EXCEEDED }
    public record Progress(Money remaining,String percentUsed,State state) {}
    public static Progress progress(Money limit,Money spent){
        int comparison=spent.value().compareTo(limit.value());
        String percent=limit.value().signum()==0?null:spent.value().multiply(BigDecimal.valueOf(100)).divide(limit.value(),2,RoundingMode.HALF_UP).toPlainString();
        return new Progress(limit.plus(spent.negate()),percent,comparison<0?State.BELOW:comparison==0?State.REACHED:State.EXCEEDED);
    }
    public static boolean eligible(Money limit,Money spent,int threshold,boolean enabled){
        if(!enabled)return false;
        if(limit.value().signum()==0)return spent.value().signum()>0;
        return spent.value().multiply(BigDecimal.valueOf(100)).compareTo(limit.value().multiply(BigDecimal.valueOf(threshold)))>=0;
    }
}
