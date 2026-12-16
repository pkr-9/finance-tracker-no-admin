package com.tracker.finance.modules.platform.application;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import java.util.UUID;
public interface AuditWriter {
    void append(UUID actor, String action, ResourceReference resource, UUID requestId);
}
