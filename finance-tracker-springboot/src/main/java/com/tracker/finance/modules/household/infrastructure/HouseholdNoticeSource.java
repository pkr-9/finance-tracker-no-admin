package com.tracker.finance.modules.household.infrastructure;
import com.tracker.finance.modules.notification.application.NoticeSource;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class HouseholdNoticeSource implements NoticeSource {
    private final JdbcTemplate db;
    public HouseholdNoticeSource(JdbcTemplate db){this.db=db;}
    public Set<String> types(){return Set.of("HOUSEHOLD_CHANGED");}
    public Optional<Event> resolve(String type,UUID reference){
        return db.query("""
            select h.workspace_id,h.actor_id,h.recorded_at,count(*) over() revision from area_history h
            join workspaces w on w.id=h.workspace_id and w.kind='HOUSEHOLD'
            where h.subject_id=? order by h.recorded_at desc,h.id desc limit 1
            """,(r,n)->new Event(reference,r.getLong(4),r.getObject(1,UUID.class),null,r.getObject(2,UUID.class),r.getTimestamp(3).toInstant(),
                "Shared household records changed","/w/"+r.getObject(1)+"/history"),reference).stream().findFirst();
    }
}
