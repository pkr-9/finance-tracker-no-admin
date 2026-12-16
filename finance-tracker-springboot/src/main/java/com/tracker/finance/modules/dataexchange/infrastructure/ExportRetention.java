package com.tracker.finance.modules.dataexchange.infrastructure;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public final class ExportRetention implements RetentionContributor {
    private final JdbcTemplate db;private final ObjectProvider<PrivateObjectStore> objects;private final Clock clock;private final boolean enabled;private final MeterRegistry metrics;
    public ExportRetention(JdbcTemplate db,ObjectProvider<PrivateObjectStore> objects,Clock clock,@Value("${app.jobs.enabled:false}") boolean enabled,MeterRegistry metrics){this.db=db;this.objects=objects;this.clock=clock;this.enabled=enabled;this.metrics=metrics;}
    public String module(){return "EXPORTS";}
    @Scheduled(fixedDelayString="${app.retention.poll-ms:60000}") public void tick(){if(enabled)try{recoverFailedJobs(20);expireBefore(clock.instant(),20);}catch(RuntimeException ex){metrics.counter("platform.retention.failures").increment();}}
    public int recoverFailedJobs(int batch){valid(batch);return db.update("""
        update exports set state='FAILED',error_code='EXPORT_JOB_FAILED' where id in
        (select e.id from exports e where e.state in ('QUEUED','RUNNING') and exists
        (select 1 from jobs j where j.payload_reference=e.id and j.type='EXPORT_GENERATE' and j.state='FAILED')
        order by e.id limit ?)
        """,batch);}
    private record File(UUID id,UUID owner,UUID object) {}
    private void valid(int batch){if(batch<1||batch>100)throw new IllegalArgumentException("Batch must be 1..100");}
    public int expireBefore(Instant cutoff,int batch){
        valid(batch);Instant until=cutoff.isBefore(clock.instant())?cutoff:clock.instant();
        var files=db.query("select id,requester_id,object_id from exports where expires_at<=? and (state<>'EXPIRED' or object_id is not null) order by expires_at,id limit ?",(r,n)->new File(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class)),Timestamp.from(until),batch);
        for(var f:files){db.update("update exports set state='EXPIRED' where id=?",f.id());erase(f);db.update("update exports set object_id=null,digest=null,byte_count=null,filters=null where id=?",f.id());}
        return files.size();
    }
    private void erase(File file){if(file.object()!=null)try{objects.getObject().delete(file.owner(),PrivateObjectStore.Purpose.EXPORT,file.object());}catch(PlatformException ex){if(ex.status()!=404)throw ex;}}
    public boolean purgePrivateData(UUID user,int batch){
        valid(batch);var states=db.queryForList("select status from identity_users where id=?",String.class,user);if(states.isEmpty())return true;
        if(!states.getFirst().equals("DELETING"))throw new IllegalStateException("Private purge requires a deleting identity");
        var files=db.query("select id,requester_id,object_id from exports where requester_id=? order by id limit ?",(r,n)->new File(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class)),user,batch);
        for(var f:files){erase(f);db.update("delete from jobs where type='EXPORT_GENERATE' and payload_reference=?",f.id());db.update("delete from command_receipts where resource_type='EXPORT' and resource_id=?",f.id());db.update("delete from exports where id=? and requester_id=?",f.id(),user);}
        return files.size()<batch;
    }
}
