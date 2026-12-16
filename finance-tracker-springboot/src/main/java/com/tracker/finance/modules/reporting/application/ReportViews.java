package com.tracker.finance.modules.reporting.application;
import com.tracker.finance.modules.ledger.application.LedgerReportRead.*;
import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;
public final class ReportViews {
    private ReportViews() {}
    public record ReportScope(UUID workspaceId,String name,String kind,String timezone,String currency,LocalDate from,LocalDate to,UUID accountId) {}
    public record DrillDown(UUID workspaceId,LocalDate from,LocalDate to,UUID accountId,UUID categoryId,Measure reportMeasure) {}
    public record Metric(@Schema(type="string",nullable=true) Money amount,boolean available,String definition,DrillDown drillDown) {}
    public record AccountPosition(UUID id,String name,String type,boolean archived,@Schema(type="string") Money startingPosition,@Schema(type="string") Money position,@Schema(type="string") Money owedAmount,LocalDate asOf) {}
    public enum SectionGroup { EXPECTED,OUTSTANDING,HOUSEHOLD_SHARES }
    public enum Availability { AVAILABLE,NOT_AVAILABLE,EXCLUDED_BY_ACCOUNT_FILTER }
    public record ProjectionItem(String label,@Schema(type="string") Money amount,String definition) {}
    public record ContributionSource(String id,List<ProjectionItem> items,boolean complete,@Schema(nullable=true) String coverageNote) {}
    public record Supplement(SectionGroup group,Availability status,List<ContributionSource> sources) {}
    public record SummaryReport(ReportScope scope,Metric income,Metric cashInflow,Metric cashOutflow,Metric consumption,
        Metric reimbursementRecovery,Metric capitalPurchases,Metric taxPayments,Metric reimbursableCosts,Metric periodSurplus,
        Metric netCashChange,Metric openingMovements,Metric adjustments,Metric transfers,
        @Schema(type="string") Money startingPosition,@Schema(type="string") Money closingPosition,List<AccountPosition> accountPositions,
        Supplement expected,Supplement outstanding,Supplement householdConsumption,List<String> exclusions,Instant generatedAt) {}
    public record CategoryRow(UUID categoryId,String name,boolean archived,Metric income,Metric consumption) {}
    public record CategoryReport(ReportScope scope,List<CategoryRow> items,Instant generatedAt) {}
    public record TrendRow(LocalDate start,LocalDate from,LocalDate to,Metric income,Metric consumption,Metric periodSurplus,Metric cashInflow,Metric cashOutflow,Metric netCashChange) {}
    public record TrendReport(ReportScope scope,Bucket bucket,List<TrendRow> items,Instant generatedAt) {}
    public record OverviewReport(LocalDate from,LocalDate to,List<SummaryReport> areas,Supplement householdConsumption,Instant generatedAt) {}
}
