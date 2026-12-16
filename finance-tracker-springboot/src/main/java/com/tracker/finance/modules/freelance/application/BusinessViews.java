package com.tracker.finance.modules.freelance.application;

import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;

public final class BusinessViews {
    private BusinessViews() {}
    public enum Nature { OPERATING, REIMBURSABLE, EQUIPMENT, PERSONAL, TAX }
    public enum TaxReview { POTENTIAL, NOT_DEDUCTIBLE, NEEDS_REVIEW }
    public record ClassificationInput(@NotNull Nature nature,@NotNull @Schema(type="string") Money businessUsePercent,
        @NotNull TaxReview taxReview,UUID clientId,@NotBlank @Size(max=500) String reason) {}
    public record Classification(UUID eventId,Nature nature,@Schema(type="string") Money businessUsePercent,
        TaxReview taxReview,UUID clientId,long version) {}
    public record ClaimInput(@NotNull UUID clientId,@NotNull UUID costEventId,@NotNull @Schema(type="string") Money expectedAmount,@Size(max=2000) String notes) {}
    public record ClaimEdit(@Schema(type="string") Money expectedAmount,@Size(max=2000) String notes,Boolean waived,@NotBlank @Size(max=500) String reason) {}
    public record Claim(UUID id,UUID clientId,String clientName,UUID costEventId,String title,@Schema(type="string") Money expectedAmount,
        @Schema(type="string") Money recovered,@Schema(type="string") Money outstanding,boolean waived,String status,String notes,long version) {}
    public record Claims(List<Claim> items,@Schema(nullable=true) String nextCursor) {}
    public record EquipmentInput(@NotNull UUID purchaseEventId,@NotBlank @Size(max=200) String description,@NotBlank String acquisitionDate,
        @NotNull @Schema(type="string") Money businessUsePercent) {}
    public static final class EquipmentEdit {
        @Size(max=200) public String description;
        @Schema(type="string") public Money businessUsePercent;
        @Schema(nullable=true) public String disposedDate;
        @NotBlank @Size(max=500) public String reason;
        private boolean disposalChanged;
        public void setDisposedDate(String value){disposedDate=value;disposalChanged=true;}
        public boolean changesDisposal(){return disposalChanged;}
        public String description(){return description;}
        public Money businessUsePercent(){return businessUsePercent;}
        public String disposedDate(){return disposedDate;}
        public String reason(){return reason;}
    }
    public record Equipment(UUID id,UUID purchaseEventId,String description,LocalDate acquisitionDate,
        @Schema(type="string") Money purchaseCost,@Schema(type="string") Money businessUsePercent,LocalDate disposedDate,long version) {}
    public record EquipmentPage(List<Equipment> items,@Schema(nullable=true) String nextCursor) {}
    public record TaxEstimate(@NotNull @Schema(type="string") Money estimatedLiability,@Size(max=2000) String notes) {}
    public record NewTaxPayment(@NotNull UUID accountId,@NotBlank String date,@NotNull @Schema(type="string") Money amount,
        @Size(max=200) String title,@Size(max=2000) String notes) {}
    public record TaxPaymentInput(UUID existingEventId,@Valid NewTaxPayment newPayment,@Size(max=100) String reference) {}
    public record TaxPayment(UUID id,UUID eventId,LocalDate date,@Schema(type="string") Money amount,String reference,boolean active,long version) {}
    public record TaxDateInput(@NotBlank String dueDate,@NotNull @Schema(type="string") Money amount,@Size(max=2000) String notes) {}
    public static final class TaxDateEdit {
        public String dueDate;
        @Schema(type="string") public Money amount;
        @Size(max=2000) public String notes;
        @Schema(nullable=true) public UUID completedPaymentId;
        private boolean completionChanged;
        public void setCompletedPaymentId(UUID value){completedPaymentId=value;completionChanged=true;}
        public boolean changesCompletion(){return completionChanged;}
        public String dueDate(){return dueDate;}
        public Money amount(){return amount;}
        public String notes(){return notes;}
        public UUID completedPaymentId(){return completedPaymentId;}
    }
    public record TaxDate(UUID id,LocalDate dueDate,@Schema(type="string") Money amount,String notes,UUID completedPaymentId,long version) {}
    public record TaxPlan(int year,LocalDate yearStart,LocalDate yearEnd,@Schema(type="string",nullable=true) Money estimatedLiability,
        @Schema(type="string") Money recordedWithholding,@Schema(type="string") Money recordedTaxPayments,
        @Schema(type="string",nullable=true) Money remainingPlanningAmount,String notes,@Schema(nullable=true) Long version,List<TaxPayment> payments,
        List<TaxDate> plannedPayments,List<String> assumptions) {}
    public record BusinessChange(String action,long version,String reason,java.time.Instant recordedAt,String details) {}
    public record BusinessHistory(List<BusinessChange> items,@Schema(nullable=true) Long beforeVersion) {}
    public record BusinessMetric(String code,String label,@Schema(type="string") Money amount,String definition,String drillDown) {}
    public record BusinessReport(LocalDate from,LocalDate to,UUID clientId,List<BusinessMetric> metrics,List<String> assumptions) {}
}
