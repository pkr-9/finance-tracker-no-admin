package com.tracker.finance.modules.dataexchange.infrastructure;

import static com.tracker.finance.modules.dataexchange.application.ExportViews.*;
import com.tracker.finance.modules.dataexchange.application.ExportStore;
import com.tracker.finance.modules.ledger.application.LedgerWriter;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.time.FinancialDates;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class JdbcExportStore implements ExportStore {
    private final JdbcTemplate db;private final JsonMapper json;private final java.time.Clock clock;
    public JdbcExportStore(JdbcTemplate db,JsonMapper json,java.time.Clock clock){this.db=db;this.json=json;this.clock=clock;}
    public List<Scope> scopes(UUID user,UUID workspace){
        String sql="""
            select w.id,w.kind,w.name,m.version from workspaces w join memberships m on m.workspace_id=w.id
            where m.user_id=? and m.status='ACTIVE' and w.status<>'CLOSED'
              and not exists(select 1 from workspace_closures c where c.workspace_id=w.id and c.state<>'NOTICE' and c.readable_until<=?)
              and (w.kind='HOUSEHOLD' or (w.owner_user_id=? and m.role='OWNER'))
            """;
        var args=new ArrayList<Object>(List.of(user,Timestamp.from(clock.instant()),user));
        if(workspace!=null){sql+=" and w.id=?";args.add(workspace);}
        return db.query(sql+" order by w.id",(r,n)->new Scope(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getLong(4)),args.toArray());
    }
    public void requireScope(Job job){
        boolean active=Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from identity_users where id=? and status='ACTIVE' and email_verified_at is not null and security_version=?)",Boolean.class,job.requester(),job.securityVersion()));
        var current=scopes(job.requester(),job.workspace());
        if(!active||job.scopes().stream().anyMatch(expected->current.stream().noneMatch(now->now.workspaceId().equals(expected.workspaceId())&&now.kind().equals(expected.kind())&&now.membershipVersion()==expected.membershipVersion())))
            throw new PlatformException(403,"EXPORT_SCOPE_REVOKED","Access changed after this export was requested. Request a new export of your current areas.");
    }
    public void validateFilters(UUID w,Filters f){
        var from=FinancialDates.day(f.from());var to=FinancialDates.day(f.to());
        if(from.isAfter(to))throw PlatformException.invalid("INVALID_DATE_RANGE");
        if(f.type()!=null&&Arrays.stream(LedgerWriter.Kind.values()).noneMatch(k->k.name().equals(f.type())))throw PlatformException.invalid("INVALID_TYPE");
        if(f.source()!=null&&!Set.of("MANUAL","CSV","RECURRING","MIGRATED").contains(f.source()))throw PlatformException.invalid("INVALID_SOURCE");
        if(f.reportMeasure()!=null&&Arrays.stream(com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure.values()).noneMatch(m->m.name().equals(f.reportMeasure())))throw PlatformException.invalid("INVALID_REPORT_MEASURE");
        reference("accounts",w,f.accountId());reference("categories",w,f.categoryId());
        reference("participants",w,f.participantId());reference("freelance_clients",w,f.clientId());
        String kind=db.queryForObject("select kind from workspaces where id=?",String.class,w);
        if((f.participantId()!=null&&!"HOUSEHOLD".equals(kind))||(f.clientId()!=null&&!"FREELANCE".equals(kind)))throw PlatformException.invalid("FILTER_NOT_AVAILABLE");
    }
    private void reference(String table,UUID w,UUID id){
        if(id!=null&&!Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from "+table+" where workspace_id=? and id=?)",Boolean.class,w,id)))
            throw new PlatformException(404,"RESOURCE_NOT_FOUND","The selected filter is unavailable.");
    }
    public void create(Job j){
        if(db.queryForObject("select count(*) from exports where requester_id=? and state in ('QUEUED','RUNNING') and expires_at>?",Integer.class,j.requester(),Timestamp.from(j.createdAt()))>0)
            throw new PlatformException(409,"EXPORT_IN_PROGRESS","Wait for your current export to finish.");
        db.update("update exports set state='EXPIRED' where requester_id=? and expires_at<=? and state in ('QUEUED','RUNNING')",j.requester(),Timestamp.from(j.createdAt()));
        if(db.queryForObject("select count(*) from exports where requester_id=? and created_at>?",Integer.class,j.requester(),Timestamp.from(j.createdAt().minusSeconds(3600)))>=5)
            throw new PlatformException(429,"EXPORT_RATE_LIMITED","You can request five exports per hour. Try again later.");
        db.update("insert into exports(id,requester_id,kind,workspace_id,filters,scopes,security_version,state,created_at,expires_at) values (?,?,?,?,?::jsonb,?::jsonb,?,'QUEUED',?,?)",
            j.id(),j.requester(),j.kind().name(),j.workspace(),j.filters()==null?null:json.writeValueAsString(j.filters()),json.writeValueAsString(j.scopes()),j.securityVersion(),Timestamp.from(j.createdAt()),Timestamp.from(j.expiresAt()));
    }
    public Optional<Job> find(UUID id){return db.query("select * from exports where id=?",(r,n)->new Job(id,r.getObject("requester_id",UUID.class),Kind.valueOf(r.getString("kind")),r.getObject("workspace_id",UUID.class),r.getString("filters")==null?null:json.readValue(r.getString("filters"),Filters.class),List.of(json.readValue(r.getString("scopes"),Scope[].class)),r.getLong("security_version"),r.getString("state"),r.getObject("object_id",UUID.class),instant(r,"snapshot_at"),r.getObject("byte_count",Integer.class),r.getString("digest"),r.getString("error_code"),instant(r,"created_at"),instant(r,"expires_at")),id).stream().findFirst();}
    private static Instant instant(ResultSet r,String field)throws SQLException{var value=r.getTimestamp(field);return value==null?null:value.toInstant();}
    public void running(UUID id){db.update("update exports set state='RUNNING',error_code=null where id=? and state in ('QUEUED','RUNNING')",id);}
    public void ready(UUID id,UUID object,Instant snapshot,int bytes,String digest){db.update("update exports set state='READY',object_id=?,snapshot_at=?,byte_count=?,digest=?,error_code=null where id=? and state='RUNNING'",object,Timestamp.from(snapshot),bytes,digest,id);}
    public void failed(UUID id,String code){db.update("update exports set state='FAILED',error_code=? where id=? and state in ('QUEUED','RUNNING')",code,id);}
}
