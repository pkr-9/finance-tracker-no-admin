package com.tracker.finance.modules.platform.infrastructure;
import com.tracker.finance.modules.platform.application.PrivateObjectStore;
import com.tracker.finance.shared.errors.PlatformException;
import java.sql.Timestamp;
import java.time.*;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class EncryptedObjectStore implements PrivateObjectStore {
    private final BlobTransport transport;
    private final ObjectCipher cipher;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int maxBytes;
    private final long quotaBytes;
    public EncryptedObjectStore(BlobTransport transport, ObjectCipher cipher, JdbcTemplate jdbc, PlatformTransactionManager manager, Clock clock, int maxBytes, long quotaBytes) {
        if (maxBytes < 1 || maxBytes > 32 * 1024 * 1024 || quotaBytes < maxBytes) throw new IllegalArgumentException("Invalid storage limits");
        this.transport=transport; this.cipher=cipher; this.jdbc=jdbc; this.clock=clock; this.maxBytes=maxBytes; this.quotaBytes=quotaBytes;
        tx=new TransactionTemplate(manager); tx.setTimeout(5);
    }
    private record Metadata(UUID id, UUID owner, Purpose purpose, String version, Instant expiry, String state) {
        String key() { return "temporary/" + id; }
        String aad() { return id + "\n" + owner + "\n" + purpose + "\n" + expiry.getEpochSecond(); }
    }
    private void outsideTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Object IO must occur after business commit");
    }
    @Override public UUID put(UUID owner, Purpose purpose, byte[] plaintext, Duration lifetime) {
        outsideTransaction();
        if (owner == null || purpose == null || plaintext.length>maxBytes || lifetime.isNegative() || lifetime.isZero() || lifetime.compareTo(Duration.ofHours(24))>0)
            throw PlatformException.invalid("INVALID_OBJECT");
        Metadata meta = new Metadata(UUID.randomUUID(), owner, purpose, cipher.activeVersion(), clock.instant().plus(lifetime).truncatedTo(java.time.temporal.ChronoUnit.SECONDS), "PENDING");
        tx.executeWithoutResult(status -> {
            var states=jdbc.queryForList("select status from identity_users where id=? for update",String.class,owner);
            if(states.isEmpty()||!states.getFirst().equals("ACTIVE"))throw new PlatformException(403,"OBJECT_OWNER_UNAVAILABLE","This account cannot create files.");
            jdbc.query("select pg_advisory_xact_lock(7162093201)", rs -> { });
            long used = jdbc.queryForObject("select coalesce(sum(byte_count),0) from private_objects", Long.class);
            if (used + plaintext.length > quotaBytes) throw new PlatformException(409, "STORAGE_CAPACITY", "Temporary storage is full. Try again after pending files expire.");
            jdbc.update("insert into private_objects(id,owner_id,purpose,key_version,byte_count,expires_at,state) values (?,?,?,?,?,?,'PENDING')", meta.id(), owner, purpose.name(), meta.version(), plaintext.length, Timestamp.from(meta.expiry()));
        });
        // Reserve metadata first: crashes before/after upload remain discoverable by expiry cleanup.
        withObjectLock(meta.id(), () -> {
            // A purge may have removed the reservation before upload acquired its lock.
            if (jdbc.queryForObject("select count(*) from private_objects where id=? and state='PENDING'", Integer.class, meta.id()) != 1)
                throw PlatformException.unavailable("OBJECT_UPLOAD_CANCELLED");
            transport.put(meta.key(), cipher.encrypt(meta.version(), meta.aad(), plaintext));
            jdbc.update("update private_objects set state='READY' where id=? and state='PENDING'", meta.id());
        });
        return meta.id();
    }
    private Metadata find(UUID owner, Purpose purpose, UUID id) {
        var rows = jdbc.query("select key_version,expires_at,state from private_objects where id=? and owner_id=? and purpose=?",
                (rs,n) -> new Metadata(id, owner, purpose, rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3)), id, owner, purpose.name());
        if (rows.isEmpty()) throw new PlatformException(404,"OBJECT_NOT_FOUND","The file is unavailable.");
        return rows.getFirst();
    }
    @Override public byte[] read(UUID owner, Purpose purpose, UUID id) {
        outsideTransaction(); Metadata meta=find(owner,purpose,id);
        if (!"READY".equals(meta.state()) || !meta.expiry().isAfter(clock.instant())) throw new PlatformException(410,"OBJECT_EXPIRED","The file is no longer available.");
        byte[] plaintext=cipher.decrypt(meta.version(),meta.aad(),transport.get(meta.key(),maxBytes+32));
        if (!meta.expiry().isAfter(clock.instant())) throw new PlatformException(410,"OBJECT_EXPIRED","The file is no longer available.");
        return plaintext;
    }
    @Override public void delete(UUID owner, Purpose purpose, UUID id) {
        outsideTransaction(); Metadata meta=find(owner,purpose,id); erase(meta.id());
    }
    private void erase(UUID id) {
        withObjectLock(id, () -> eraseLocked(id));
    }
    private void withObjectLock(UUID id, Runnable operation) {
        // Session advisory locks serialize provider IO across API/worker instances without a business transaction.
        // Try-lock avoids tying up the pool while a bounded provider request is running; retention retries later.
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            long key=id.getMostSignificantBits()^id.getLeastSignificantBits();
            try(var acquire=connection.prepareStatement("select pg_try_advisory_lock(?)")) {
                acquire.setLong(1,key);
                try(var result=acquire.executeQuery()) {
                    if(!result.next()||!result.getBoolean(1))throw PlatformException.unavailable("OBJECT_BUSY");
                }
            }
            try { operation.run(); }
            finally {
                try(var release=connection.prepareStatement("select pg_advisory_unlock(?)")) {
                    release.setLong(1,key);release.execute();
                }
            }
            return null;
        });
    }
    private void eraseLocked(UUID id) {
        jdbc.update("update private_objects set state='DELETE_PENDING' where id=?",id);
        transport.delete("temporary/"+id);
        jdbc.update("delete from private_objects where id=? and state='DELETE_PENDING'",id);
    }
    @Override public int expire(int batch) {
        outsideTransaction(); if (batch<1 || batch>100) throw new IllegalArgumentException("Expiry batch must be 1..100");
        var ids=jdbc.query("select id from private_objects where expires_at<=? or state='DELETE_PENDING' order by expires_at limit ?",(rs,n)->rs.getObject(1,UUID.class), Timestamp.from(clock.instant()),batch);
        int count=0; for(UUID id:ids) { erase(id); count++; } return count;
    }
}
