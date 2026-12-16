package com.tracker.finance.modules.household.application;

import com.tracker.finance.modules.household.domain.HouseholdMath.Method;
import com.tracker.finance.modules.ledger.application.SharedFinancialDetails.*;
import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class HouseholdViews {
    private HouseholdViews() {}
    public record PayerInput(@Schema(nullable=true) UUID participantId, @Schema(nullable=true) UUID sharedAccountId, @NotNull @Schema(type="string") Money amount) {}
    public record ShareInput(@NotNull UUID participantId, @Schema(type="string",nullable=true) Money amount, @Schema(nullable=true) String percent) {}
    public record Split(@NotNull Method method, @NotEmpty @Size(max=20) List<@NotNull @Valid ShareInput> shares) {}
    public record SharedExpenseInput(@NotBlank String date, @NotNull @Schema(type="string") Money amount,
        @NotBlank @Size(max=200) String title, @Schema(nullable=true) @Size(max=2000) String notes, @NotNull UUID categoryId,
        @NotEmpty @Size(max=30) List<@NotNull @Valid PayerInput> payers, @NotNull @Valid Split split, @Size(max=500) String reason) {}
    public record HouseholdTemplate(@NotNull @Schema(type="string") Money amount, @NotBlank @Size(max=200) String title,
        @Schema(nullable=true) @Size(max=2000) String notes, @NotNull UUID categoryId, @NotEmpty @Size(max=30) List<@NotNull @Valid PayerInput> payers,
        @NotNull @Valid Split split) {}
    public record Preview(@Schema(type="string") Money amount, List<Payer> payers, List<Share> shares,
                          List<Obligation> obligations, String roundingPolicy, String sharingDisclosure) {}
    public record Contribution(@NotNull UUID participantId, @NotNull UUID sharedAccountId, @NotBlank String date,
        @NotNull @Schema(type="string") Money amount, @Schema(nullable=true) @Size(max=2000) String notes) {}
    public record Allowance(@NotNull UUID fromAccountId, @NotNull UUID dependentId, @NotBlank String date,
        @NotNull @Schema(type="string") Money amount, UUID toTrackedAccountId, UUID categoryId, @Schema(nullable=true) @Size(max=2000) String notes) {}
    public record NewPayment(@NotNull UUID accountId, @NotBlank String date, @NotNull @Schema(type="string") Money amount,
                             @Size(min=1,max=200) String title) {}
    public record LinkFunding(UUID payerRowId, @NotNull UUID privateWorkspaceId, UUID existingEventId, @Valid NewPayment newPayment) {}
    public record FundingLink(UUID id, UUID householdEventId, UUID privateWorkspaceId, UUID privateEventId,
                              String privateAccountDisplay, @Schema(type="string") Money amount, long version) {}
    public record MyFunding(List<FundingLink> items) {}
    public record Balance(UUID participantId, String displayName, boolean active, @Schema(type="string") Money amount) {}
    public record Balances(List<Balance> participants, boolean settlementsAvailable, Instant generatedAt) {}
}
