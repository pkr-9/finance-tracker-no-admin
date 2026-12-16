package com.tracker.finance.modules.notification.infrastructure;

import com.tracker.finance.modules.notification.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class JdbcNotificationArchive implements NotificationArchive {
    private final JdbcTemplate db;private final NoticeService access;
    public JdbcNotificationArchive(JdbcTemplate db,NoticeService access){this.db=db;this.access=access;}
    public List<Item> retained(UUID user){
        var recipient=db.queryForObject("select id,security_version,normalized_email from identity_users where id=?",(r,n)->new NoticeStore.Recipient(r.getObject(1,UUID.class),r.getLong(2),r.getString(3)),user);
        var rows=db.query("select * from notifications where recipient_id=? order by sequence limit 10001",JdbcNoticeStore::row,user);
        if(rows.size()>10000)throw new PlatformException(413,"EXPORT_TOO_LARGE","Contact support for a complete notification archive.");
        return rows.stream().map(n->new Item(n.id(),n.type(),n.createdAt(),n.expiresAt(),n.readAt(),access.authorized(n,recipient).map(NoticeSource.Event::path).orElse(null))).toList();
    }
}
