package com.tracker.finance.modules.recurring.application;

import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar.Schedule;
import com.tracker.finance.modules.recurring.application.RecurringViews.*;
import com.tracker.finance.shared.money.Money;
import tools.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;

/** All persistence operations require an existing transaction. HTTP callers authorize via WorkspaceAccess;
 * background callers must use backgroundRule, which locks and rechecks current verified ownership. */
public interface RecurringStore {
    record Rule(UUID id,UUID workspaceId,UUID ownerId,String name,RuleState state,long version,long activeRevision,
                LocalDate generatedThrough,LocalDate pausedDay,LocalDate stoppedDay) {}
    record Revision(UUID ruleId,UUID workspaceId,long version,LocalDate validFrom,LocalDate validThrough,
                    Schedule schedule,TemplateKind kind,JsonNode template,RecurringTemplateAdapter.Summary summary,String reason) {}
    record RuleData(Rule rule,Revision revision) {}
    record Occurrence(UUID id,UUID workspaceId,UUID ruleId,LocalDate date,long ruleVersion,OutcomeState state,
                      long version,UUID eventId,String reason,boolean cancelled) {}
    record OccurrenceData(Occurrence occurrence,Revision revision,String ruleName,RuleState ruleState) {}
    record Pause(LocalDate from,LocalDate through,MissedDatesPolicy policy) {}
    record Expected(Money income,Money expense,boolean complete) {}
    Rule get(UUID workspace,UUID id);
    Revision revision(UUID rule,long version);
    List<Revision> revisions(UUID rule);
    List<RuleData> rules(UUID workspace,RuleState state,UUID after,int limit);
    int ruleCount(UUID workspace);
    void insert(Rule rule,Revision revision);
    void revise(Rule next,Revision revision,LocalDate cutoff);
    void state(Rule next);
    OccurrenceData occurrence(UUID workspace,UUID id);
    List<OccurrenceData> occurrences(UUID workspace,LocalDate from,LocalDate to,OutcomeState status,UUID rule,
                                     LocalDate afterDate,UUID afterId,int limit,Instant now);
    boolean generationPending(UUID workspace,Instant now);
    LocalDate nextExpected(UUID rule,LocalDate today);
    boolean eventUsed(UUID workspace,UUID event);
    void outcome(Occurrence before,OutcomeState state,UUID event,String reason,String action,UUID actor);
    List<Pause> pauses(UUID rule);
    void pauseWindow(UUID rule,LocalDate from,LocalDate through,MissedDatesPolicy policy);
    List<Occurrence> missedExpected(UUID rule,LocalDate from,LocalDate through);
    void materialize(Revision revision,LocalDate date,boolean skipped);
    void checkpoint(UUID rule,LocalDate through);
    List<UUID> due(UUID rule,Instant now,int limit);
    void notified(UUID occurrence,Instant now);
    Optional<Rule> backgroundRule(UUID rule);
    record Poll(UUID ruleId,Instant dueAt) {}
    List<Poll> poll(Instant now,int limit);
    Instant nextNotice(UUID rule,Instant now);
    void checked(UUID rule,Instant nextCheck);
    Expected expected(UUID workspace,LocalDate from,LocalDate to,UUID account,Instant now);
    boolean linked(UUID workspace,UUID event);
}
