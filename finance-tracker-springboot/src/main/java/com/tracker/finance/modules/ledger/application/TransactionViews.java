package com.tracker.finance.modules.ledger.application;
import com.fasterxml.jackson.annotation.*;
import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import jakarta.validation.Valid;
import java.time.*;
import java.util.*;
public final class TransactionViews {
    private TransactionViews() {}
    public enum BasicKind { INCOME,EXPENSE }
    public record CreateTransaction(@NotNull BasicKind type,@NotNull UUID accountId,@NotNull UUID categoryId,
        @NotBlank String date,@NotNull @Schema(type="string") Money amount,@NotBlank @Size(max=200) String title,@Size(max=2000) String notes) {}
    public static final class UpdateTransaction {
        public BasicKind type; public UUID accountId; public UUID categoryId; public String date;
        @Schema(type="string") public Money amount;
        @Size(min=1,max=200) public String title;
        @NotBlank @Size(max=500) public String reason;
        private String notes; private boolean notesPresent;
        @JsonSetter public void setNotes(String value){notes=value;notesPresent=true;}
        @Size(max=2000) public String getNotes(){return notes;}
        @JsonIgnore public boolean notesPresent(){return notesPresent;}
    }
    public record Reason(@NotBlank @Size(max=500) String reason) {}
    public record Refund(@NotBlank String date,@NotNull @Schema(type="string") Money amount,UUID accountId,@Size(max=2000) String notes,
                         @NotBlank @Size(max=500) String reason,@Valid SharedFinancialDetails.RefundAllocation householdRefund) {}
    public record Transfer(@NotNull UUID fromAccountId,@NotNull UUID toAccountId,@NotBlank String date,@NotNull @Schema(type="string") Money amount,@Size(max=2000) String notes) {}
    public static final class UpdateTransfer {
        public UUID fromAccountId; public UUID toAccountId; public String date;
        @Schema(type="string") public Money amount;
        @NotBlank @Size(max=500) public String reason;
        private String notes; private boolean notesPresent;
        @JsonSetter public void setNotes(String value){notes=value;notesPresent=true;}
        @Size(max=2000) public String getNotes(){return notes;}
        @JsonIgnore public boolean notesPresent(){return notesPresent;}
    }
    public record OwnedTransfer(@NotNull UUID fromWorkspaceId,@NotNull UUID fromAccountId,@NotNull UUID toWorkspaceId,@NotNull UUID toAccountId,
                                @NotBlank String date,@NotNull @Schema(type="string") Money amount,@Size(max=2000) String notes) {}
    public static final class UpdateOwnedTransfer {
        public String date; @Schema(type="string") public Money amount;
        @NotBlank @Size(max=500) public String reason;
        private String notes;private boolean notesPresent;
        @JsonSetter public void setNotes(String value){notes=value;notesPresent=true;}
        @Size(max=2000) public String getNotes(){return notes;}
        @JsonIgnore public boolean notesPresent(){return notesPresent;}
    }
    public record Statement(@NotBlank String statementDate,@NotNull @Schema(type="string") Money statementBalance) {}
    public record Reconcile(@NotBlank String statementDate,@NotNull @Schema(type="string") Money statementBalance,@NotBlank @Size(max=500) String reason) {}
    public record Display(UUID id,String name) {}
    public record PostingView(UUID accountId,String accountName,@Schema(type="string") Money signedAmount,LocalDate effectiveDate,boolean reversal) {}
    public record EffectView(UUID categoryId,String categoryName,String effectType,@Schema(type="string") Money signedAmount,LocalDate effectiveDate,boolean reversal) {}
    public record LinkView(String type,UUID eventId) {}
    public record Summary(UUID id,String type,String status,LocalDate date,String title,@Schema(type="string") Money amount,String currency,
                          Display category,List<Display> accounts,String source,long version,@Schema(type="string",nullable=true) Money reportContribution) {}
    @Schema(name="FinancialTransaction")
    public record Detail(UUID id,UUID workspaceId,String type,String status,LocalDate date,String title,@Schema(type="string") Money amount,String currency,
        String notes,String source,long version,Instant createdAt,Instant updatedAt,String createdByDisplay,
        List<PostingView> postings,List<EffectView> reportEffects,List<LinkView> linkedResources,List<String> availableActions,
        List<FinancialReferencePolicy.Blocker> blockers,@Schema(type="string") Money refundableAmount,UUID operationGroupId,@Schema(nullable=true) SharedFinancialDetails.Allocation shared,
        @Schema(nullable=true) UUID importId,@Schema(nullable=true) Integer importRowNumber) {}
    public record TransactionPage(List<Summary> items,String nextCursor,LocalDate from,LocalDate to) {}
    public record Revision(UUID id,long version,String type,LocalDate date,String title,String notes,@Schema(type="string") Money amount,
                           String reason,Instant recordedAt,String actorDisplay,List<PostingView> postings,List<EffectView> reportEffects,@Schema(nullable=true) SharedFinancialDetails.Allocation shared) {}
    public record History(List<Revision> items,String nextCursor) {}
    public record VoidPreview(boolean allowed,List<FinancialReferencePolicy.Blocker> blockers,List<String> affectedReports,long version) {}
    public record TransferGroup(UUID id,long version,String status,Detail from,Detail to) {}
    public record ReconciliationPreview(@Schema(type="string") Money calculatedBalance,@Schema(type="string") Money difference,long accountVersion) {}
    public record Reconciliation(UUID id,UUID accountId,LocalDate statementDate,@Schema(type="string") Money statementBalance,
        @Schema(type="string") Money calculatedBalance,@Schema(type="string") Money difference,UUID adjustmentEventId,String reason,long accountVersion) {}
}
