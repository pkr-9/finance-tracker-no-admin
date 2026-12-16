package com.tracker.finance.modules.workspace.infrastructure;

import com.tracker.finance.modules.workspace.application.NotificationAudience;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcNotificationAudience implements NotificationAudience {
    private final JdbcTemplate db;
    public JdbcNotificationAudience(JdbcTemplate db) { this.db=db; }
    public List<Member> members(UUID workspace, Instant at) {
        return db.query("""
            select m.user_id,m.version from memberships m join workspaces w on w.id=m.workspace_id
            where w.id=? and w.status='ACTIVE' and m.status='ACTIVE' and (w.kind<>'HOUSEHOLD' or m.joined_at<=?)
            and (w.kind='HOUSEHOLD' or (m.user_id=w.owner_user_id and m.role='OWNER')) order by m.user_id limit 10
            """, (r,n)->new Member(r.getObject(1,UUID.class),r.getLong(2)),workspace,Timestamp.from(at));
    }
    public boolean current(UUID workspace,UUID user,long version) {
        return db.queryForObject("""
            select exists(select 1 from memberships m join workspaces w on w.id=m.workspace_id
            where w.id=? and w.status='ACTIVE' and m.user_id=? and m.version=? and m.status='ACTIVE'
            and (w.kind='HOUSEHOLD' or (m.user_id=w.owner_user_id and m.role='OWNER')))
            """,Boolean.class,workspace,user,version);
    }
}
