package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.*;

import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.Identifiers;
import java.time.Duration;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class JdbcJobStore implements JobStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public JdbcJobStore(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc; tx = new TransactionTemplate(manager); tx.setTimeout(5);
    }
    public void enqueue(String type, Weight weight, UUID businessKey, UUID reference) {
        CommandExecutor.requireTransaction();
        jdbc.update("insert into jobs(id,type,weight,deduplication_key,payload_reference) values (?,?,?,?,?) on conflict(deduplication_key) do nothing",
                UUID.randomUUID(), Identifiers.symbol(type), weight.name(), businessKey, reference);
    }
    public int dispatchOutbox(Map<String, Weight> registeredTypes) {
        if (registeredTypes.isEmpty()) return 0;
        String parameters=String.join(",",java.util.Collections.nCopies(registeredTypes.size(),"?"));
        return tx.execute(status -> {
            var rows = jdbc.query("select id,event_type,payload_reference from outbox_events where dispatched_at is null and event_type in ("+parameters+") order by created_at,id limit 50 for update skip locked",
                    (rs, n) -> new Event(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)),registeredTypes.keySet().toArray());
            int count = 0;
            for (Event event : rows) {
                Weight weight = registeredTypes.get(event.type());
                if (weight == null) continue; // A future/unregistered consumer must never lose its event.
                enqueue(event.type(), weight, event.id(), event.reference());
                jdbc.update("update outbox_events set dispatched_at=clock_timestamp() where id=?", event.id());
                count++;
            }
            return count;
        });
    }
    private record Event(UUID id, String type, UUID reference) {}
    public Optional<Lease> claim(String type) {
        return tx.execute(status -> {
            jdbc.update("update jobs set state='FAILED',lease_owner=null,lease_expires_at=null,last_error_code='LEASE_EXHAUSTED',finished_at=clock_timestamp() where state='RUNNING' and lease_expires_at < clock_timestamp() and attempts>=5");
            UUID token = UUID.randomUUID();
            var leases = jdbc.query("""
                    with candidate as (
                      select id from jobs where type=? and attempts<5 and
                      ((state='READY' and available_at<=clock_timestamp()) or (state='RUNNING' and lease_expires_at<clock_timestamp()))
                      order by available_at,id limit 1 for update skip locked
                    ) update jobs j set state='RUNNING',attempts=attempts+1,lease_owner=?,lease_expires_at=clock_timestamp()+interval '2 minutes'
                      from candidate c where j.id=c.id returning j.id,j.payload_reference,j.attempts
                    """, (rs, n) -> new Lease(rs.getObject(1, UUID.class), token, rs.getObject(2, UUID.class), rs.getInt(3)), Identifiers.symbol(type), token);
            return leases.stream().findFirst();
        });
    }
    public boolean renew(Lease lease) {
        return jdbc.update("update jobs set lease_expires_at=clock_timestamp()+interval '2 minutes' where id=? and lease_owner=? and state='RUNNING' and lease_expires_at>clock_timestamp()", lease.id(), lease.token()) == 1;
    }
    /** Lock the job in the same transaction as its domain checkpoint to fence a superseded worker. */
    public void requireOwned(Lease lease) {
        CommandExecutor.requireTransaction();
        var rows = jdbc.queryForList("select id from jobs where id=? and lease_owner=? and state='RUNNING' and lease_expires_at>clock_timestamp() for update", lease.id(), lease.token());
        if (rows.isEmpty()) throw PlatformException.unavailable("LEASE_LOST");
    }
    public boolean complete(Lease lease) {
        return jdbc.update("update jobs set state='SUCCEEDED',lease_owner=null,lease_expires_at=null,finished_at=clock_timestamp(),last_error_code=null where id=? and lease_owner=? and state='RUNNING' and lease_expires_at>clock_timestamp()", lease.id(), lease.token()) == 1;
    }
    public boolean fail(Lease lease, boolean retryable, String safeCode) {
        Identifiers.symbol(safeCode);
        boolean retry = retryable && lease.attempt() < 5;
        long delay = retryDelay(lease.attempt()).toSeconds();
        return jdbc.update("""
                update jobs set state=?,lease_owner=null,lease_expires_at=null,last_error_code=?,
                available_at=clock_timestamp()+(? * interval '1 second'),finished_at=case when ? then null else clock_timestamp() end
                where id=? and lease_owner=? and state='RUNNING' and lease_expires_at>clock_timestamp()
                """, retry ? "READY" : "FAILED", safeCode, delay, retry, lease.id(), lease.token()) == 1;
    }
    public static Duration retryDelay(int attempt) {
        int minutes = switch (attempt) { case 1 -> 1; case 2 -> 5; case 3 -> 15; default -> 60; };
        return Duration.ofSeconds(minutes * 60L + java.util.concurrent.ThreadLocalRandom.current().nextLong(0, 16));
    }
    /** Bounded operator view. No payload, exception text, email or financial fields. No HTTP administration API. */
    public List<Diagnostic> failures(int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Diagnostic limit must be 1..100");
        return jdbc.query("select id,type,attempts,last_error_code from jobs where state='FAILED' order by finished_at desc,id limit ?",
                (rs, n) -> new Diagnostic(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4)), limit);
    }
}
