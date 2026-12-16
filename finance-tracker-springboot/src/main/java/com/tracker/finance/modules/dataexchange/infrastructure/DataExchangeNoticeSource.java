package com.tracker.finance.modules.dataexchange.infrastructure;
import com.tracker.finance.modules.notification.application.NoticeSource;
import com.tracker.finance.modules.dataexchange.application.ExportStore;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class DataExchangeNoticeSource implements NoticeSource {
    private final JdbcTemplate db;private final ExportStore exports;private final Clock clock;
    public DataExchangeNoticeSource(JdbcTemplate db,ExportStore exports,Clock clock){this.db=db;this.exports=exports;this.clock=clock;}
    public Set<String> types(){return Set.of("IMPORT_FINISHED","EXPORT_FINISHED");}
    public Optional<Event> resolve(String type,UUID reference){
        if(type.equals("EXPORT_FINISHED")) {
            var job=exports.find(reference).orElse(null);
            if(job==null||!Set.of("READY","FAILED").contains(job.state())||!job.expiresAt().isAfter(clock.instant()))return Optional.empty();
            try{exports.requireScope(job);}catch(PlatformException ex){if(ex.status()==403||ex.status()==404)return Optional.empty();throw ex;}
            return Optional.of(new Event(reference,1,null,job.requester(),null,job.createdAt(),job.state().equals("READY")?"Your export is ready":"Your export could not be prepared","/exports/"+reference));
        }
        return db.query("""
            select i.workspace_id,i.owner_user_id,i.created_at,i.version,i.state from imports i
            join identity_users u on u.id=i.owner_user_id
            where i.id=? and i.state in ('COMPLETED','PARTIAL','FAILED')
            and (i.security_version is null or i.security_version=u.security_version)
            """,(r,n)->new Event(reference,r.getLong(4),r.getObject(1,UUID.class),r.getObject(2,UUID.class),null,r.getTimestamp(3).toInstant(),
                "Your CSV import has a result to review","/w/"+r.getObject(1)+"/imports/"+reference),reference).stream().findFirst();
    }
}
