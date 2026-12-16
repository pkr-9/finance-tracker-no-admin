package com.tracker.finance.modules.privacy.application;
import com.tracker.finance.modules.platform.application.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;import java.util.*;
import org.springframework.beans.factory.ObjectProvider;import org.springframework.boot.ApplicationArguments;import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;import org.springframework.stereotype.Component;
/** Dedicated durable queue retries beyond ordinary job attempt limits; failure never reports completed erasure. */
@Component @ConditionalOnProperty(name="app.privacy.enabled",havingValue="true")
public final class PrivacyWorker implements ApplicationRunner {
 private final PrivacyStore store;private final DeletionManifest manifest;private final PrivacyFence fence;private final Clock clock;private final MeterRegistry metrics;
 private final List<RetentionContributor> contributors;private final ObjectProvider<PrivateObjectStore> objects;private final Environment env;
 public PrivacyWorker(PrivacyStore store,DeletionManifest manifest,PrivacyFence fence,Clock clock,MeterRegistry metrics,List<RetentionContributor> contributors,ObjectProvider<PrivateObjectStore> objects,Environment env){
  this.store=store;this.manifest=manifest;this.fence=fence;this.clock=clock;this.metrics=metrics;this.contributors=contributors;this.objects=objects;this.env=env;
  metrics.gauge("privacy.purge.overdue.seconds",store,PrivacyStore::overdueSeconds);
  metrics.gauge("privacy.purge.deadlines.approaching",store,PrivacyStore::deadlinesApproaching);
 }
 public void run(ApplicationArguments args){if(env.getProperty("app.privacy.startup-reconcile",Boolean.class,true))reconcile();else fence.open();}
 public void reconcile(){
  fence.close();try{
   var entries=manifest.entries();
   store.reconcileAccessEpoch();
   for(var e:entries)store.suppress(e);
   for(var e:entries){if(e.kind().equals("WORKSPACE")&&e.readableUntil().isAfter(clock.instant()))continue;
    int attempts=0;while(!advance(e)){if(++attempts>10000)throw new IllegalStateException("Privacy recovery exceeds startup batch budget");}
   }
   for(var c:contributors){int batches=0;while(c.expireBefore(clock.instant(),100)>0){if(++batches>1000)throw new IllegalStateException("Retention recovery exceeds startup budget");}}
   var storage=objects.getIfAvailable();if(storage!=null){int batches=0;while(storage.expire(100)>0)if(++batches>1000)throw new IllegalStateException("Storage recovery exceeds startup budget");}
   store.securityCleanup(100);manifest.expire(clock.instant());fence.open();
  }catch(RuntimeException failure){metrics.counter("privacy.restore.failures").increment();throw new IllegalStateException("Privacy recovery failed; service remains closed.");}
 }
 public boolean advance(DeletionManifest.Entry value){
  var entry=manifest.record(value); // Must succeed and read back before any irreversible database purge.
  if(!store.purge(entry,100))return false;
  var completed=manifest.record(new DeletionManifest.Entry(entry.subject(),entry.request(),entry.kind(),entry.requestedAt(),entry.readableUntil(),entry.purgeDueAt(),entry.completedAt()==null?clock.instant():entry.completedAt()));
  store.completed(completed);return true;
 }
 @Scheduled(fixedDelayString="${app.privacy.poll-ms:5000}") public void tick(){
  if(!fence.ready()||!env.getProperty("app.jobs.enabled",Boolean.class,false))return;
  try{store.lifecycle();store.securityCleanup(100);
   for(var entry:store.pending(20))try{manifest.record(entry);for(int batch=0;batch<16;batch++)if(advance(entry))break;}
    catch(RuntimeException ex){store.failed(entry);metrics.counter("privacy.purge.failures").increment();}
   manifest.expire(clock.instant());
  }catch(RuntimeException ex){metrics.counter("privacy.maintenance.failures").increment();}
 }
}
