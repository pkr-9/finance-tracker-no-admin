package com.tracker.finance.modules.recurring.application;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.recurring.application.RecurringViews.RuleState;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public final class RecurringJobs implements JobHandler {
    private final RecurringStore store;private final RecurringGenerator generator;private final JobStore jobs;
    private final Clock clock;private final TransactionTemplate tx;private final boolean enabled;
    public RecurringJobs(RecurringStore store,RecurringGenerator generator,JobStore jobs,Clock clock,
                         PlatformTransactionManager manager,@Value("${app.jobs.enabled:false}") boolean enabled) {
        this.store=store;this.generator=generator;this.jobs=jobs;this.clock=clock;this.enabled=enabled;tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    public String type(){return "RECURRING_GENERATE";}
    public JobStore.Weight weight(){return JobStore.Weight.LIGHT;}
    public void enqueue(RecurringStore.Rule rule) {
        CommandExecutor.requireTransaction();if(rule.state()==RuleState.PAUSED)return;
        UUID key=UUID.nameUUIDFromBytes((rule.id()+":configuration:"+rule.version()).getBytes(StandardCharsets.UTF_8));
        enqueue(rule,key);
    }
    public void enqueue(RecurringStore.Rule rule,UUID key) {
        CommandExecutor.requireTransaction();if(rule.state()==RuleState.PAUSED)return;
        jobs.enqueue(type(),weight(),key,rule.id());store.checked(rule.id(),clock.instant().plus(Duration.ofDays(1)));
    }
    @Scheduled(fixedDelayString="${app.recurring.poll-ms:60000}") public void tick(){if(enabled)enqueueDue();}
    public void enqueueDue(){tx.executeWithoutResult(s->{
        for(var due:store.poll(clock.instant(),50)){
            UUID key=UUID.nameUUIDFromBytes((due.ruleId()+":tick:"+due.dueAt()).getBytes(StandardCharsets.UTF_8));
            jobs.enqueue(type(),weight(),key,due.ruleId());store.checked(due.ruleId(),clock.instant().plus(Duration.ofDays(1)));
        }
    });}
    public void handle(UUID reference,JobStore.Lease lease) throws InterruptedException {
        boolean more;
        do {
            if(Thread.currentThread().isInterrupted())throw new InterruptedException("Recurring generation interrupted");
            more=Boolean.TRUE.equals(tx.execute(s->{
                jobs.requireOwned(lease);var found=store.backgroundRule(reference);
                if(found.isEmpty()||found.get().state()==RuleState.PAUSED)return false;
                var rule=found.get();boolean pending=generator.batch(rule);
                if(!pending){
                    var revision=store.revision(rule.id(),rule.activeRevision());ZoneId zone=ZoneId.of(revision.schedule().timezone());
                    Instant next=generator.today(revision).plusDays(1).atStartOfDay(zone).toInstant();
                    Instant due=store.nextNotice(rule.id(),clock.instant());if(due!=null&&due.isBefore(next))next=due;
                    if(rule.state()==RuleState.STOPPED&&due==null)next=clock.instant().plus(Duration.ofDays(30));
                    store.checked(rule.id(),next);
                }
                return pending;
            }));
        }while(more);
    }
}
