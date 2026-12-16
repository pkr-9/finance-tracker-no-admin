package com.tracker.finance.modules.notification.infrastructure;

import com.tracker.finance.modules.notification.application.NotificationPreferenceStore;
import com.tracker.finance.modules.notification.domain.NotificationSettings;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcNotificationPreferenceStore implements NotificationPreferenceStore {
    private final JdbcTemplate db;
    public JdbcNotificationPreferenceStore(JdbcTemplate db) { this.db = db; }

    public Saved loadOrCreate(UUID user) {
        CommandExecutor.requireTransaction();
        // Freeze the initial profile timezone. Later profile changes must not silently move a digest.
        db.update("""
                insert into notification_preferences(user_id,timezone)
                select id,preferred_timezone from identity_users where id=? and status='ACTIVE' and email_verified_at is not null
                on conflict (user_id) do nothing
                """, user);
        return db.queryForObject("""
                select in_app_optional,email_digest,digest_local_time,timezone,version
                from notification_preferences where user_id=?
                """, (r, n) -> new Saved(new NotificationSettings(r.getBoolean(1), r.getBoolean(2), r.getString(3), r.getString(4)), r.getLong(5)), user);
    }

    public boolean update(UUID user, long expectedVersion, NotificationSettings settings, Instant changedAt) {
        CommandExecutor.requireTransaction();
        boolean changed = db.update("""
                update notification_preferences set in_app_optional=?,email_digest=?,digest_local_time=?,timezone=?,
                version=version+1,updated_at=? where user_id=? and version=?
                """, settings.inAppOptional(), settings.emailDigest(), settings.digestLocalTime(), settings.timezone(),
                Timestamp.from(changedAt), user, expectedVersion) == 1;
        if (changed) db.update("update notification_digest_clock set next_check_at=? where user_id=?", Timestamp.from(changedAt), user);
        return changed;
    }
    public Optional<Saved> find(UUID user) {
        return db.query("select in_app_optional,email_digest,digest_local_time,timezone,version from notification_preferences where user_id=?",
                (r,n)->new Saved(new NotificationSettings(r.getBoolean(1),r.getBoolean(2),r.getString(3),r.getString(4)),r.getLong(5)),user).stream().findFirst();
    }
}
