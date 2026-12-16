package com.tracker.finance.modules.dataexchange.infrastructure;

import static com.tracker.finance.modules.dataexchange.infrastructure.ExportDatasets.*;
import com.tracker.finance.modules.dataexchange.application.*;
import com.tracker.finance.modules.dataexchange.application.ExportViews.Kind;
import com.tracker.finance.modules.dataexchange.domain.ExportCsv;
import com.tracker.finance.shared.errors.PlatformException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.zip.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Component
public final class JdbcExportSnapshot implements ExportSnapshot {
    static final int MAX_BYTES=32*1024*1024,MAX_UNCOMPRESSED_BYTES=128*1024*1024,MAX_ROWS=1_000_000;
    private final JdbcTemplate db;private final ExportStore store;private final JsonMapper json;private final Clock clock;
    private final TransactionTemplate snapshot;
    private final com.tracker.finance.modules.notification.application.NotificationArchive notices;
    private final com.tracker.finance.modules.support.application.SupportStore support;
    public JdbcExportSnapshot(JdbcTemplate db,ExportStore store,JsonMapper json,Clock clock,PlatformTransactionManager manager,
            com.tracker.finance.modules.notification.application.NotificationArchive notices,com.tracker.finance.modules.support.application.SupportStore support){
        this.db=db;this.store=store;this.json=json;this.clock=clock;
        this.notices=notices;this.support=support;
        snapshot=new TransactionTemplate(manager);snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);snapshot.setTimeout(240);snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    record Column(String name,String type) {}
    record FileInfo(String path,String meaning,List<Column> columns,long rows) {}
    private static final class Budget {
        final long started=System.nanoTime();long rows;
        void check(){if(Thread.currentThread().isInterrupted()||System.nanoTime()-started>Duration.ofMinutes(4).toNanos())throw PlatformException.unavailable("EXPORT_DEADLINE_EXCEEDED");if(++rows>MAX_ROWS)throw new ExportCsv.LimitExceeded();}
    }
    @Override public Artifact generate(ExportStore.Job job){
        try{return snapshot.execute(status->{
            store.requireScope(job);Instant at=clock.instant();var budget=new Budget();
            var bytes=new ByteArrayOutputStream();var capped=new ExportCsv.BoundedOutput(bytes,MAX_BYTES);
            try{
                if(job.kind()==Kind.ACCOUNT)archive(job,at,capped,budget);else selected(job,at,capped,budget);
                return new Artifact(bytes.toByteArray(),at);
            }catch(IOException ex){throw new UncheckedIOException(ex);}
        });}catch(ExportCsv.LimitExceeded ex){throw new PlatformException(413,"EXPORT_TOO_LARGE","This export exceeds the file or history limit. Export smaller periods or contact support for a complete archive.");}
    }
    private List<Column> columns(Dataset data){
        return db.query(connection->{var p=connection.prepareStatement("select * from ("+data.sql()+") exported_columns where false");bind(p,data.args());return p;},(ResultSetExtractor<List<Column>>)rs->{var result=new ArrayList<Column>();var meta=rs.getMetaData();for(int i=1;i<=meta.getColumnCount();i++)result.add(new Column(meta.getColumnLabel(i),meta.getColumnTypeName(i)));return result;});
    }
    private static void bind(PreparedStatement statement,List<Object> args)throws SQLException{for(int i=0;i<args.size();i++)statement.setObject(i+1,args.get(i));}
    private long rows(Dataset data,List<Column> columns,OutputStream output,Budget budget,List<String> union,List<Object> context){
        long before=budget.rows;
        db.query(connection->{var p=connection.prepareStatement(data.sql(),ResultSet.TYPE_FORWARD_ONLY,ResultSet.CONCUR_READ_ONLY);p.setFetchSize(200);bind(p,data.args());return p;},(RowCallbackHandler)rs->{
            budget.check();var row=new ArrayList<Object>();
            if(union==null){for(int i=1;i<=columns.size();i++)row.add(value(rs,i));}
            else{
                var values=new HashMap<String,Object>();for(int i=1;i<=columns.size();i++)values.put(columns.get(i-1).name(),value(rs,i));
                row.add(data.name());row.addAll(context);for(String name:union)row.add(values.get(name));
            }
            try{ExportCsv.row(output,row);}catch(IOException ex){throw new UncheckedIOException(ex);}
        });return budget.rows-before;
    }
    private static Object value(ResultSet rs,int column)throws SQLException{
        Object value=rs.getObject(column);
        if(value instanceof Timestamp time)return time.toInstant();
        return value;
    }
    private void selected(ExportStore.Job job,Instant at,OutputStream output,Budget budget)throws IOException{
        var sets=ExportDatasets.selected(job);var metadata=sets.stream().map(this::columns).toList();
        var names=new LinkedHashSet<String>();metadata.forEach(cols->cols.forEach(c->names.add(c.name())));
        String timezone=db.queryForObject("select timezone from workspaces where id=?",String.class,job.workspace());
        var context=List.<Object>of(at,1,job.workspace(),timezone,json.writeValueAsString(job.filters()));
        var union=List.copyOf(names);var header=new ArrayList<String>(List.of("record_type","snapshot_at","export_schema_version","export_workspace_id","export_timezone","export_filters"));header.addAll(union);ExportCsv.row(output,header);
        for(int i=0;i<sets.size();i++)rows(sets.get(i),metadata.get(i),output,budget,union,context);
    }
    private void archive(ExportStore.Job job,Instant at,OutputStream output,Budget budget)throws IOException{
        try(var zip=new ZipOutputStream(output,StandardCharsets.UTF_8)){
        var content=new ExportCsv.BoundedOutput(zip,MAX_UNCOMPRESSED_BYTES);var files=new ArrayList<FileInfo>();
        add(zip,content,"account/profile.csv",new Dataset("profile","Your profile. Password hashes, tokens, session secrets and recovery material are excluded.","select id,normalized_email email,normalized_username username,display_name,preferred_timezone,email_verified_at,adult_attested_at,created_at from identity_users where id=?",List.of(job.requester())),files,budget);
        add(zip,content,"account/policy_acceptances.csv",new Dataset("policy_acceptances","Accepted policy versions.","select terms_version,privacy_version,accepted_at from policy_acceptances where user_id=? order by accepted_at",List.of(job.requester())),files,budget);
        add(zip,content,"account/notification_preferences.csv",new Dataset("notification_preferences","Saved optional notification choices; an empty file means defaults have not yet been saved.","select in_app_optional,email_digest,digest_local_time,timezone,version,updated_at from notification_preferences where user_id=?",List.of(job.requester())),files,budget);
        add(zip,content,"account/digests.csv",new Dataset("digests","Logical optional emails. ACCEPTED means accepted by the provider, not confirmed delivery.","select id,local_date,timezone,state,created_at,expires_at,accepted_at from notification_digests where user_id=? order by created_at,id",List.of(job.requester())),files,budget);
        add(zip,content,"account/digest_attempts.csv",new Dataset("digest_attempts","Delivery attempt states without provider identifiers or email payloads.","select a.digest_id,a.attempt,a.state,a.attempted_at,a.completed_at from notification_delivery_attempts a join notification_digests d on d.id=a.digest_id where d.user_id=? order by a.digest_id,a.attempt",List.of(job.requester())),files,budget);
        records(zip,content,"account/notifications.csv","Your retained notices. A blank path means the source is expired or access is no longer authorized.",List.of("id","type","created_at","expires_at","read_at","path"),notices.retained(job.requester()).stream().map(n->Arrays.<Object>asList(n.id(),n.type(),n.createdAt(),n.expiresAt(),n.readAt(),n.path())).toList(),files,budget);
        records(zip,content,"account/support_requests.csv","Support requests submitted while signed in to this account, including your message and contact address.",List.of("id","category","message","contact_email","request_id","state","created_at","acknowledged_at","resolved_at"),support.archive(job.requester()).stream().map(n->Arrays.<Object>asList(n.id(),n.category(),n.message(),n.contactEmail(),n.requestId(),n.state(),n.createdAt(),n.acknowledgedAt(),n.resolvedAt())).toList(),files,budget);
        for(var scope:job.scopes())for(var data:ExportDatasets.archive(scope,job.requester()))add(zip,content,"areas/"+scope.workspaceId()+"/"+data.name()+".csv",data,files,budget);
        if(!job.scopes().isEmpty()){
            String placeholders=String.join(",",Collections.nCopies(job.scopes().size(),"?"));
            var args=new ArrayList<Object>(List.of(job.requester()));job.scopes().forEach(s->args.add(s.workspaceId()));job.scopes().forEach(s->args.add(s.workspaceId()));
            String predicate=" owner_user_id=? and private_workspace_id in ("+placeholders+") and household_workspace_id in ("+placeholders+")";
            add(zip,content,"account/own_funding_links.csv",new Dataset("own_funding_links","Requester-only bridges where both areas remain authorized; never included in shared-area files.","select id,household_workspace_id,household_event_id,payer_row_id,private_workspace_id,private_event_id,amount,direction,version,created_at,detached_at from funding_links where"+predicate+" order by id",args),files,budget);
            add(zip,content,"account/own_funding_history.csv",new Dataset("own_funding_history","Changes to requester-only authorized funding bridges.","select h.id,h.link_id,h.action,h.recorded_at from funding_link_history h join funding_links f on f.id=h.link_id where"+predicate+" order by h.id",args),files,budget);
            add(zip,content,"account/own_transfers.csv",new Dataset("own_transfers","Requester-owned transfers between authorized private areas; cash already appears in postings.","select id,from_workspace_id,to_workspace_id,from_event_id,to_event_id,state,version,created_at,updated_at from transfer_groups where owner_user_id=? and from_workspace_id in ("+placeholders+") and to_workspace_id in ("+placeholders+") order by id",args),files,budget);
        }
        var manifest=new LinkedHashMap<String,Object>();manifest.put("schemaVersion",1);manifest.put("snapshotAt",at);manifest.put("scopePolicy","All retained history in the areas authorized at request and snapshot; downloads recheck every included membership version.");manifest.put("scopes",job.scopes());manifest.put("files",files);
        manifest.put("excluded",List.of("Other users' private areas and funding links","Credentials, sessions, recovery tokens, encrypted operational payloads and security logs","Temporary import source files and staged previews","Historical scopes to which access has ended"));
        entry(zip,content,"manifest.json",json.writeValueAsString(manifest));
        StringBuilder dictionary=new StringBuilder("# Finance archive data dictionary\n\nSchema version 1. UTF-8 RFC 4180 CSV. Dates are ISO dates; timestamps are UTC. Money uses exact base-10 decimals in INR. Empty fields mean null; zero is explicit. UUIDs join files within their area. JSON cells hold structured allocations, not formulas. Text beginning with whitespace/control characters followed by =, +, -, or @ is prefixed with an apostrophe; retain this protection when opening in spreadsheets. Validated numeric fields, including negative money, are unchanged.\n\nEach areas/<UUID> folder is a separate privacy and accounting scope. Do not combine scopes into one balance. Only account/own_funding files contain the requester's private bridges.\n\nFull history includes corrections and reversals. Never sum revision amounts or all report measures together. For report totals choose one report_scope (AREA or ACCOUNT), one measure, and the desired effective dates. Sum signed postings for balances; opening/transfer/adjustment movements are not income or consumption. Current invoice/claim positions are full-history positions as of the snapshot, not period flows.\n");
        for(var file:files){dictionary.append("\n## ").append(file.path()).append("\n\n").append(file.meaning()).append("\n\nColumns (database value types; numeric values remain decimals):\n\n");for(var column:file.columns())dictionary.append("- `").append(column.name()).append("`: ").append(column.type()).append('\n');}
        entry(zip,content,"DATA_DICTIONARY.md",dictionary.toString());
        }
    }
    private void add(ZipOutputStream zip,OutputStream content,String path,Dataset data,List<FileInfo> files,Budget budget)throws IOException{
        var columns=columns(data);zip.putNextEntry(new ZipEntry(path));ExportCsv.row(content,columns.stream().map(Column::name).toList());
        long count=rows(data,columns,content,budget,null,null);zip.closeEntry();files.add(new FileInfo(path,data.meaning(),columns,count));
    }
    private void entry(ZipOutputStream zip,OutputStream content,String name,String text)throws IOException{zip.putNextEntry(new ZipEntry(name));content.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
    private void records(ZipOutputStream zip,OutputStream content,String path,String meaning,List<String> names,List<List<Object>> rows,List<FileInfo> files,Budget budget)throws IOException{
        zip.putNextEntry(new ZipEntry(path));ExportCsv.row(content,names);
        for(var row:rows){budget.check();ExportCsv.row(content,row);}zip.closeEntry();
        files.add(new FileInfo(path,meaning,names.stream().map(n->new Column(n,"text")).toList(),rows.size()));
    }
}
