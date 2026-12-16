package com.tracker.finance.modules.dataexchange.application;

import com.tracker.finance.modules.dataexchange.domain.CsvMapping;
import com.tracker.finance.modules.household.application.HouseholdViews.SharedExpenseInput;
import com.tracker.finance.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class ImportViews {
    private ImportViews() {}
    public enum State { UPLOADING,UPLOADED,VALIDATING,REVIEW_REQUIRED,READY,COMMITTING,COMPLETED,PARTIAL,FAILED,CANCELLED,EXPIRED,UNDOING }
    public enum Decision { REVIEW,IMPORT,SKIP,LINK }
    @Schema(name="ImportMapping") public record Mapping(@NotNull CsvMapping columns,UUID incomeCategoryId,UUID expenseCategoryId) {}
    @Schema(name="ImportInput")
    public record Input(String date,String type,@Schema(type="string",nullable=true) Money amount,@Size(max=200) String title,
        UUID categoryId,UUID transferAccountId,@Valid SharedExpenseInput household) {}
    @Schema(name="ImportCandidate") public record Candidate(UUID eventId,long version,String type,LocalDate date,@Schema(type="string") Money amount,UUID accountId,String reason) {}
    @Schema(name="ImportRow")
    public record Row(int rowNumber,List<String> cells,Input values,String fingerprint,List<String> errors,List<Candidate> candidates,
        Decision decision,UUID existingEventId,Long existingVersion,String outcome,UUID eventId,String undoOutcome,String outcomeCode) {}
    @Schema(name="ImportRowDecision") public record RowDecision(@Min(1) @Max(2000) int rowNumber,@NotNull Decision decision,UUID existingEventId,Long existingVersion,@Valid Input overrides,Boolean clearTransfer,Boolean clearHousehold) {}
    @Schema(name="ImportDecisions") public record Decisions(@NotEmpty @Size(max=100) List<@NotNull @Valid RowDecision> rows) {}
    @Schema(name="ImportCounts") public record Counts(@com.fasterxml.jackson.annotation.JsonProperty("import") @Min(0) @Max(2000) int imports,@Min(0) @Max(2000) int skip,@Min(0) @Max(2000) int link) {}
    @Schema(name="ImportCommit") public record Commit(@NotNull @Valid Counts acknowledgedCounts) {}
    @Schema(name="ImportUndo") public record Undo(@NotEmpty @Size(max=100) List<@NotNull UUID> eventIds,@NotBlank @Size(max=500) String reason) {}
    @Schema(name="ImportUndoItem") public record UndoItem(UUID eventId,int rowNumber,boolean eligible,List<String> blockers,String outcome) {}
    @Schema(name="ImportUndoPreview") public record UndoPreview(List<UndoItem> items,long version,String nextCursor) {}
    @Schema(name="ImportView")
    public record View(UUID id,UUID workspaceId,UUID accountId,State status,int totalRows,int validRows,int needsReviewRows,int skippedRows,
        int linkedRows,int importedRows,int failedRows,int processedRows,int cancelledRows,int toImport,int toSkip,int toLink,
        Instant expiresAt,boolean previewExpired,boolean duplicateFile,List<String> headers,CsvMapping.Delimiter delimiter,Mapping mapping,List<String> errors,long version) {}
    @Schema(name="ImportPage") public record Page(List<View> items,String nextCursor) {}
    @Schema(name="ImportRows") public record Rows(List<Row> items,String nextCursor,boolean previewExpired) {}
}
