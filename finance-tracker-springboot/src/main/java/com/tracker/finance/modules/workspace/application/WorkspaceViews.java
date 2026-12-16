package com.tracker.finance.modules.workspace.application;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class WorkspaceViews {
    private WorkspaceViews() {}
    public enum Kind { PERSONAL, FREELANCE, HOUSEHOLD }
    public record CreateWorkspace(@NotNull Kind kind, @NotBlank @Size(max=100) String name, @NotBlank @Size(max=64) String timezone) {}
    public record UpdateWorkspace(@Size(min=1,max=100) String name, @Size(min=1,max=64) String timezone) {}
    public record Workspace(UUID id, Kind kind, String name, String currency, String timezone, String role, String status, Map<String,Integer> limits, long version, ClosureSchedule closure) {}
    public record ClosureSchedule(String reason,String state,Instant readableUntil,Instant purgeDueAt) {}
    public record WorkspacePage(List<Workspace> items, String nextCursor) {}
    public record Participant(UUID id, String kind, String displayName, UUID responsibleAdultParticipantId, boolean active, long version) {}
    public record AdultMembership(UUID userId, UUID participantId, String displayName, String role, long version) {}
    public record Members(List<AdultMembership> adults, List<Participant> dependents, String nextCursor) {}
    public record InviteEmail(@NotBlank @Email @Size(max=254) String email) { @Override public String toString(){return "InviteEmail[redacted]";} }
    public record Invitation(UUID id, String email, String status, Instant expiresAt, long version) {}
    public record InvitationPage(List<Invitation> items, String nextCursor) {}
    public record ResolveInvitation(@NotNull @Pattern(regexp="[A-Za-z0-9_-]{43}") String token) { @Override public String toString(){return "ResolveInvitation[redacted]";} }
    public record AcceptInvitation(@NotNull @Pattern(regexp="[A-Za-z0-9_-]{43}") String token, @NotNull Boolean acknowledgedSharedVisibility) { @Override public String toString(){return "AcceptInvitation[redacted]";} }
    public record InvitationPreview(String householdName, String inviterDisplayName, Instant expiresAt, String sharingSummary) {}
    public record ExitMembership(@Size(max=500) String reason) {}
    public record TransferOwner(@NotNull UUID newOwnerUserId) {}
    public record CreateDependent(@NotBlank @Size(max=100) String alias, @NotNull UUID responsibleAdultParticipantId) {}
    public record UpdateDependent(@Size(min=1,max=100) String alias, UUID responsibleAdultParticipantId) {}
}
