package com.tracker.finance.modules.freelance.application;

import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class FreelanceViews {
    private FreelanceViews() {}
    public enum Status { DRAFT, OPEN, PART_PAID, PAID, VOIDED }
    public record ClientInput(@NotBlank @Size(max=100) String name, @Email @Size(max=254) String email, @Size(max=2000) String notes) {}
    public static final class ClientEdit {
        @Size(max=100) public String name;
        @Email @Size(max=254) public String email;
        @Size(max=2000) public String notes;
        public Boolean archived;
        private boolean emailChanged,notesChanged;
        public void setEmail(String value){email=value;emailChanged=true;}
        public void setNotes(String value){notes=value;notesChanged=true;}
        public boolean changesEmail(){return emailChanged;}
        public boolean changesNotes(){return notesChanged;}
    }
    public record Client(UUID id,String name,@Schema(nullable=true) String email,@Schema(nullable=true) String notes,boolean archived,long version) {}
    public record ClientPage(List<Client> items,@Schema(nullable=true) String nextCursor) {}
    public record InvoiceInput(@NotNull UUID clientId,@NotBlank @Size(max=100) String reference,@NotBlank String issuedDate,@NotBlank String dueDate,
        @NotNull @Schema(type="string") Money total,@Size(max=2000) String notes,boolean draft) {}
    public static final class InvoiceEdit {
        @Size(max=100) public String reference;
        public String dueDate;
        @Size(max=2000) public String notes;
        public Boolean draft;
        @NotBlank @Size(max=500) public String reason;
        private boolean notesChanged;
        public void setNotes(String value){notes=value;notesChanged=true;}
        public boolean changesNotes(){return notesChanged;}
    }
    public record InvoiceAdjustment(@NotBlank String date,@NotNull @Schema(type="string") Money amount,@NotBlank @Size(max=500) String reason) {}
    public record InvoiceReason(@NotBlank @Size(max=500) String reason) {}
    public record Invoice(UUID id,UUID clientId,String clientName,String reference,LocalDate issuedDate,LocalDate dueDate,
        @Schema(type="string") Money total,@Schema(type="string") Money adjustmentTotal,@Schema(type="string") Money cashAllocated,
        @Schema(type="string") Money withholdingAllocated,@Schema(type="string") Money outstanding,Status status,boolean overdue,
        @Schema(nullable=true) String notes,long version) {}
    public record InvoicePage(List<Invoice> items,@Schema(nullable=true) String nextCursor) {}
    public record InvoiceChange(long version,String action,LocalDate date,@Schema(type="string") Money amount,@Schema(nullable=true) String reason,Instant recordedAt,@Schema(nullable=true) UUID receiptEventId) {}
    @Schema(name="InvoiceAllocationInput")
    public record Allocation(@NotNull UUID invoiceId,@NotNull @Schema(type="string") Money cashAmount,@NotNull @Schema(type="string") Money withholdingAmount,
        @Schema(nullable=true) String withholdingDate,@Size(max=100) @Schema(nullable=true) String reference) {}
    public record InvoicePayment(UUID eventId,LocalDate date,Allocation allocation) {}
    public record InvoiceDetail(Invoice invoice,List<InvoiceChange> changes,List<InvoicePayment> payments,@Schema(nullable=true) Long beforeChange,@Schema(nullable=true) String nextPaymentCursor) {}
    public record ClaimAllocation(@NotNull UUID claimId,@NotNull @Schema(type="string") Money cashAmount) {}
    public record NewReceipt(@NotNull UUID accountId,@NotBlank String date,@NotNull @Schema(type="string") Money cashAmount,
        @NotBlank @Size(max=200) String title,@Size(max=2000) String notes) {}
    public record ReceiptInput(UUID existingEventId,@Valid NewReceipt newReceipt,@NotNull @Size(max=100) List<@NotNull @Valid Allocation> invoiceAllocations,
        @Size(max=100) List<@NotNull @Valid ClaimAllocation> reimbursementAllocations) {}
    public record AllocationEdit(@NotNull @Size(max=100) List<@NotNull @Valid Allocation> invoiceAllocations,
        @Size(max=100) List<@NotNull @Valid ClaimAllocation> reimbursementAllocations,@NotBlank @Size(max=500) String reason) {}
    public record Receipt(UUID eventId,LocalDate date,String title,@Schema(type="string") Money cashAmount,@Schema(type="string") Money allocatedCash,
        @Schema(type="string") Money withholding,@Schema(type="string") Money advance,String status,long version) {}
    public record AllocationRevision(long version,Instant recordedAt,@Schema(nullable=true) String reason,List<Allocation> allocations,List<ClaimAllocation> reimbursementAllocations) {
        public AllocationRevision(long version,Instant recordedAt,String reason,List<Allocation> allocations){this(version,recordedAt,reason,allocations,List.of());}
    }
    public record ReceiptDetail(Receipt receipt,List<AllocationRevision> history,@Schema(nullable=true) Long beforeRevision) {}
    public record ReceiptPage(List<Receipt> items,@Schema(nullable=true) String nextCursor) {}
}
