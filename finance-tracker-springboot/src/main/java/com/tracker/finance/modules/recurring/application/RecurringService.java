package com.tracker.finance.modules.recurring.application;

import static com.tracker.finance.modules.recurring.application.RecurringViews.*;
import static com.tracker.finance.modules.recurring.application.RecurringStore.*;
import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar;
import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar.Schedule;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class RecurringService {
    private final RecurringStore store;private final WorkspaceAccess access;private final WorkspaceService areas;
    private final TemplateAdapters adapters;private final RecurringGenerator generator;private final RecurringJobs jobs;
    private final CommandExecutor commands;private final AuditWriter audit;private final OutboxWriter outbox;
    private final ObjectProvider<CursorCodec> cursors;private final Clock clock;private final TransactionTemplate tx;
    public RecurringService(RecurringStore store,WorkspaceAccess access,WorkspaceService areas,TemplateAdapters adapters,
                            RecurringGenerator generator,RecurringJobs jobs,CommandExecutor commands,AuditWriter audit,
                            OutboxWriter outbox,ObjectProvider<CursorCodec> cursors,Clock clock,PlatformTransactionManager manager){
        this.store=store;this.access=access;this.areas=areas;this.adapters=adapters;this.generator=generator;this.jobs=jobs;
        this.commands=commands;this.audit=audit;this.outbox=outbox;this.cursors=cursors;this.clock=clock;tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    private static PlatformException conflict(String code){return new PlatformException(409,code,"Review this rule or occurrence before trying again.");}
    private static String name(String value){if(value==null||value.isBlank()||value.strip().length()>100||value.codePoints().anyMatch(Character::isISOControl))throw PlatformException.invalid("INVALID_NAME");return value.strip();}
    private static String reason(String value,boolean required){if(value==null&&!required)return null;if(value==null||value.isBlank()||value.length()>500)throw PlatformException.invalid("REASON_REQUIRED");return value.strip();}
    private UUID actor(){return Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());}
    private UUID command(UUID w,RequestCommand intent,String operation,Supplier<UUID> change){return commands.execute(new CommandExecutor.Intent(actor(),intent.key(),operation,w,intent.digest()),()->access.requireOwner(w),()->new ResourceReference(operation,change.get())).resource().id();}
    private void changed(UUID actor,String action,String kind,UUID id,long version){audit.append(actor,action,new ResourceReference(kind,id),UUID.randomUUID());outbox.append(action,id,version,id);}
    private RuleView view(Rule rule,Revision revision){
        LocalDate today=generator.today(revision),next=null;
        if(rule.state()==RuleState.ACTIVE){
            next=store.nextExpected(rule.id(),today);
            if(next==null&& !RecurrenceCalendar.LAST_DAY.equals(rule.generatedThrough())){
                LocalDate floor=rule.generatedThrough()==null?today:rule.generatedThrough().plusDays(1);if(floor.isBefore(today))floor=today;if(floor.isBefore(revision.validFrom()))floor=revision.validFrom();
                next=RecurrenceCalendar.next(revision.schedule(),floor);
            }
        }
        var s=revision.schedule();boolean pending=rule.state()==RuleState.ACTIVE&&(rule.generatedThrough()==null||rule.generatedThrough().isBefore(generator.horizon(revision)));
        return new RuleView(rule.id(),rule.workspaceId(),rule.name(),rule.state(),rule.version(),revision.version(),revision.kind(),revision.template(),s.frequency(),s.interval(),s.startDate(),s.endDate(),s.dayOfMonth(),s.timezone(),next,rule.generatedThrough(),pending,rule.pausedDay());
    }
    private OccurrenceView view(OccurrenceData data){var o=data.occurrence();var r=data.revision();OutcomeState status=o.state();if(status==OutcomeState.EXPECTED&&o.date().isBefore(generator.today(r)))status=OutcomeState.OVERDUE;
        return new OccurrenceView(o.id(),o.ruleId(),data.ruleName(),data.ruleState(),o.date(),o.ruleVersion(),o.version(),status,o.eventId(),o.reason(),r.schedule().timezone(),r.kind(),r.template(),r.summary().amount(),r.summary().direction());}
    public RuleView get(UUID w,UUID id){return tx.execute(s->{access.requireMember(w);var r=store.get(w,id);return view(r,store.revision(id,r.activeRevision()));});}
    public RulePage list(UUID w,RuleState state,Integer requested,String cursor){return tx.execute(s->{
        UUID actor=access.requireMember(w).actorId();int limit=CursorCodec.limit(requested);String scope="recurring-rules:"+actor+":"+w+":"+state+":id";
        UUID after=cursor==null?null:Identifiers.uuid(cursors.getObject().decode(scope,cursor));var all=store.rules(w,state,after,limit+1);boolean more=all.size()>limit;
        var data=all.subList(0,Math.min(limit,all.size()));return new RulePage(data.stream().map(d->view(d.rule(),d.revision())).toList(),more?cursors.getObject().encode(scope,data.getLast().rule().id().toString()):null);
    });}
    public RuleView create(UUID w,CreateRule input,RequestCommand intent){UUID id=command(w,intent,"RULE_CREATE",()->{
        if(store.ruleCount(w)>=RecurringGenerator.MAX_RULES)throw conflict("RECURRING_RULE_LIMIT");
        var schedule=new Schedule(input.frequency(),input.interval().value(),FinancialDates.day(input.startDate()),input.endDate()==null?null:FinancialDates.day(input.endDate()),input.dayOfMonth()==null?null:input.dayOfMonth().value(),input.timezone());
        LocalDate today=LocalDate.now(clock.withZone(ZoneId.of(schedule.timezone())));if(schedule.startDate().isBefore(today.minusDays(RecurringGenerator.INITIAL_BACKFILL_DAYS)))throw PlatformException.invalid("RECURRING_BACKFILL_LIMIT");
        var template=adapters.prepare(w,input.templateKind().name(),input.template());UUID key=UUID.randomUUID();
        var rule=new Rule(key,w,actor(),name(input.name()),RuleState.ACTIVE,1,1,null,null,null);
        var revision=new Revision(key,w,1,schedule.startDate(),null,schedule,input.templateKind(),template.value(),template.summary(),null);
        store.insert(rule,revision);generator.batch(rule);jobs.enqueue(rule);changed(actor(),"RULE_CREATED","RECURRING_RULE",key,1);return key;
    });return get(w,id);}
    public RuleView update(UUID w,UUID id,UpdateRule input,String etag){return tx.execute(s->{
        UUID actor=access.requireOwner(w).actorId();var old=store.get(w,id);EntityTags.check(etag,old.version());if(old.state()==RuleState.STOPPED)throw conflict("RULE_STOPPED");
        if(input.name==null&&input.templateKind==null&&input.template==null&&input.frequency==null&&input.interval==null&&input.startDate==null&&input.timezone==null&&!input.endPresent()&&!input.dayPresent())throw PlatformException.invalid("EMPTY_UPDATE");
        var prior=store.revision(id,old.activeRevision());var p=prior.schedule();
        var schedule=new Schedule(input.frequency==null?p.frequency():input.frequency,input.interval==null?p.interval():input.interval.value(),input.startDate==null?p.startDate():FinancialDates.day(input.startDate),input.endPresent()?(input.getEndDate()==null?null:FinancialDates.day(input.getEndDate())):p.endDate(),input.dayPresent()?(input.getDayOfMonth()==null?null:input.getDayOfMonth().value()):p.dayOfMonth(),input.timezone==null?p.timezone():input.timezone);
        var kind=input.templateKind==null?prior.kind():input.templateKind;var template=adapters.prepare(w,kind.name(),input.template==null?prior.template():input.template);
        LocalDate cutoff=generator.today(prior),newToday=LocalDate.now(clock.withZone(ZoneId.of(schedule.timezone())));if(newToday.isAfter(cutoff))cutoff=newToday;if(cutoff.equals(RecurrenceCalendar.LAST_DAY))throw PlatformException.invalid("INVALID_SCHEDULE");
        long version=old.version()+1;var updated=new Rule(id,w,old.ownerId(),input.name==null?old.name():name(input.name),old.state(),version,version,old.generatedThrough(),old.pausedDay(),old.stoppedDay());
        var revision=new Revision(id,w,version,cutoff.plusDays(1),null,schedule,kind,template.value(),template.summary(),reason(input.reason,false));
        store.revise(updated,revision,cutoff);generator.batch(store.get(w,id));jobs.enqueue(updated);changed(actor,"RULE_UPDATED","RECURRING_RULE",id,version);var result=store.get(w,id);return view(result,revision);
    });}
    public RuleView state(UUID w,UUID id,ChangeState input,RequestCommand intent){UUID result=command(w,intent,"RULE_STATE",()->{
        var old=store.get(w,id);EntityTags.check(intent.etag(),old.version());if(old.state()==RuleState.STOPPED)throw conflict("RULE_STOPPED");if(old.state()==input.state())throw conflict("RULE_STATE_UNCHANGED");
        boolean resume=old.state()==RuleState.PAUSED&&input.state()==RuleState.ACTIVE;
        if(resume&&input.missedDatesPolicy()==null)throw PlatformException.invalid("MISSED_DATES_POLICY_REQUIRED");if(!resume&&input.missedDatesPolicy()!=null)throw PlatformException.invalid("UNEXPECTED_MISSED_DATES_POLICY");
        var revision=store.revision(id,old.activeRevision());LocalDate today=generator.today(revision);
        if(resume){LocalDate from=old.pausedDay().plusDays(1),through=today.minusDays(1);if(!through.isBefore(from)){
            store.pauseWindow(id,from,through,input.missedDatesPolicy());
            if(input.missedDatesPolicy()==MissedDatesPolicy.SKIP)for(var occurrence:store.missedExpected(id,from,through)){
                store.outcome(occurrence,OutcomeState.SKIPPED,null,"Skipped when the rule resumed","RESUME_SKIPPED",actor());
                changed(actor(),"OCCURRENCE_SKIPPED","OCCURRENCE",occurrence.id(),occurrence.version()+1);
            }
        }}
        var next=new Rule(id,w,old.ownerId(),old.name(),input.state(),old.version()+1,old.activeRevision(),old.generatedThrough(),input.state()==RuleState.PAUSED?today:null,input.state()==RuleState.STOPPED?today:null);
        store.state(next);generator.batch(next);jobs.enqueue(next);changed(actor(),"RULE_STATE_CHANGED","RECURRING_RULE",id,next.version());return id;
    });return get(w,result);}
    public OccurrencePage occurrences(UUID w,String rawFrom,String rawTo,OutcomeState status,UUID rule,Integer requested,String cursor){return tx.execute(s->{
        UUID actor=access.requireMember(w).actorId();LocalDate today=LocalDate.now(clock.withZone(ZoneId.of(areas.get(w).timezone())));
        LocalDate from=rawFrom==null?today.withDayOfMonth(1):FinancialDates.day(rawFrom),to=rawTo==null?RecurrenceCalendar.plusDays(today,RecurringGenerator.HORIZON_DAYS):FinancialDates.day(rawTo);
        if(from.isAfter(to)||ChronoUnit.DAYS.between(from,to)>365)throw PlatformException.invalid("INVALID_DATE_RANGE");if(rule!=null)store.get(w,rule);
        int limit=CursorCodec.limit(requested);String scope="occurrences:"+actor+":"+w+":"+from+":"+to+":"+status+":"+rule+":date,id";
        LocalDate afterDate=null;UUID afterId=null;if(cursor!=null){var parts=cursors.getObject().decode(scope,cursor).split("\\|",-1);if(parts.length!=2)throw PlatformException.invalid("INVALID_CURSOR");afterDate=FinancialDates.day(parts[0]);afterId=Identifiers.uuid(parts[1]);}
        var all=store.occurrences(w,from,to,status,rule,afterDate,afterId,limit+1,clock.instant());boolean more=all.size()>limit;var data=all.subList(0,Math.min(limit,all.size()));
        return new OccurrencePage(data.stream().map(this::view).toList(),more?cursors.getObject().encode(scope,data.getLast().occurrence().date()+"|"+data.getLast().occurrence().id()):null,from,to,store.generationPending(w,clock.instant()),90);
    });}
    private OccurrenceView occurrence(UUID w,UUID id){return tx.execute(s->{access.requireMember(w);return view(store.occurrence(w,id));});}
    private OccurrenceData expected(UUID w,UUID id,RequestCommand intent){var d=store.occurrence(w,id);EntityTags.check(intent.etag(),d.occurrence().version());if(d.occurrence().state()!=OutcomeState.EXPECTED)throw conflict("OCCURRENCE_ALREADY_RESOLVED");return d;}
    public OccurrenceView post(UUID w,UUID id,PostOccurrence input,RequestCommand intent){UUID result=command(w,intent,"OCCURRENCE_POST",()->{
        var data=expected(w,id,intent);var old=data.occurrence();var revision=data.revision();if(data.ruleState()==RuleState.PAUSED)throw conflict("RULE_PAUSED");
        boolean existing=input.existingEventId()!=null,actual=input.actualInput()!=null&&!input.actualInput().isNull();if(existing==actual)throw PlatformException.invalid("ONE_ACTUAL_SOURCE_REQUIRED");
        UUID event;if(existing){event=input.existingEventId();if(store.eventUsed(w,event))throw conflict("OCCURRENCE_EVENT_USED");adapters.link(w,revision.kind().name(),revision.template(),event);}
        else event=adapters.post(w,intent.key(),revision.kind().name(),revision.template(),input.actualInput());
        store.outcome(old,OutcomeState.POSTED,event,null,existing?"LINKED":"POSTED",actor());changed(actor(),"OCCURRENCE_POSTED","OCCURRENCE",id,old.version()+1);return id;
    });return occurrence(w,result);}
    public OccurrenceView skip(UUID w,UUID id,OptionalReason input,RequestCommand intent){UUID result=command(w,intent,"OCCURRENCE_SKIP",()->{
        var old=expected(w,id,intent).occurrence();store.outcome(old,OutcomeState.SKIPPED,null,reason(input.reason(),false),"SKIPPED",actor());changed(actor(),"OCCURRENCE_SKIPPED","OCCURRENCE",id,old.version()+1);return id;
    });return occurrence(w,result);}
    public OccurrenceView reset(UUID w,UUID id,ResetOutcome input,RequestCommand intent){UUID result=command(w,intent,"OCCURRENCE_RESET",()->{
        var old=store.occurrence(w,id).occurrence();EntityTags.check(intent.etag(),old.version());if(old.state()==OutcomeState.EXPECTED)throw conflict("OCCURRENCE_NOT_RESOLVED");
        store.outcome(old,OutcomeState.EXPECTED,null,reason(input.reason(),true),"RESET",actor());changed(actor(),"OCCURRENCE_RESET","OCCURRENCE",id,old.version()+1);
        var rule=store.get(w,old.ruleId());generator.batch(rule);jobs.enqueue(rule,intent.key());return id;
    });return occurrence(w,result);}
}
