package com.tracker.finance.modules.notification.application;

import com.tracker.finance.modules.notification.domain.DigestSchedule;
import com.tracker.finance.modules.platform.application.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class DigestService implements JobHandler {
    private final DigestStore store;private final NoticeStore notices;private final NoticeService visibility;
    private final NotificationPreferenceStore preferences;private final JobStore jobs;private final ObjectProvider<EmailSender> senders;
    private final Clock clock;private final TransactionTemplate tx;private final boolean enabled;private final String origin;private final MeterRegistry metrics;
    public DigestService(DigestStore store,NoticeStore notices,NoticeService visibility,NotificationPreferenceStore preferences,JobStore jobs,
            ObjectProvider<EmailSender> senders,Clock clock,PlatformTransactionManager manager,Environment env,MeterRegistry metrics){
        this.store=store;this.notices=notices;this.visibility=visibility;this.preferences=preferences;this.jobs=jobs;this.senders=senders;this.clock=clock;
        tx=new TransactionTemplate(manager);tx.setTimeout(15);enabled=env.getProperty("app.jobs.enabled",Boolean.class,false);this.metrics=metrics;
        String configured=env.getProperty("app.frontend-origin",env.getProperty("app.cors.allowed-origins","http://localhost:4173"));
        var uri=URI.create(configured);
        if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getRawQuery()!=null||uri.getFragment()!=null
                ||!(uri.getPath().isEmpty()||uri.getPath().equals("/"))||!Set.of("http","https").contains(uri.getScheme())
                ||("prod".equals(env.getProperty("app.platform.environment"))&&!uri.getScheme().equals("https")))throw new IllegalArgumentException("Invalid frontend origin");
        origin=configured.replaceAll("/$","");
    }
    public String type(){return "NOTIFICATION_DIGEST";}
    public JobStore.Weight weight(){return JobStore.Weight.LIGHT;}
    public int priority(){return 100;}
    @Scheduled(fixedDelay=60000) public void tick(){if(enabled)try{schedule();}catch(RuntimeException ex){metrics.counter("notification.scheduling.failures").increment();}}
    public int schedule(){
        int count=0;
        for(UUID user:store.candidates(clock.instant()))count+=tx.execute(status->{
            var recipient=notices.lockRecipient(user).orElse(null);if(recipient==null)return 0;
            var settings=preferences.loadOrCreate(user).settings();if(!settings.emailDigest())return 0;
            Instant now=clock.instant();var schedule=store.schedule(user,now);var today=now.atZone(ZoneId.of(settings.timezone())).toLocalDate();
            Instant due=DigestSchedule.slot(today,settings),next=DigestSchedule.slot(today.plusDays(1),settings);
            if(now.isBefore(due)){store.checkAt(user,due);return 0;}
            if(!DigestSchedule.eligible(now,schedule.lastReserved())){store.checkAt(user,schedule.lastReserved().plus(Duration.ofHours(24)));return 0;}
            var selected=new ArrayList<UUID>();
            for(var notice:store.pending(user,now)){
                if(visibility.visible(notice,recipient,true).isEmpty())store.suppressItem(notice.id());
                else if(selected.size()<20)selected.add(notice.id());
            }
            if(selected.isEmpty()){store.checkAt(user,now.plusSeconds(3600).isBefore(next)?now.plusSeconds(3600):next);return 0;}
            UUID id=UUID.randomUUID();boolean reserved=store.reserve(id,recipient,today,settings.timezone(),now,selected);
            store.checkAt(user,next);if(!reserved)return 0;jobs.enqueue(type(),weight(),id,id);return 1;
        });
        return count;
    }
    public void handle(UUID id,JobStore.Lease lease) {
        EmailSender.Message message=tx.execute(status->{
            var digest=store.find(id).orElse(null);
            if(digest==null||!Set.of("QUEUED","RETRY").contains(digest.state()))return null;
            var recipient=notices.lockRecipient(digest.user()).orElse(null);
            // Private purge locks identity before deleting jobs; use that order here too.
            jobs.requireOwned(lease);
            if(recipient==null||recipient.securityVersion()!=digest.securityVersion()||!digest.expiresAt().isAfter(clock.instant())
                    ||!preferences.loadOrCreate(digest.user()).settings().emailDigest()){
                store.state(id,"SUPPRESSED",lease.attempt(),clock.instant(),null);return null;
            }
            var events=store.items(id).stream().map(n->visibility.visible(n,recipient,true)).flatMap(Optional::stream).toList();
            if(events.isEmpty()){store.state(id,"SUPPRESSED",lease.attempt(),clock.instant(),null);return null;}
            var text=new StringBuilder("Here are updates to review in Finance Tracker. Sign in to open each protected link.\n\n");
            for(var event:events)text.append(event.title()).append("\n").append(origin).append(event.path()).append("\n\n");
            text.append("Manage optional email: ").append(origin).append("/settings/notifications\nSecurity and recovery messages remain separate.");
            store.attempt(id,lease.attempt(),clock.instant());
            return new EmailSender.Message(id,recipient.email(),"Finance Tracker daily update",text.toString(),false);
        });
        if(message==null)return;
        try {
            String provider=senders.getObject().send(message);
            String safe=provider!=null&&provider.matches("[A-Za-z0-9_@.<>:-]{1,200}")?provider:null;
            tx.executeWithoutResult(status->{jobs.requireOwned(lease);store.state(id,"ACCEPTED",lease.attempt(),clock.instant(),safe);});
        } catch(RuntimeException ex) {
            tx.executeWithoutResult(status->{jobs.requireOwned(lease);store.state(id,lease.attempt()<5?"RETRY":"FAILED",lease.attempt(),clock.instant(),null);});
            throw ex;
        }
    }
}
