package com.tracker.finance.modules.workspace.application;
import java.util.UUID;
public interface ParticipantLookup {
    /** Authorizes the workspace and returns an active participant. Snapshot responsibility in M11 entries. */
    WorkspaceViews.Participant requireActive(UUID workspaceId, UUID participantId);
}
