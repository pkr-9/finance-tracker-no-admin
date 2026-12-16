package com.tracker.finance.modules.recurring.application;

import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.recurring.application.RecurringStore.*;
import com.tracker.finance.modules.recurring.application.RecurringViews.*;
import java.time.*;
import org.springframework.stereotype.Component;

/** One checkpoint contains at most 100 expected dates and 100 due notices. Never posts money. */
@Component
public final class RecurringGenerator {
    public static final int HORIZON_DAYS=90, BATCH=100, MAX_RULES=100, INITIAL_BACKFILL_DAYS=366;
    private final RecurringStore store;private final OutboxWriter outbox;private final Clock clock;
    public RecurringGenerator(RecurringStore store,OutboxWriter outbox,Clock clock){this.store=store;this.outbox=outbox;this.clock=clock;}
    public LocalDate today(Revision revision){return LocalDate.now(clock.withZone(ZoneId.of(revision.schedule().timezone())));}
    public LocalDate horizon(Revision revision){return RecurrenceCalendar.plusDays(today(revision),HORIZON_DAYS);}
    public boolean batch(Rule rule) {
        CommandExecutor.requireTransaction();if(rule.state()==RuleState.PAUSED)return false;
        boolean more=false;
        if(rule.state()==RuleState.ACTIVE) {
            var current=store.revision(rule.id(),rule.activeRevision());LocalDate target=horizon(current);
            LocalDate through=rule.generatedThrough();int count=0;var pauses=store.pauses(rule.id());
            for(var revision:store.revisions(rule.id())) {
                if(through!=null&&through.equals(RecurrenceCalendar.LAST_DAY))break;
                LocalDate from=through==null?revision.validFrom():through.plusDays(1);
                if(from.isBefore(revision.validFrom()))from=revision.validFrom();
                LocalDate until=revision.validThrough()==null||revision.validThrough().isAfter(target)?target:revision.validThrough();
                if(from.isAfter(until))continue;
                LocalDate date=RecurrenceCalendar.next(revision.schedule(),from);
                while(date!=null&&!date.isAfter(until)) {
                    if(count==BATCH){more=true;break;}
                    LocalDate due=date;
                    boolean skipped=pauses.stream().anyMatch(p->p.policy()==MissedDatesPolicy.SKIP&&!due.isBefore(p.from())&&!due.isAfter(p.through()));
                    store.materialize(revision,date,skipped);through=date;count++;
                    date=date.equals(RecurrenceCalendar.LAST_DAY)?null:RecurrenceCalendar.next(revision.schedule(),date.plusDays(1));
                }
                if(more)break;
                through=until;
            }
            if(!more)through=target;
            if(through!=null)store.checkpoint(rule.id(),through);
        }
        var due=store.due(rule.id(),clock.instant(),BATCH);
        for(var id:due){outbox.append("OCCURRENCE_DUE",id,1,id);store.notified(id,clock.instant());}
        return more||due.size()==BATCH;
    }
}
