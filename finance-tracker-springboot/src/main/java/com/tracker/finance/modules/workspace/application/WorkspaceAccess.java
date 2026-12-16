package com.tracker.finance.modules.workspace.application;

import java.util.UUID;

/** Inside a business transaction: actor identity -> workspace -> domain resources.
 * Every call rechecks active membership; cached roles and URL UUIDs never grant access. */
public interface WorkspaceAccess {
    record Grant(UUID actorId, UUID workspaceId, String kind, String role) {}
    Grant requireMember(UUID workspaceId);
    Grant requireOwner(UUID workspaceId);
    /** Locks the workspace, serializing account/member cap checks and changes. */
    Grant requireWritable(UUID workspaceId);
}
