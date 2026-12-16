package com.tracker.finance.modules.platform.application;
import java.util.UUID;
public interface JobHandler {
    String type();
    JobStore.Weight weight();
    /** Lower numbers claim capacity first; essential mail precedes optional work. */
    default int priority() { return 0; }
    /** Recheck domain authorization and use command/business keys before changing any financial data. */
    void handle(UUID payloadReference, JobStore.Lease lease) throws Exception;
}
