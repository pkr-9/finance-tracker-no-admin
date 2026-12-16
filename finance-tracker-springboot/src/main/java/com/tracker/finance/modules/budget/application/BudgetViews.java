package com.tracker.finance.modules.budget.application;
import com.tracker.finance.modules.budget.domain.*;
import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.UUID;
public final class BudgetViews {
    private BudgetViews() {}
    public record CreateBudget(@NotNull UUID categoryId,@NotNull String month,@NotNull @Schema(type="string") Money limit,@Schema(type="integer",minimum="1",maximum="100",defaultValue="80") ThresholdPercent alertThresholdPercent) {}
    public record UpdateBudget(@Schema(type="string") Money limit,@Schema(type="integer",minimum="1",maximum="100") ThresholdPercent alertThresholdPercent,Boolean alertsEnabled) {}
    @Schema(name="BudgetProgress") public record Progress(UUID id,UUID categoryId,String categoryName,boolean categoryArchived,String month,
        @Schema(type="string") Money limit,@Schema(type="string") Money spent,@Schema(type="string") Money remaining,
        @Schema(type="string",nullable=true,description="Exact decimal percentage rounded to two places; null for a zero limit.") String percentUsed,
        BudgetMath.State state,boolean alertsEnabled,int alertThresholdPercent,long version) {}
}
