package com.tracker.finance.modules.platform.application;
import java.util.UUID;
public interface OutboxWriter {
    void append(String type, UUID aggregate, long version, UUID payloadReference);
}
