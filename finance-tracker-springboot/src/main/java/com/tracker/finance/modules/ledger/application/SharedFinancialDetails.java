package com.tracker.finance.modules.ledger.application;

import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/** Shared-only revision projection. Private bridges must never enter this contract. */
public interface SharedFinancialDetails {
    record Payer(UUID id, @Schema(nullable=true) UUID participantId, @Schema(nullable=true) UUID sharedAccountId,
                 String displayName, @Schema(type="string") Money amount, @Schema(nullable=true) UUID originalPayerRowId) {}
    record Share(UUID participantId, String displayName, UUID responsibleAdultId, String responsibleAdultName,
                 @Schema(type="string") Money amount, @Schema(nullable=true) String percent) {}
    record Obligation(UUID participantId, String displayName, @Schema(type="string") Money amount) {}
    record Allocation(String kind, @Schema(nullable=true) String method, List<Payer> payers, List<Share> shares, List<Obligation> obligations,
                      @Schema(nullable=true) UUID originalEventId, @Schema(nullable=true) UUID contributorId,
                      @Schema(nullable=true) UUID dependentId, Map<UUID,Money> refundedPayers, Map<UUID,Money> refundedShares) {}
    record PayerReturn(@NotNull UUID originalPayerRowId, @NotNull @Schema(type="string") Money amount) {}
    record ShareReduction(@NotNull UUID participantId, @NotNull @Schema(type="string") Money amount) {}
    record RefundAllocation(@NotEmpty @Size(max=30) List<@NotNull @Valid PayerReturn> payerReturns,
                            @NotEmpty @Size(max=20) List<@NotNull @Valid ShareReduction> shareReductions) {}
    Allocation revision(UUID workspaceId, UUID eventId, UUID revisionId);
    void requireParticipant(UUID workspaceId, UUID participantId);
}
