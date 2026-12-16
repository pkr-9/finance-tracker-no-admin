package com.tracker.finance.modules.workspace.application;
import java.util.List;
import java.util.UUID;
/** M12 supplies this policy before enabling departure/removal. No permissive default exists. */
public interface FinancialExitPolicy {
    @io.swagger.v3.oas.annotations.media.Schema(name="HouseholdExitBlocker")
    record Blocker(String code, UUID resourceId) {}
    void departing(UUID workspaceId,UUID userId,UUID participantId,UUID actor,String action,String reason);
    List<Blocker> blockers(UUID workspaceId, UUID adultParticipantId);
}
