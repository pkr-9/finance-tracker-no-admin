package com.tracker.finance.modules.dataexchange.application;

import java.time.Instant;

public interface ExportSnapshot {
    record Artifact(byte[] bytes, Instant snapshotAt) {}
    /** Reads all scopes in one repeatable-read transaction; returns no partial artifact. */
    Artifact generate(ExportStore.Job job);
}
