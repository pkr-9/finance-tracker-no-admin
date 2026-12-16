package com.tracker.finance.modules.privacy.application;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
public final class PrivacyViews {
    private PrivacyViews(){}
    @io.swagger.v3.oas.annotations.media.Schema(name="AccountDeletionRequest")
    public record Deletion(@NotNull Boolean acknowledgedSharedRetention,@NotNull Boolean acknowledgedBackupRetention,Boolean acknowledgedSoleOwnerClosure,@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String receiptToken){}
    @io.swagger.v3.oas.annotations.media.Schema(name="DeletionStatusRequest")
    public record StatusRequest(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String receiptToken){}
    @io.swagger.v3.oas.annotations.media.Schema(name="WorkspaceClosureRequest")
    public record Closure(@NotBlank @Size(max=500) String reason,@NotNull Boolean acknowledgedRetention){}
    @io.swagger.v3.oas.annotations.media.Schema(name="PrivacyArea")
    public record Area(UUID id,String name,String kind,boolean ownershipTransferRequired,boolean soleAdultClosure){}
    @io.swagger.v3.oas.annotations.media.Schema(name="PrivacyPreview")
    public record Preview(List<Area> areas,int privatePurgeDays,int backupMaximumDays,int receiptRetentionDays){}
    public record DeletionReceipt(UUID requestId,String state,Instant requestedAt,Instant purgeDueAt,Instant completedAt){}
    public record ClosureView(UUID workspaceId,String status,Instant readableUntil,Instant purgeDueAt){}
}
