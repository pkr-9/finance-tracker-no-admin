package com.tracker.finance.modules.notification.infrastructure;

import com.tracker.finance.modules.notification.application.NoticeStore;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcNoticeStore implements NoticeStore {
    private final JdbcTemplate db;
    public JdbcNoticeStore(JdbcTemplate db) { this.db=db; }
    public Optional<Recipient> lockRecipient(UUID user) {
        return db.query("select id,security_version,normalized_email from identity_users where id=? and status='ACTIVE' and email_verified_at is not null for update",
            (r,n)->new Recipient(r.getObject(1,UUID.class),r.getLong(2),r.getString(3)),user).stream().findFirst();
    }
    public void insert(Notice n) {
        db.update("""
            insert into notifications(id,recipient_id,security_version,workspace_id,membership_version,source_type,source_reference,source_version,in_app,email_eligible,created_at,expires_at)
            values(?,?,?,?,?,?,?,?,?,?,?,?) on conflict(recipient_id,source_type,source_reference,source_version) do nothing
            """,n.id(),n.user(),n.securityVersion(),n.workspace(),n.membershipVersion(),n.type(),n.reference(),n.version(),n.inApp(),n.emailEligible(),Timestamp.from(n.createdAt()),Timestamp.from(n.expiresAt()));
    }
    static Notice row(ResultSet r,int ignored) throws SQLException {
        var read=r.getTimestamp("read_at");
        return new Notice(r.getObject("id",UUID.class),r.getLong("sequence"),r.getObject("recipient_id",UUID.class),r.getLong("security_version"),
            r.getObject("workspace_id",UUID.class),r.getObject("membership_version",Long.class),r.getString("source_type"),r.getObject("source_reference",UUID.class),
            r.getLong("source_version"),r.getBoolean("in_app"),r.getBoolean("email_eligible"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("expires_at").toInstant(),read==null?null:read.toInstant());
    }
    public Optional<Notice> find(UUID user,UUID id) { return db.query("select * from notifications where recipient_id=? and id=?",JdbcNoticeStore::row,user,id).stream().findFirst(); }
    public List<Notice> page(UUID user,long before,boolean unread,int limit,Instant now) {
        return db.query("select * from notifications where recipient_id=? and sequence<? and expires_at>? and in_app and (?=false or read_at is null) order by sequence desc limit ?",
            JdbcNoticeStore::row,user,before,Timestamp.from(now),unread,limit);
    }
    public void read(UUID user,UUID id,Instant now) { db.update("update notifications set read_at=coalesce(read_at,?) where recipient_id=? and id=?",Timestamp.from(now),user,id); }
}
