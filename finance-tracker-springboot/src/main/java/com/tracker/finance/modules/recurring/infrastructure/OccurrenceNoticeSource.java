package com.tracker.finance.modules.recurring.infrastructure;
import com.tracker.finance.modules.notification.application.NoticeSource;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class OccurrenceNoticeSource implements NoticeSource {
    private final JdbcTemplate db;private final Clock clock;
    public OccurrenceNoticeSource(JdbcTemplate db,Clock clock){this.db=db;this.clock=clock;}
    public Set<String> types(){return Set.of("OCCURRENCE_DUE");}
    public Optional<Event> resolve(String type,UUID reference){
        return db.query("""
            select o.workspace_id,o.rule_id,o.notified_at from recurring_occurrences o join recurring_rules r on r.id=o.rule_id
            join recurring_revisions v on v.rule_id=o.rule_id and v.rule_version=o.rule_version
            where o.id=? and o.state='EXPECTED' and not o.cancelled and r.state<>'PAUSED' and o.notified_at is not null
            and o.due_date <= (?::timestamptz at time zone v.timezone)::date
            """,(r,n)->new Event(reference,1,r.getObject(1,UUID.class),null,null,r.getTimestamp(3).toInstant(),
                "A recurring item is due","/w/"+r.getObject(1)+"/recurring/"+r.getObject(2)),reference,Timestamp.from(clock.instant())).stream().findFirst();
    }
}
