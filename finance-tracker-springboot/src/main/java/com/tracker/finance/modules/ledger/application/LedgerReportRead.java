package com.tracker.finance.modules.ledger.application;
import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import java.util.*;

/** Actuals only. Caller owns the transaction; implementations reauthorize workspace/account.
 * The V8 contribution view is also consumed by scoped transaction drill-downs and future exports. */
public interface LedgerReportRead {
    enum Measure { INCOME,CONSUMPTION,PERIOD_SURPLUS,CASH_INFLOW,CASH_OUTFLOW,NET_CASH_CHANGE,
        OPENING_MOVEMENT,ADJUSTMENT_MOVEMENT,TRANSFER_MOVEMENT,REIMBURSEMENT_RECOVERY,CAPITAL_COST,TAX_PAYMENT,REIMBURSABLE_COST }
    enum Bucket { DAY,MONTH }
    record Range(UUID workspaceId,LocalDate from,LocalDate to,UUID accountId) {}
    record Position(UUID id,String name,String type,boolean archived,Money startingPosition,Money position,Money owedAmount) {}
    record Totals(Map<Measure,Money> amounts,List<Position> positions) {}
    record CategoryTotal(UUID categoryId,String name,boolean archived,Money income,Money consumption) {}
    record TrendTotal(LocalDate start,Money income,Money consumption,Money cashInflow,Money cashOutflow,Money netCashChange) {}
    Totals summary(Range range);
    List<CategoryTotal> categories(Range range);
    List<TrendTotal> trends(Range range,Bucket bucket);
}
