package com.tracker.finance.modules.freelance.application;

import java.util.List;
import java.util.UUID;
import static com.tracker.finance.modules.freelance.application.FreelanceViews.ClaimAllocation;

/** M14 extension. Runs after the new allocation revision is written, inside the same
 * locked transaction. Validate claim ownership and remaining recovery, then replace
 * claim allocations and reclassify the associated income effects without moving cash. */
public interface ReceiptClaimAllocations {
    default List<ClaimAllocation> read(UUID workspace,UUID event,long revision){return List.of();}
    void replace(UUID workspace, UUID event, long revision, List<ClaimAllocation> claims);
}
