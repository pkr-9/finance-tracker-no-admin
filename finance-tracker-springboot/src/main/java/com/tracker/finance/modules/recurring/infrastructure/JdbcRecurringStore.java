package com.tracker.finance.modules.recurring.infrastructure;

import com.tracker.finance.modules.recurring.application.*;
import com.tracker.finance.modules.recurring.application.RecurringStore.*;
import com.tracker.finance.modules.recurring.application.RecurringViews.*;
import com.tracker.finance.modules.recurring.domain.RecurrenceCalendar.*;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public final class JdbcRecurringStore implements RecurringStore {
    private final JdbcTemplate jdbc;private final JsonMapper json;
    public JdbcRecurringStore(JdbcTemplate jdbc,JsonMapper json){this.jdbc=jdbc;this.json=json;}
    private static void tx(){CommandExecutor.requireTransaction();}
    private static PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This recurring item is not available.");}
    private static Timestamp stamp(Instant value){return Timestamp.from(value);}
    private Rule rule(ResultSet r)throws SQLException{return new Rule(r.getObject("id",UUID.class),r.getObject("workspace_id",UUID.class),r.getObject("owner_user_id",UUID.class),r.getString("name"),RuleState.valueOf(r.getString("state")),r.getLong("version"),r.getLong("active_revision"),r.getObject("generated_through",LocalDate.class),r.getObject("paused_day",LocalDate.class),r.getObject("stopped_day",LocalDate.class));}
    private Revision revision(ResultSet r)throws SQLException{return new Revision(r.getObject("rule_id",UUID.class),r.getObject("workspace_id",UUID.class),r.getLong("rule_version"),r.getObject("valid_from",LocalDate.class),r.getObject("valid_through",LocalDate.class),new Schedule(Frequency.valueOf(r.getString("frequency")),r.getInt("repeat_interval"),r.getObject("start_date",LocalDate.class),r.getObject("end_date",LocalDate.class),(Integer)r.getObject("day_of_month"),r.getString("timezone")),TemplateKind.valueOf(r.getString("template_kind")),json.readTree(r.getString("template")),new RecurringTemplateAdapter.Summary(r.getString("direction"),new Money(r.getBigDecimal("expected_amount")),r.getObject("account_id",UUID.class),r.getObject("category_id",UUID.class),r.getString("title")),r.getString("revision_reason"));}
    private Occurrence occurrence(ResultSet r)throws SQLException{return new Occurrence(r.getObject("id",UUID.class),r.getObject("workspace_id",UUID.class),r.getObject("rule_id",UUID.class),r.getObject("due_date",LocalDate.class),r.getLong("rule_version"),OutcomeState.valueOf(r.getString("state")),r.getLong("version"),r.getObject("event_id",UUID.class),r.getString("reason"),r.getBoolean("cancelled"));}
    private OccurrenceData occurrenceData(ResultSet r,int n)throws SQLException{return new OccurrenceData(occurrence(r),revision(r),r.getString("rule_name"),RuleState.valueOf(r.getString("rule_state")));}
    private static final String OCCURRENCE_SELECT="select o.*,v.*,v.reason as revision_reason,r.name as rule_name,r.state as rule_state from recurring_occurrences o join recurring_rules r on r.id=o.rule_id join recurring_revisions v on v.rule_id=o.rule_id and v.rule_version=o.rule_version ";
    public Rule get(UUID w,UUID id){tx();var list=jdbc.query("select * from recurring_rules where workspace_id=? and id=? for update",(r,n)->rule(r),w,id);if(list.isEmpty())throw missing();return list.getFirst();}
    public Revision revision(UUID id,long version){tx();return jdbc.queryForObject("select *,reason as revision_reason from recurring_revisions where rule_id=? and rule_version=?",(r,n)->revision(r),id,version);}
    public List<Revision> revisions(UUID id){tx();return jdbc.query("select *,reason as revision_reason from recurring_revisions where rule_id=? order by rule_version",(r,n)->revision(r),id);}
    public List<RuleData> rules(UUID w,RuleState state,UUID after,int limit){tx();return jdbc.query("select r.*,v.*,v.reason as revision_reason from recurring_rules r join recurring_revisions v on v.rule_id=r.id and v.rule_version=r.active_revision where r.workspace_id=?"+(state==null?"":" and r.state=?")+(after==null?"":" and r.id>?")+" order by r.id limit ?",(r,n)->new RuleData(rule(r),revision(r)),args(w,state==null?null:state.name(),after,limit));}
    private Object[] args(Object... values){return Arrays.stream(values).filter(Objects::nonNull).toArray();}
    public int ruleCount(UUID w){tx();return jdbc.queryForObject("select count(*) from recurring_rules where workspace_id=?",Integer.class,w);}
    private void insertRevision(Revision v){var s=v.schedule();var m=v.summary();jdbc.update("insert into recurring_revisions(rule_id,workspace_id,rule_version,valid_from,valid_through,frequency,repeat_interval,start_date,end_date,day_of_month,timezone,template_kind,template,direction,expected_amount,account_id,category_id,title,reason,actor_user_id) values (?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,(select owner_user_id from workspaces where id=?))",v.ruleId(),v.workspaceId(),v.version(),v.validFrom(),v.validThrough(),s.frequency().name(),s.interval(),s.startDate(),s.endDate(),s.dayOfMonth(),s.timezone(),v.kind().name(),json.writeValueAsString(v.template()),m.direction(),m.amount().value(),m.accountId(),m.categoryId(),m.title(),v.reason(),v.workspaceId());}
    public void insert(Rule r,Revision v){tx();jdbc.update("insert into recurring_rules(id,workspace_id,owner_user_id,name,label_actor_id) values (?,?,?,?,?)",r.id(),r.workspaceId(),r.ownerId(),r.name(),r.ownerId());insertRevision(v);}
    public void revise(Rule r,Revision v,LocalDate cutoff){tx();
        jdbc.update("update recurring_revisions set valid_through=? where rule_id=? and valid_through is null",cutoff,r.id());insertRevision(v);
        jdbc.update("update recurring_occurrences set cancelled=true,version=version+1,updated_at=current_timestamp where rule_id=? and due_date>? and state='EXPECTED' and not cancelled",r.id(),cutoff);
        int count=jdbc.update("update recurring_rules set label_actor_id=case when name is distinct from ? then (select owner_user_id from workspaces where id=?) else label_actor_id end,name=?,version=?,active_revision=?,generated_through=case when generated_through>? then ? else generated_through end,next_check_at=current_timestamp,updated_at=current_timestamp where workspace_id=? and id=? and version=?",r.name(),r.workspaceId(),r.name(),r.version(),r.activeRevision(),cutoff,cutoff,r.workspaceId(),r.id(),r.version()-1);
        if(count!=1)throw new PlatformException(412,"STALE_VERSION","Reload this rule before editing.");
    }
    public void state(Rule r){tx();int count=jdbc.update("update recurring_rules set state=?,version=?,paused_day=?,stopped_day=?,next_check_at=current_timestamp,updated_at=current_timestamp where workspace_id=? and id=? and version=?",r.state().name(),r.version(),r.pausedDay(),r.stoppedDay(),r.workspaceId(),r.id(),r.version()-1);
        if(count!=1)throw new PlatformException(412,"STALE_VERSION","Reload this rule before editing.");
        if(r.state()==RuleState.STOPPED)jdbc.update("update recurring_occurrences set cancelled=true,version=version+1,updated_at=current_timestamp where rule_id=? and due_date>? and state='EXPECTED' and not cancelled",r.id(),r.stoppedDay());
    }
    public OccurrenceData occurrence(UUID w,UUID id){tx();var list=jdbc.query(OCCURRENCE_SELECT+"where o.workspace_id=? and o.id=? and not o.cancelled for update of o",this::occurrenceData,w,id);if(list.isEmpty())throw missing();return list.getFirst();}
    public List<OccurrenceData> occurrences(UUID w,LocalDate from,LocalDate to,OutcomeState status,UUID rule,LocalDate afterDate,UUID afterId,int limit,Instant now){tx();
        var sql=new StringBuilder(OCCURRENCE_SELECT+"where o.workspace_id=? and o.due_date between ? and ? and not o.cancelled");var values=new ArrayList<Object>(List.of(w,from,to));
        if(rule!=null){sql.append(" and o.rule_id=?");values.add(rule);}
        if(status!=null){sql.append(" and o.state=?");values.add(status==OutcomeState.OVERDUE?"EXPECTED":status.name());
            if(status==OutcomeState.EXPECTED||status==OutcomeState.OVERDUE){sql.append(" and o.due_date ").append(status==OutcomeState.OVERDUE?"<":">=").append(" (?::timestamptz at time zone v.timezone)::date");values.add(stamp(now));}}
        if(afterDate!=null){sql.append(" and (o.due_date,o.id)>(?,?)");values.add(afterDate);values.add(afterId);}
        sql.append(" order by o.due_date,o.id limit ?");values.add(limit);return jdbc.query(sql.toString(),this::occurrenceData,values.toArray());
    }
    public boolean generationPending(UUID w,Instant now){tx();return jdbc.queryForObject("select exists(select 1 from recurring_rules r join recurring_revisions v on v.rule_id=r.id and v.rule_version=r.active_revision where r.workspace_id=? and r.state='ACTIVE' and (r.generated_through is null or r.generated_through<least(date '9999-12-31',(?::timestamptz at time zone v.timezone)::date+90)))",Boolean.class,w,stamp(now));}
    public LocalDate nextExpected(UUID rule,LocalDate today){tx();return jdbc.queryForObject("select min(due_date) from recurring_occurrences where rule_id=? and state='EXPECTED' and not cancelled and due_date>=?",LocalDate.class,rule,today);}
    public boolean eventUsed(UUID w,UUID id){tx();return jdbc.queryForObject("select exists(select 1 from recurring_occurrences where workspace_id=? and event_id=?)",Boolean.class,w,id);}
    public void outcome(Occurrence old,OutcomeState state,UUID event,String reason,String action,UUID actor){tx();
        int count=jdbc.update("update recurring_occurrences set state=?,event_id=?,reason=?,version=version+1,updated_at=current_timestamp where workspace_id=? and id=? and version=? and not cancelled",state.name(),event,reason,old.workspaceId(),old.id(),old.version());
        if(count!=1)throw new PlatformException(412,"STALE_VERSION","Reload this occurrence before changing it.");
        jdbc.update("insert into recurring_outcomes(id,workspace_id,occurrence_id,occurrence_version,action,actor_user_id,previous_event_id,event_id,reason) values (?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),old.workspaceId(),old.id(),old.version()+1,action,actor,old.eventId(),event,reason);
    }
    public List<Pause> pauses(UUID rule){tx();return jdbc.query("select * from recurring_pauses where rule_id=? order by from_date",(r,n)->new Pause(r.getObject("from_date",LocalDate.class),r.getObject("through_date",LocalDate.class),MissedDatesPolicy.valueOf(r.getString("missed_policy"))),rule);}
    public void pauseWindow(UUID rule,LocalDate from,LocalDate through,MissedDatesPolicy policy){tx();jdbc.update("insert into recurring_pauses(id,rule_id,from_date,through_date,missed_policy) values (?,?,?,?,?)",UUID.randomUUID(),rule,from,through,policy.name());}
    public List<Occurrence> missedExpected(UUID rule,LocalDate from,LocalDate through){tx();return jdbc.query("select * from recurring_occurrences where rule_id=? and due_date between ? and ? and state='EXPECTED' and not cancelled order by due_date for update",(r,n)->occurrence(r),rule,from,through);}
    public void materialize(Revision v,LocalDate date,boolean skipped){tx();
        jdbc.update("insert into recurring_occurrences(id,workspace_id,rule_id,due_date,rule_version,state,reason) values (?,?,?,?,?,?,?) on conflict(rule_id,due_date) do update set rule_version=excluded.rule_version,state=excluded.state,reason=excluded.reason,cancelled=false,version=recurring_occurrences.version+1,updated_at=current_timestamp where recurring_occurrences.state='EXPECTED' and recurring_occurrences.cancelled",UUID.randomUUID(),v.workspaceId(),v.ruleId(),date,v.version(),skipped?"SKIPPED":"EXPECTED",skipped?"Skipped by the resume policy":null);
    }
    public void checkpoint(UUID rule,LocalDate through){tx();jdbc.update("update recurring_rules set generated_through=? where id=?",through,rule);}
    public List<UUID> due(UUID rule,Instant now,int limit){tx();return jdbc.queryForList("select o.id from recurring_occurrences o join recurring_revisions v on v.rule_id=o.rule_id and v.rule_version=o.rule_version where o.rule_id=? and o.state='EXPECTED' and not o.cancelled and o.notified_at is null and o.due_date<=(?::timestamptz at time zone v.timezone)::date order by o.due_date,o.id limit ?",UUID.class,rule,stamp(now),limit);}
    public void notified(UUID id,Instant now){tx();jdbc.update("update recurring_occurrences set notified_at=? where id=?",stamp(now),id);}
    public Optional<Rule> backgroundRule(UUID id){tx();
        var hints=jdbc.queryForList("select r.workspace_id,w.owner_user_id from recurring_rules r join workspaces w on w.id=r.workspace_id where r.id=?",id);if(hints.isEmpty())return Optional.empty();var hint=hints.getFirst();
        var users=jdbc.queryForList("select status,email_verified_at from identity_users where id=? for update",hint.get("owner_user_id"));
        if(users.isEmpty()||!"ACTIVE".equals(users.getFirst().get("status"))||users.getFirst().get("email_verified_at")==null)return Optional.empty();
        var areas=jdbc.queryForList("select status,owner_user_id from workspaces where id=? for update",hint.get("workspace_id"));
        if(areas.isEmpty()||!"ACTIVE".equals(areas.getFirst().get("status"))||!hint.get("owner_user_id").equals(areas.getFirst().get("owner_user_id")))return Optional.empty();
        if(jdbc.queryForObject("select count(*) from memberships where workspace_id=? and user_id=? and role='OWNER' and status='ACTIVE'",Integer.class,hint.get("workspace_id"),hint.get("owner_user_id"))!=1)return Optional.empty();
        return Optional.of(get((UUID)hint.get("workspace_id"),id));
    }
    public List<Poll> poll(Instant now,int limit){tx();return jdbc.query("select id,next_check_at from recurring_rules where state<>'PAUSED' and next_check_at<=? order by next_check_at,id limit ? for update skip locked",(r,n)->new Poll(r.getObject("id",UUID.class),r.getTimestamp("next_check_at").toInstant()),stamp(now),limit);}
    public void checked(UUID rule,Instant next){tx();jdbc.update("update recurring_rules set next_check_at=? where id=?",stamp(next),rule);}
    public Instant nextNotice(UUID rule,Instant now){tx();return jdbc.queryForObject("select min(o.due_date::timestamp at time zone v.timezone) from recurring_occurrences o join recurring_revisions v on v.rule_id=o.rule_id and v.rule_version=o.rule_version where o.rule_id=? and o.state='EXPECTED' and not o.cancelled and o.notified_at is null and (o.due_date::timestamp at time zone v.timezone)>?",(r,n)->r.getTimestamp(1)==null?null:r.getTimestamp(1).toInstant(),rule,stamp(now));}
    public Expected expected(UUID w,LocalDate from,LocalDate to,UUID account,Instant now){tx();
        var totals=jdbc.queryForMap("select coalesce(sum(case when v.direction='INCOME' then v.expected_amount else 0 end),0) income,coalesce(sum(case when v.direction='EXPENSE' then v.expected_amount else 0 end),0) expense from recurring_occurrences o join recurring_rules r on r.id=o.rule_id join recurring_revisions v on v.rule_id=o.rule_id and v.rule_version=o.rule_version where o.workspace_id=? and o.due_date between ? and ? and o.state='EXPECTED' and not o.cancelled and r.state<>'PAUSED'"+(account==null?"":" and v.account_id=?"),args(w,from,to,account));
        boolean partial=jdbc.queryForObject("select exists(select 1 from recurring_rules r join recurring_revisions v on v.rule_id=r.id where r.workspace_id=? and r.state='ACTIVE' and v.start_date<=? and v.valid_from<=? and (v.valid_through is null or v.valid_through>=?) and (v.end_date is null or v.end_date>=?) and (r.generated_through is null or r.generated_through<least(?,coalesce(v.end_date,?),coalesce(v.valid_through,?)))"+(account==null?"":" and v.account_id=?")+")",Boolean.class,args(w,to,to,from,from,to,to,to,account));
        return new Expected(new Money((java.math.BigDecimal)totals.get("income")),new Money((java.math.BigDecimal)totals.get("expense")),!partial);
    }
    public boolean linked(UUID w,UUID event){return eventUsed(w,event);}
}
