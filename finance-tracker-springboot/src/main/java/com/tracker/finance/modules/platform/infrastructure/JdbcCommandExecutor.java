package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;

import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.Identifiers;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Owns the business transaction. Both callbacks run under its lock; neither may call a remote provider. */
public final class JdbcCommandExecutor implements CommandExecutor {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    public JdbcCommandExecutor(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        transactions = new TransactionTemplate(manager);
        transactions.setTimeout(30);
    }
    public Result execute(Intent intent, Runnable authorize, Supplier<ResourceReference> command) {
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CommandExecutor must own the transaction boundary");
        // A deadlock aborts the entire transaction. Retry only this idempotent boundary, at most twice.
        for (int attempt = 0; ; attempt++) {
            try { return transactions.execute(status -> run(intent, authorize, command)); }
            catch (org.springframework.dao.DataAccessException ex) {
                if (attempt == 2 || !deadlock(ex)) throw ex;
                java.util.concurrent.locks.LockSupport.parkNanos(java.util.concurrent.ThreadLocalRandom.current().nextLong(5, 31) * 1_000_000);
            }
        }
    }
    private boolean deadlock(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause())
            if (cause instanceof java.sql.SQLException sql && "40P01".equals(sql.getSQLState())) return true;
        return false;
    }
    private Result run(Intent i, Runnable authorize, Supplier<ResourceReference> command) {
        long lock = ByteBuffer.wrap(hash((i.actor() + ":" + i.key()).getBytes(StandardCharsets.UTF_8))).getLong();
        jdbc.query("select pg_advisory_xact_lock(?)", rs -> { }, lock);
        authorize.run(); // Mandatory for new commands AND replays; never rely on an old authorization result.
        var existing = jdbc.query("select operation, workspace_id, request_digest, resource_type, resource_id from command_receipts where actor_user_id=? and command_id=?",
                (rs, n) -> {
                    if (!i.operation().equals(rs.getString(1)) || !Objects.equals(i.workspace(), rs.getObject(2, UUID.class)) || !i.digest().equals(rs.getString(3)))
                        throw new PlatformException(409, "IDEMPOTENCY_KEY_REUSED", "Use a new command key for a different request.");
                    return new ResourceReference(rs.getString(4), rs.getObject(5, UUID.class));
                }, i.actor(), i.key());
        if (!existing.isEmpty()) return new Result(existing.getFirst(), true);
        ResourceReference resource = Objects.requireNonNull(command.get());
        jdbc.update("insert into command_receipts(actor_user_id,command_id,operation,workspace_id,request_digest,resource_type,resource_id) values (?,?,?,?,?,?,?)",
                i.actor(), i.key(), i.operation(), i.workspace(), i.digest(), resource.type(), resource.id());
        return new Result(resource, false);
    }
    private static byte[] hash(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
