package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.shared.identifiers.Identifiers;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
public final class JdbcOutboxWriter implements OutboxWriter {
    private final JdbcTemplate jdbc;
    public JdbcOutboxWriter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void append(String type, UUID aggregate, long version, UUID payloadReference) {
        CommandExecutor.requireTransaction();
        jdbc.update("insert into outbox_events(id,event_type,aggregate_id,aggregate_version,payload_reference) values (?,?,?,?,?)",
                UUID.randomUUID(), Identifiers.symbol(type), aggregate, version, payloadReference);
    }
}
