package com.tracker.finance.modules.privacy.application;
import static com.tracker.finance.modules.privacy.application.PrivacyViews.*;
import java.time.Instant;
import java.util.*;
public interface PrivacyStore {
    Preview preview(UUID user);
    DeletionReceipt begin(UUID user,Deletion input);
    DeletionReceipt status(String token);
    ClosureView close(UUID workspace,UUID actor,Closure input);
    List<DeletionManifest.Entry> pending(int limit);
    DeletionManifest.Entry entry(String kind,UUID id);
    void failed(DeletionManifest.Entry entry);
    void suppress(DeletionManifest.Entry entry);
    boolean purge(DeletionManifest.Entry entry,int batch);
    void completed(DeletionManifest.Entry entry);
    void lifecycle();
    void securityCleanup(int batch);
    void reconcileAccessEpoch();
    double overdueSeconds();
    double deadlinesApproaching();
}
