package com.tracker.finance.modules.workspace.infrastructure;
import com.tracker.finance.modules.notification.application.NoticeSource;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class WorkspaceNoticeSource implements NoticeSource {
    private final JdbcTemplate db;
    public WorkspaceNoticeSource(JdbcTemplate db){this.db=db;}
    public Set<String> types(){return Set.of("WORKSPACE_UPDATED","OWNER_TRANSFERRED","DEPENDENT_CREATED","DEPENDENT_UPDATED","DEPENDENT_ARCHIVED","INVITATION_ACCEPTED");}
    public Optional<Event> resolve(String type,UUID reference){
        UUID subject=reference;
        if(type.equals("INVITATION_ACCEPTED")) {
            var ids=db.queryForList("select p.id from invitations i join participants p on p.workspace_id=i.workspace_id and p.user_id=i.accepted_by where i.id=? and i.state='ACCEPTED'",UUID.class,reference);
            if(ids.isEmpty())return Optional.empty();subject=ids.getFirst();
        }
        return db.query("""
            select h.workspace_id,h.actor_id,h.recorded_at,count(*) over() revision from area_history h
            join workspaces w on w.id=h.workspace_id and w.kind='HOUSEHOLD'
            where h.subject_id=? and h.action=? order by h.recorded_at desc,h.id desc limit 1
            """,(r,n)->new Event(reference,r.getLong(4),r.getObject(1,UUID.class),null,r.getObject(2,UUID.class),r.getTimestamp(3).toInstant(),
                "Household membership or settings changed","/w/"+r.getObject(1)+"/history"),subject,type).stream().findFirst();
    }
}
