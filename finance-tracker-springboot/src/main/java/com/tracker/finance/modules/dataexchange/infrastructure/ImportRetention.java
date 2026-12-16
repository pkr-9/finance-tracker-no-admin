package com.tracker.finance.modules.dataexchange.infrastructure;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.dataexchange.application.ImportStore;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public final class ImportRetention implements RetentionContributor {
    private final JdbcTemplate db;private final ImportStore store;private final TransactionTemplate tx;
    private final ObjectProvider<PrivateObjectStore> objects;private final Clock clock;private final boolean enabled;private final MeterRegistry metrics;
    public ImportRetention(JdbcTemplate db,ImportStore store,PlatformTransactionManager manager,ObjectProvider<PrivateObjectStore> objects,Clock clock,@Value("${app.jobs.enabled:false}") boolean enabled,MeterRegistry metrics){this.db=db;this.store=store;tx=new TransactionTemplate(manager);tx.setTimeout(10);this.objects=objects;this.clock=clock;this.enabled=enabled;this.metrics=metrics;}
    public String module(){return "DATAEXCHANGE";}
    @Scheduled(fixedDelayString="${app.retention.poll-ms:60000}") public void tick(){if(enabled)try{recoverFailedJobs(20);expireBefore(clock.instant(),20);}catch(RuntimeException ex){metrics.counter("platform.retention.failures").increment();}}
    /** A failed durable job must not leave a reservation or a permanently processing UI. */
    public int recoverFailedJobs(int batch){
        if(batch<1||batch>100)throw new IllegalArgumentException("Invalid batch size");
        return tx.execute(s->{var ids=db.queryForList("""
            select i.id from imports i where i.state in ('VALIDATING','COMMITTING','UNDOING')
              and exists(select 1 from jobs j where j.payload_reference=i.id and j.state='FAILED'
                and j.type=case i.state when 'VALIDATING' then 'IMPORT_VALIDATE' when 'COMMITTING' then 'IMPORT_COMMIT' else 'IMPORT_UNDO' end)
              and not exists(select 1 from jobs j where j.payload_reference=i.id and j.state in ('READY','RUNNING'))
            order by i.id limit ? for update of i skip locked
            """,UUID.class,batch);
            for(UUID id:ids){var job=store.find(id).orElseThrow();if(job.state().name().equals("COMMITTING"))store.cancelPending(job);
                db.update("update import_row_receipts set undo_requested=false,undo_outcome='BLOCKED',undo_error='IMPORT_JOB_FAILED' where import_id=? and undo_requested",id);
                db.update("update imports set state=case when exists(select 1 from import_row_receipts where import_id=? and outcome='IMPORTED') then 'PARTIAL' else 'FAILED' end,errors='[\"IMPORT_JOB_FAILED\"]',version=version+1 where id=?",id,id);store.releaseReservation(job);
            }return ids.size();
        });
    }
    public int expireBefore(Instant cutoff,int batch){
        if(batch<1||batch>1000)throw new IllegalArgumentException("Invalid batch size");Instant until=cutoff.isBefore(clock.instant())?cutoff:clock.instant();
        var expired=tx.execute(s->{var ids=db.queryForList("select id from imports where expires_at<=? and (not preview_purged or object_id is not null) order by expires_at limit ? for update skip locked",UUID.class,Timestamp.from(until),batch);var files=new ArrayList<ImportStore.Job>();
            for(UUID id:ids){var job=store.find(id).orElseThrow();files.add(job);
                if(Set.of("UPLOADING","UPLOADED","VALIDATING","REVIEW_REQUIRED","READY","COMMITTING").contains(job.state().name())){store.cancelPending(job);db.update("update imports set state=case when exists(select 1 from import_row_receipts where import_id=? and outcome='IMPORTED') then 'PARTIAL' else 'EXPIRED' end,errors='[\"IMPORT_PREVIEW_EXPIRED\"]' where id=?",id,id);}
                db.update("delete from import_rows where import_id=?",id);db.update("update imports set mapping=null,headers=null,preview_purged=true,version=version+1 where id=? and not preview_purged",id);store.releaseReservation(job);
            }return files;
        });
        for(var job:expired)if(job.object()!=null){try{objects.getObject().delete(job.owner(),PrivateObjectStore.Purpose.IMPORT,job.object());}catch(com.tracker.finance.shared.errors.PlatformException ex){if(ex.status()!=404)throw ex;}db.update("update imports set object_id=null where id=? and object_id=?",job.id(),job.object());}
        return expired.size();
    }
    public boolean purgePrivateData(UUID user,int batch){
        if(batch<1||batch>1000)throw new IllegalArgumentException("Invalid batch size");
        var files=tx.execute(s->{var states=db.queryForList("select status from identity_users where id=? for update",String.class,user);if(states.isEmpty())return List.<ImportStore.Job>of();if(!states.getFirst().equals("DELETING"))throw new IllegalStateException("Private purge requires a deleting identity");
            var ids=db.queryForList("select i.id from imports i join workspaces w on w.id=i.workspace_id where i.owner_user_id=? order by i.id limit ? for update of i",UUID.class,user,batch);return ids.stream().map(id->store.find(id).orElseThrow()).toList();
        });
        for(var job:files){if(job.object()!=null)try{objects.getObject().delete(user,PrivateObjectStore.Purpose.IMPORT,job.object());}catch(com.tracker.finance.shared.errors.PlatformException ex){if(ex.status()!=404)throw ex;}
            tx.executeWithoutResult(s->{var state=db.queryForObject("select status from identity_users where id=? for update",String.class,user);if(!"DELETING".equals(state))throw new IllegalStateException("Private purge requires a deleting identity");store.releaseReservation(job);db.update("delete from jobs where payload_reference=?",job.id());db.update("delete from command_receipts where resource_type='IMPORT' and resource_id=?",job.id());db.update("delete from imports where id=? and owner_user_id=?",job.id(),user);});
        }
        return files.size()<batch;
    }
}
