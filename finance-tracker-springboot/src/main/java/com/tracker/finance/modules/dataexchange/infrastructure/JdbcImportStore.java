package com.tracker.finance.modules.dataexchange.infrastructure;

import static com.tracker.finance.modules.dataexchange.application.ImportViews.*;
import com.tracker.finance.modules.dataexchange.application.ImportStore;
import com.tracker.finance.modules.dataexchange.domain.CsvMapping.Delimiter;
import com.tracker.finance.modules.dataexchange.domain.CandidateIndex;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class JdbcImportStore implements ImportStore {
    private final JdbcTemplate db;private final ObjectMapper json;
    public JdbcImportStore(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
    private String encode(Object value){return json.writeValueAsString(value);}
    private List<String> strings(String value){return value==null?List.of():Arrays.asList(json.readValue(value,String[].class));}
    private Job job(ResultSet r,int n)throws SQLException{return new Job(r.getObject("id",UUID.class),r.getObject("workspace_id",UUID.class),r.getObject("account_id",UUID.class),r.getObject("owner_user_id",UUID.class),r.getString("file_digest"),r.getObject("object_id",UUID.class),State.valueOf(r.getString("state")),Delimiter.valueOf(r.getString("delimiter")),r.getString("mapping")==null?null:json.readValue(r.getString("mapping"),Mapping.class),strings(r.getString("headers")),r.getInt("total_rows"),r.getTimestamp("expires_at").toInstant(),r.getBoolean("preview_purged"),r.getBoolean("duplicate_file"),strings(r.getString("errors")),r.getLong("version"),(Long)r.getObject("security_version"),r.getObject("undo_command",UUID.class),r.getString("undo_reason"));}
    public Optional<Job> find(UUID id){return db.query("select * from imports where id=? for update",this::job,id).stream().findFirst();}
    public List<Job> list(UUID w,UUID owner,UUID after,int limit){return db.query("select * from imports where workspace_id=? and owner_user_id=? and id>? order by id limit ?",this::job,w,owner,after,limit);}
    private PlatformException conflict(String code){return new PlatformException(409,code,"Review this import and its destination before continuing.");}
    public Account account(UUID w,UUID id){var found=db.query("select a.opening_date,a.archived,w.kind,w.timezone from accounts a join workspaces w on w.id=a.workspace_id where a.workspace_id=? and a.id=?",(r,n)->new Account(r.getObject(1,LocalDate.class),r.getBoolean(2),r.getString(3),r.getString(4)),w,id);if(found.isEmpty())throw new PlatformException(404,"RESOURCE_NOT_FOUND","The destination is unavailable.");return found.getFirst();}
    public Summary summary(UUID id,boolean expired){
        var decisions=expired?Map.<String,Integer>of():db.query("select preview->>'decision' decision,count(*) n from import_rows where import_id=? group by 1",r->{Map<String,Integer> result=new HashMap<>();while(r.next())result.put(r.getString(1),r.getInt(2));return result;},id);
        var results=db.query("select outcome,count(*) n from import_row_receipts where import_id=? group by 1",r->{Map<String,Integer> result=new HashMap<>();while(r.next())result.put(r.getString(1),r.getInt(2));return result;},id);
        int review=decisions.getOrDefault("REVIEW",0),imports=decisions.getOrDefault("IMPORT",0),skip=decisions.getOrDefault("SKIP",0),link=decisions.getOrDefault("LINK",0);
        return new Summary(imports+skip+link,review,imports,skip,link,results.getOrDefault("SKIPPED",0),results.getOrDefault("LINKED",0),results.getOrDefault("IMPORTED",0),results.getOrDefault("FAILED",0),results.values().stream().mapToInt(Integer::intValue).sum(),results.getOrDefault("CANCELLED",0));
    }
    public void cancelPending(Job job){db.update("""
        insert into import_row_receipts(import_id,workspace_id,row_number,outcome)
        select ?,?,n,'CANCELLED' from generate_series(1,?) n on conflict(import_id,row_number) do nothing
        """,job.id(),job.workspace(),job.totalRows());}
    public UUID category(UUID w,String type,String name,UUID fallback){
        List<UUID> found;
        if(name!=null&&!name.isBlank())found=db.queryForList("select id from categories where workspace_id=? and applicable_type=? and not archived and lower(name)=lower(?)",UUID.class,w,type,name);
        else if(fallback!=null)found=db.queryForList("select id from categories where workspace_id=? and applicable_type=? and not archived and id=?",UUID.class,w,type,fallback);
        else found=List.of();
        if(found.size()!=1)throw PlatformException.invalid("CATEGORY_REQUIRED");return found.getFirst();
    }
    public void create(UUID id,UUID w,UUID account,UUID owner,String digest,int size,Delimiter delimiter,Instant now){
        now=now.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        if(db.queryForObject("select count(*) from imports where owner_user_id=? and state in ('UPLOADING','UPLOADED','VALIDATING')",Integer.class,owner)>0)throw conflict("IMPORT_ALREADY_UPLOADING");
        boolean duplicate=db.queryForObject("select count(*) from imports where workspace_id=? and account_id=? and owner_user_id=? and file_digest=?",Integer.class,w,account,owner,digest)>0;
        db.update("insert into imports(id,workspace_id,account_id,owner_user_id,file_digest,byte_count,state,delimiter,created_at,expires_at,duplicate_file,security_version) values(?,?,?,?,?,?,'UPLOADING',?,?,?,?,(select security_version from identity_users where id=?))",id,w,account,owner,digest,size,delimiter.name(),Timestamp.from(now),Timestamp.from(now.plus(Duration.ofHours(24))),duplicate,owner);
    }
    public void uploaded(UUID id,UUID object,List<String> headers,int total){db.update("update imports set object_id=?,headers=?::jsonb,total_rows=?,state='UPLOADED',version=version+1 where id=? and state='UPLOADING'",object,encode(headers),total,id);}
    public void mapping(UUID id,Mapping mapping){db.update("update imports set mapping=?::jsonb,delimiter=?,state='VALIDATING',errors='[]',security_version=(select security_version from identity_users where id=imports.owner_user_id),version=version+1 where id=?",encode(mapping),mapping.columns().delimiter().name(),id);db.update("delete from import_rows where import_id=?",id);}
    public void state(UUID id,State state,List<String> errors){db.update("update imports set state=?,errors=?::jsonb,version=version+1 where id=?",state.name(),encode(errors),id);}
    public void bump(UUID id){db.update("update imports set version=version+1 where id=?",id);}
    private void requireIdle(UUID id){
        if(db.queryForObject("select count(*) from imports where workspace_id=(select workspace_id from imports where id=?) and id<>? and state in ('COMMITTING','UNDOING')",Integer.class,id,id)>0)throw conflict("IMPORT_ALREADY_COMMITTING");
    }
    public void confirmed(UUID id,long version){requireIdle(id);db.update("update imports set security_version=?,state='COMMITTING',version=version+1 where id=?",version,id);}
    public void validation(UUID id,List<Row> rows,List<String> headers){
        db.update("delete from import_rows where import_id=?",id);
        db.batchUpdate("insert into import_rows(import_id,row_number,preview) values(?,?,?::jsonb)",rows,100,(s,r)->{s.setObject(1,id);s.setInt(2,r.rowNumber());s.setString(3,encode(r));});
        db.update("update imports set total_rows=?,headers=?::jsonb where id=?",rows.size(),encode(headers),id);
        state(id,rows.stream().anyMatch(r->r.decision()==Decision.REVIEW)?State.REVIEW_REQUIRED:State.READY,List.of());
    }
    public List<Row> rows(UUID id,int after,int limit){return db.query("select preview from import_rows where import_id=? and row_number>? order by row_number limit ?",(r,n)->json.readValue(r.getString(1),Row.class),id,after,limit);}
    public List<Row> filteredRows(UUID id,int after,int limit,String status){
        if(status==null)return rows(id,after,limit);
        return db.query("select r.preview from import_rows r left join import_row_receipts x using(import_id,row_number) where r.import_id=? and r.row_number>? and coalesce(x.outcome,r.preview->>'decision')=? order by r.row_number limit ?",(r,n)->json.readValue(r.getString(1),Row.class),id,after,status,limit);
    }
    public List<Row> pendingRows(UUID id, int after) {
        return db.query("""
            select r.preview from import_rows r
            where r.import_id=? and r.row_number>?
              and not exists (select 1 from import_row_receipts x
                              where x.import_id=r.import_id and x.row_number=r.row_number and x.row_number>?)
            order by r.row_number limit 25
            """, (r,n) -> json.readValue(r.getString(1), Row.class), id, after, after);
    }
    public void row(UUID id,Row row){db.update("update import_rows set preview=?::jsonb where import_id=? and row_number=?",encode(row),id,row.rowNumber());}
    public List<CandidateIndex.Entry> candidateEntries(UUID w,LocalDate from,LocalDate to){
        // At most 11,000 active events (including closure slots), with 20 accounts per area.
        // The extra row detects a violated bound without loading an unbounded result into memory.
        var entries=db.query("""
            select e.id,e.version,e.kind,r.effective_date,r.title,p.account_id,sum(p.signed_amount) signed
            from financial_events e join event_revisions r on r.id=e.current_revision_id
            join account_postings p on p.event_id=e.id and p.workspace_id=e.workspace_id
            where e.workspace_id=? and e.state='POSTED' and e.kind<>'OPENING'
              and r.effective_date between ? and ?
            group by e.id,e.version,e.kind,r.effective_date,p.account_id,r.title
            having sum(p.signed_amount)<>0
            limit 220001
            """,(r,n)->new CandidateIndex.Entry(r.getObject("id",UUID.class),r.getLong("version"),r.getString("kind"),r.getObject("effective_date",LocalDate.class),new Money(r.getBigDecimal("signed")),r.getObject("account_id",UUID.class),r.getString("title")),w,from,to);
        if(entries.size()>220000)throw conflict("IMPORT_MATCH_LIMIT");return entries;
    }
    public void validateLink(UUID w,UUID account,Input input,UUID event,Long version){
        if(event==null||version==null)throw PlatformException.invalid("LINK_TARGET_REQUIRED");
        Money signed=input.type().equals("EXPENSE")?input.amount().negate():input.amount();
        int matches=db.queryForObject("""
            select count(*) from financial_events e join event_revisions r on r.id=e.current_revision_id
            where e.workspace_id=? and e.id=? and e.version=? and e.state='POSTED' and e.kind<>'OPENING'
              and r.effective_date=?::date and (select coalesce(sum(signed_amount),0) from account_postings where workspace_id=e.workspace_id and event_id=e.id and account_id=?)=?
            """,Integer.class,w,event,version,input.date(),account,signed.value());
        if(matches!=1)throw conflict("IMPORT_LINK_MISMATCH");
    }
    public void result(Job job,Row row,String outcome,UUID event,long version,String error){
        db.update("insert into import_row_receipts(import_id,workspace_id,row_number,outcome,event_id,event_version,fingerprint,error_code) values(?,?,?,?,?,?,?,?)",job.id(),job.workspace(),row.rowNumber(),outcome,event,event==null?null:version,row.fingerprint(),error);
        if("IMPORTED".equals(outcome))db.update("update financial_events set import_id=?,import_row_number=? where workspace_id=? and id=? and source='CSV' and import_id is null",job.id(),row.rowNumber(),job.workspace(),event);
    }
    public List<Receipt> receipts(UUID id){return db.query("select * from import_row_receipts where import_id=? order by row_number",(r,n)->new Receipt(r.getInt("row_number"),r.getObject("event_id",UUID.class),r.getLong("event_version"),r.getString("outcome"),r.getString("fingerprint"),r.getString("error_code"),r.getBoolean("undo_requested"),r.getString("undo_outcome"),r.getString("undo_error")),id);}
    public void requestUndo(UUID id,List<UUID> events,UUID command,String reason,long version){
        requireIdle(id);
        db.update("update imports set state='UNDOING',undo_command=?,undo_reason=?,security_version=?,version=version+1 where id=?",command,reason,version,id);
        db.update("update import_row_receipts set undo_requested=false where import_id=?",id);
        for(UUID event:events)db.update("update import_row_receipts set undo_requested=true,undo_outcome=null,undo_error=null where import_id=? and event_id=? and outcome='IMPORTED' and coalesce(undo_outcome,'')<>'UNDONE'",id,event);
    }
    public void undoResult(UUID id,int row,String outcome,String error){db.update("update import_row_receipts set undo_outcome=?,undo_error=?,undo_requested=false where import_id=? and row_number=?",outcome,error,id,row);}
    public void releaseReservation(Job job){db.update("delete from capacity_reservations where workspace_id=? and id=?",job.workspace(),job.id());}
    public List<String> importUndoBlockers(UUID w,UUID event){
        if(db.queryForObject("select count(*) from funding_links where household_workspace_id=? and household_event_id=? and detached_at is null",Integer.class,w,event)>0)return List.of("LINKED_RECORDS_REQUIRE_REVIEW");
        // Classification edits are material even though they preserve the ledger event version.
        if(db.queryForObject("select count(*) from business_classifications where workspace_id=? and event_id=?",Integer.class,w,event)>0)return List.of("BUSINESS_CLASSIFICATION_CHANGED");
        if(db.queryForObject("select count(*) from event_links where workspace_id=? and (source_event_id=? or target_event_id=?)",Integer.class,w,event,event)>0)return List.of("LINKED_RECORDS_REQUIRE_REVIEW");
        return List.of();
    }
}
