package com.tracker.finance.modules.household.application;

import com.tracker.finance.shared.money.Money;
import com.tracker.finance.modules.workspace.application.FinancialExitPolicy.Blocker;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class SettlementViews {
    private SettlementViews() {}
    public enum State { PROPOSED, CONFIRMED, DISPUTED, CANCELLED, REVERSED }
    public enum Decision { CONFIRM, DISPUTE }
    @Schema(name="HouseholdProposal")
    public record Proposal(@NotNull UUID fromParticipantId, @NotNull UUID toParticipantId, @NotBlank String date,
                           @NotNull @Schema(type="string") Money amount, @Schema(nullable=true) @Size(max=500) String note) {}
    @Schema(name="HouseholdReason")
    public record Reason(@NotBlank @Size(max=500) String reason) {}
    @Schema(name="HouseholdReversalDecision")
    public record ReversalDecision(@NotNull Decision decision, @Schema(nullable=true) @Size(max=500) String reason) {}
    public record Settlement(UUID id, UUID fromParticipantId, String fromName, UUID toParticipantId, String toName,
                             UUID proposerId, LocalDate date, @Schema(type="string") Money amount, @Schema(nullable=true) String note,
                             State status, @Schema(nullable=true) UUID decidedBy, @Schema(nullable=true) UUID eventId, long version) {
        public boolean party(UUID id) { return fromParticipantId.equals(id) || toParticipantId.equals(id); }
    }
    @Schema(name="HouseholdReversal")
    public record Reversal(UUID id, UUID settlementId, UUID requestedBy, String reason, State status, @Schema(nullable=true) UUID decidedBy, long version) {}
    @Schema(name="HouseholdDetail")
    public record Detail(Settlement settlement, @Schema(nullable=true) Reversal latestReversal, List<String> availableActions) {}
    @Schema(name="HouseholdSettlementPage")
    public record SettlementPage(List<Settlement> items, @Schema(nullable=true) String nextCursor) {}
    @Schema(name="HouseholdHistoryEntry")
    public record HistoryEntry(UUID id, Instant recordedAt, String actor, String action, UUID subjectId,  @Schema(nullable=true) String description, @Schema(nullable=true) String reason) {}
    @Schema(name="HouseholdHistoryPage")
    public record HistoryPage(List<HistoryEntry> items, @Schema(nullable=true) String nextCursor) {}
    @Schema(name="HouseholdStatementRow")
    public record StatementRow(UUID id, LocalDate date, String kind, long revision,
                               @Schema(type="string") Money shareChange, @Schema(type="string") Money balanceChange) {}
    @Schema(name="HouseholdStatement")
    public record Statement(UUID participantId, long membershipVersion, @Schema(type="string") Money balance,
                            List<Blocker> blockers, List<StatementRow> items, @Schema(nullable=true) String nextCursor) {}
}
