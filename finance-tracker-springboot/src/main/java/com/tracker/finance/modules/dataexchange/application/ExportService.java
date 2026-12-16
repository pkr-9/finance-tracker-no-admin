package com.tracker.finance.modules.dataexchange.application;

import static com.tracker.finance.modules.dataexchange.application.ExportViews.*;
import com.tracker.finance.modules.identity.application.IdentityService;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.RequestCommand;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class ExportService implements JobHandler {
    private final ExportStore store;private final ExportSnapshot snapshots;private final IdentityService identity;
    private final CommandExecutor commands;private final JobStore jobs;private final ObjectProvider<PrivateObjectStore> objects;
    private final Clock clock;private final TransactionTemplate tx;
    public ExportService(ExportStore store,ExportSnapshot snapshots,IdentityService identity,CommandExecutor commands,
                         JobStore jobs,ObjectProvider<PrivateObjectStore> objects,Clock clock,PlatformTransactionManager manager){
        this.store=store;this.snapshots=snapshots;this.identity=identity;this.commands=commands;this.jobs=jobs;this.objects=objects;this.clock=clock;
        tx=new TransactionTemplate(manager);tx.setTimeout(10);
    }
    private PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This export is unavailable.");}
    private ExportStore.Job owned(UUID id){UUID actor=identity.requireVerified();var job=store.find(id).orElseThrow(this::missing);if(!actor.equals(job.requester()))throw missing();store.requireScope(job);return job;}
    private void live(ExportStore.Job job){if(!job.expiresAt().isAfter(clock.instant())||job.state().equals("EXPIRED"))throw new PlatformException(410,"EXPORT_EXPIRED","This file has expired. Request a new export.");}
    public View create(UUID workspace,Create input,RequestCommand command){
        if(input.kind()==Kind.ACCOUNT)throw PlatformException.invalid("INVALID_EXPORT_KIND");
        return request(workspace,input.kind(),input.filters(),command);
    }
    public View account(Account input,RequestCommand command){
        if(!input.acknowledgedSharedScope())throw PlatformException.invalid("SHARED_SCOPE_ACKNOWLEDGEMENT_REQUIRED");
        return request(null,Kind.ACCOUNT,null,command);
    }
    private View request(UUID workspace,Kind kind,Filters filters,RequestCommand command){
        UUID actor=tx.execute(s->{UUID user=identity.requireVerified();if(kind==Kind.ACCOUNT)identity.requireRecent();return user;});
        UUID id=commands.execute(new CommandExecutor.Intent(actor,command.key(),"EXPORT_CREATE",workspace,command.digest()),()->{
            identity.requireVerified();if(kind==Kind.ACCOUNT)identity.requireRecent();
            if(workspace!=null&&store.scopes(actor,workspace).isEmpty())throw missing();
        },()->{
            var scopes=store.scopes(actor,workspace);
            if(workspace!=null){
                var area=scopes.getFirst();if(kind!=Kind.TRANSACTIONS&&!kind.name().equals(area.kind()))throw PlatformException.invalid("INVALID_EXPORT_KIND");
                if(kind==Kind.FREELANCE&&(filters.accountId()!=null||filters.categoryId()!=null||filters.type()!=null||filters.q()!=null||filters.source()!=null||filters.participantId()!=null||filters.reportMeasure()!=null))
                    throw PlatformException.invalid("FREELANCE_EXPORT_FILTERS");
                store.validateFilters(workspace,filters);
            }
            // Storage lifetimes are bounded to 24 hours. Persist whole seconds so PostgreSQL's
            // microsecond rounding can never turn that lifetime into 24 hours plus a fraction.
            UUID created=UUID.randomUUID();Instant now=clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
            var job=new ExportStore.Job(created,actor,kind,workspace,filters,scopes,identity.backgroundSecurityVersion(),"QUEUED",null,null,null,null,null,now,now.plus(Duration.ofHours(24)));
            store.create(job);jobs.enqueue(type(),weight(),created,created);return new ResourceReference("EXPORT",created);
        }).resource().id();
        return get(id);
    }
    public View get(UUID id){return tx.execute(s->{var job=owned(id);return new View(id,job.kind(),job.expiresAt().isAfter(clock.instant())?job.state():"EXPIRED",job.scopes(),job.createdAt(),job.snapshotAt(),job.expiresAt(),job.byteCount(),job.errorCode());});}
    public Download download(UUID id){
        var job=tx.execute(s->{var value=owned(id);live(value);if(!value.state().equals("READY"))throw new PlatformException(409,"EXPORT_NOT_READY","The export is not ready to download.");return value;});
        byte[] bytes=objects.getObject().read(job.requester(),PrivateObjectStore.Purpose.EXPORT,job.object());
        if(!ImportService.digest(bytes).equals(job.digest()))throw PlatformException.unavailable("EXPORT_INTEGRITY_FAILED");
        // Storage IO happens outside database transactions; membership may change during that IO.
        tx.executeWithoutResult(s->{var current=owned(id);live(current);if(!Objects.equals(current.object(),job.object()))throw missing();});
        boolean archive=job.kind()==Kind.ACCOUNT;
        return new Download(bytes,archive?"application/zip":"text/csv;charset=UTF-8","finance-export-"+id+(archive?".zip":".csv"));
    }
    public String type(){return "EXPORT_GENERATE";}
    public JobStore.Weight weight(){return JobStore.Weight.HEAVY;}
    public void handle(UUID id,JobStore.Lease lease){
        ExportStore.Job job=tx.execute(s->{jobs.requireOwned(lease);var value=store.find(id).orElse(null);if(value==null||!Set.of("QUEUED","RUNNING").contains(value.state()))return null;return value;});
        if(job==null)return;
        UUID object=null;boolean kept=false;
        try{
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);store.requireScope(job);live(job);store.running(id);});
            var artifact=snapshots.generate(job);
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);store.requireScope(job);live(job);});
            object=objects.getObject().put(job.requester(),PrivateObjectStore.Purpose.EXPORT,artifact.bytes(),Duration.between(clock.instant(),job.expiresAt()));
            UUID saved=object;
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);store.requireScope(job);live(job);store.ready(id,saved,artifact.snapshotAt(),artifact.bytes().length,ImportService.digest(artifact.bytes()));});
            kept=true;
        }catch(PlatformException ex){
            if(ex.status()>=500||ex.status()==429)throw ex;
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);store.failed(id,ex.code());});
        }finally{
            if(object!=null&&!kept)try{objects.getObject().delete(job.requester(),PrivateObjectStore.Purpose.EXPORT,object);}catch(RuntimeException ignored){/* Durable object metadata preserves expiry cleanup after IO failure. */}
        }
    }
}
