package com.tracker.finance.modules.dataexchange.application;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class ExportViews {
    private ExportViews() {}
    public enum Kind { TRANSACTIONS, HOUSEHOLD, FREELANCE, ACCOUNT }
    @Schema(name="ExportFilters")
    public record Filters(@NotBlank String from, @NotBlank String to, UUID accountId, UUID categoryId,
                          @Size(max=24) String type, @Size(max=100) String q, UUID participantId, UUID clientId,
                          @Size(max=10) String source, @Size(max=32) String reportMeasure) {}
    @Schema(name="CreateExport")
    public record Create(@NotNull Kind kind, @NotNull @Valid Filters filters) {}
    @Schema(name="CreateAccountExport")
    public record Account(@AssertTrue boolean acknowledgedSharedScope) {}
    @Schema(name="ExportScope")
    public record Scope(UUID workspaceId, String kind, String name, long membershipVersion) {}
    @Schema(name="ExportView")
    public record View(UUID id, Kind kind, String status, List<Scope> scopes, Instant requestedAt,
                       Instant snapshotAt, Instant expiresAt, Integer byteCount, String errorCode) {}
    public record Download(byte[] bytes, String contentType, String filename) {}
}
