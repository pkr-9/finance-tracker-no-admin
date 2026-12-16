package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.identifiers.Identifiers;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
/** Structured identifiers only. Domain history stays with its parent; no free text or financial payload. */
public final class JdbcAuditWriter implements AuditWriter {
    private final JdbcTemplate jdbc;
    public JdbcAuditWriter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void append(UUID actor, String action, ResourceReference resource, UUID requestId) {
        CommandExecutor.requireTransaction();
        jdbc.update("insert into platform_audit(id,actor_id,action,resource_type,resource_id,request_id) values (?,?,?,?,?,?)",
                UUID.randomUUID(), actor, Identifiers.symbol(action), resource.type(), resource.id(), requestId);
    }
}
