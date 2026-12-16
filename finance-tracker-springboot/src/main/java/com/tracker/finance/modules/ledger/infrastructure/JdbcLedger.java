package com.tracker.finance.modules.ledger.infrastructure;

import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.EntityTags;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class JdbcLedger implements LedgerWriter,LedgerRead,LedgerCapacity {
    private final JdbcTemplate jdbc;
    private final WorkspaceAccess access;
    private final AuditWriter audit;
    private final OutboxWriter outbox;
    private final Clock clock;
    private final FinancialReferences references;
    private final org.springframework.beans.factory.ObjectProvider<LedgerConsumptionObserver> observers;
    public JdbcLedger(JdbcTemplate jdbc,WorkspaceAccess access,AuditWriter audit,OutboxWriter outbox,Clock clock,FinancialReferences references,org.springframework.beans.factory.ObjectProvider<LedgerConsumptionObserver> observers){this.observers=observers;this.jdbc=jdbc;this.access=access;this.audit=audit;this.outbox=outbox;this.clock=clock;this.references=references;}
    private static PlatformException conflict(String code){return new PlatformException(409,code,"This change is not available. Review the saved records and limits.");}
    private static PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This resource is not available.");}
    private Map<String,Object> row(String table,UUID w,UUID id){
        var rows=jdbc.queryForList("select * from "+table+" where workspace_id=? and id=? for update",w,id);
        if(rows.isEmpty())throw missing();return rows.getFirst();
    }
    private UUID authorize(Collection<UUID> areas){
        CommandExecutor.requireTransaction();UUID actor=null;
        for(UUID w:areas.stream().distinct().sorted().toList()){
            var grant=access.requireOwner(w);actor=grant.actorId();
            if(areas.stream().distinct().count()>1&&"HOUSEHOLD".equals(grant.kind()))throw conflict("PRIVATE_TRANSFER_ONLY");
        }return actor;
    }
    private UUID authorizeDrafts(List<Draft> drafts) {
        CommandExecutor.requireTransaction();
        if(drafts.size()!=1)return authorize(drafts.stream().map(Draft::workspaceId).toList());
        var draft=drafts.getFirst();
        if(Set.of(Kind.HOUSEHOLD_EXPENSE,Kind.HOUSEHOLD_REFUND,Kind.CONTRIBUTION,Kind.ALLOWANCE_TRANSFER,Kind.SETTLEMENT,Kind.SETTLEMENT_REVERSAL).contains(draft.kind())) {
            var grant=draft.kind()==Kind.ALLOWANCE_TRANSFER?access.requireOwner(draft.workspaceId()):access.requireWritable(draft.workspaceId());
            if(!"HOUSEHOLD".equals(grant.kind()))throw conflict("HOUSEHOLD_REQUIRED");
            return grant.actorId();
        }
        var grant=access.requireOwner(draft.workspaceId());
        if(Set.of(Kind.RECEIPT,Kind.WITHHOLDING_ONLY).contains(draft.kind()) && !"FREELANCE".equals(grant.kind()))throw conflict("FREELANCE_REQUIRED");
        if(Set.of(Kind.FUNDING_OUT,Kind.FUNDING_IN).contains(draft.kind())&&"HOUSEHOLD".equals(grant.kind()))throw conflict("PRIVATE_FUNDING_REQUIRED");
        return grant.actorId();
    }
    private void capacity(UUID w,int count,UUID reservation,boolean closure){
        int active=jdbc.queryForObject("select active_event_count from usage_counters where workspace_id=? for update",Integer.class,w);
        int reserved=jdbc.queryForObject("select coalesce(sum(reserved_event_count-consumed_count),0) from capacity_reservations where workspace_id=? and expires_at>?",Integer.class,w,java.sql.Timestamp.from(clock.instant()));
        if(reservation!=null){
            var r=row("capacity_reservations",w,reservation);
            if(!((java.sql.Timestamp)r.get("expires_at")).toInstant().isAfter(clock.instant())||(Integer)r.get("reserved_event_count")-(Integer)r.get("consumed_count")<count)throw conflict("RESERVATION_UNAVAILABLE");
            jdbc.update("update capacity_reservations set consumed_count=consumed_count+? where workspace_id=? and id=?",count,w,reservation);
            reserved-=count;
        }
        if(active+reserved+count>(closure?11000:10000))throw conflict("EVENT_LIMIT");
        jdbc.update("update usage_counters set active_event_count=active_event_count+? where workspace_id=?",count,w);
    }
    @Override public void reserve(UUID w,UUID reservation,int count,Instant until){
        authorize(List.of(w));
        if(count<1||count>2000||until==null||!until.isAfter(clock.instant())||until.isAfter(clock.instant().plus(Duration.ofHours(24))))throw PlatformException.invalid("INVALID_RESERVATION");
        var existing=jdbc.queryForList("select * from capacity_reservations where id=?",reservation);
        if(!existing.isEmpty()){
            var r=existing.getFirst();if(!w.equals(r.get("workspace_id"))||count!=(Integer)r.get("reserved_event_count")||!until.equals(((java.sql.Timestamp)r.get("expires_at")).toInstant()))throw conflict("RESERVATION_CONFLICT");return;
        }
        capacity(w,count,null,false);jdbc.update("update usage_counters set active_event_count=active_event_count-? where workspace_id=?",count,w);
        jdbc.update("insert into capacity_reservations(id,workspace_id,reserved_event_count,expires_at) values(?,?,?,?)",reservation,w,count,java.sql.Timestamp.from(until));
    }
    @Override public void release(UUID w,UUID reservation){authorize(List.of(w));jdbc.update("delete from capacity_reservations where workspace_id=? and id=?",w,reservation);}
    @Override public Money position(UUID w,UUID account,LocalDate date){
        CommandExecutor.requireTransaction();access.requireMember(w);row("accounts",w,account);
        return new Money(jdbc.queryForObject("select coalesce(sum(signed_amount),0) from account_postings where workspace_id=? and account_id=? and effective_date<=?",java.math.BigDecimal.class,w,account,date));
    }
    private void validate(Draft draft,UUID previousRevision){
        String zone=jdbc.queryForObject("select timezone from workspaces where id=?",String.class,draft.workspaceId());
        if(draft.date().isAfter(FinancialDates.today(clock,ZoneId.of(zone)))||draft.date().getYear()<1||draft.date().getYear()>9999)throw PlatformException.invalid("INVALID_ACTUAL_DATE");
        for(var p:draft.postings().stream().sorted(Comparator.comparing(Posting::accountId)).toList()){
            var account=row("accounts",draft.workspaceId(),p.accountId());
            boolean retained=previousRevision!=null&&jdbc.queryForObject("select count(*) from account_postings where revision_id=? and account_id=? and reversal_of is null",Integer.class,previousRevision,p.accountId())>0;
            if((Boolean)account.get("archived")&&!retained)throw conflict("ACCOUNT_ARCHIVED");
            if(draft.kind()!=Kind.OPENING&&draft.date().isBefore(((java.sql.Date)account.get("opening_date")).toLocalDate()))throw conflict("BEFORE_ACCOUNT_OPENING");
            if(draft.kind()==Kind.OPENING){
                LocalDate first=jdbc.queryForObject("select min(p.effective_date) from account_postings p join financial_events e on e.id=p.event_id where p.workspace_id=? and p.account_id=? and e.kind<>'OPENING'",LocalDate.class,draft.workspaceId(),p.accountId());
                if(first!=null&&draft.date().isAfter(first))throw conflict("OPENING_AFTER_ACTIVITY");
                if(previousRevision==null&&account.get("opening_event_id")!=null)throw conflict("OPENING_EXISTS");
            }
        }
        for(var e:draft.effects()){
            var category=row("categories",draft.workspaceId(),e.categoryId());
            boolean retained=previousRevision!=null&&jdbc.queryForObject("select count(*) from report_effects where revision_id=? and category_id=? and reversal_of is null",Integer.class,previousRevision,e.categoryId())>0;
            if((Boolean)category.get("archived")&&!retained&&draft.kind()!=Kind.REFUND&&draft.kind()!=Kind.HOUSEHOLD_REFUND)throw conflict("CATEGORY_ARCHIVED");
            if(!category.get("applicable_type").equals((draft.kind()==Kind.INCOME || draft.kind()==Kind.RECEIPT)?"INCOME":"EXPENSE"))throw PlatformException.invalid("CATEGORY_TYPE_MISMATCH");
        }
    }
    @Override public List<Written> post(UUID command,String source,List<Draft> drafts,UUID reservation){
        return post(command,source,drafts,reservation,null);
    }
    @Override public List<Written> postExplained(UUID command,String source,List<Draft> drafts,String reason){
        return post(command,source,drafts,null,LedgerRules.reason(reason));
    }
    private List<Written> post(UUID command,String source,List<Draft> drafts,UUID reservation,String reason){
        LedgerRules.group(drafts);UUID actor=authorizeDrafts(drafts);
        if(!Set.of("MANUAL","CSV","RECURRING","MIGRATED").contains(source))throw PlatformException.invalid("INVALID_SOURCE");
        if(reservation!=null&&drafts.size()!=1)throw PlatformException.invalid("INVALID_RESERVATION");
        UUID group=UUID.randomUUID();List<Written> written=new ArrayList<>();
        for(var draft:drafts){
            validate(draft,null);capacity(draft.workspaceId(),1,reservation,Set.of(Kind.REFUND,Kind.HOUSEHOLD_REFUND,Kind.SETTLEMENT,Kind.SETTLEMENT_REVERSAL).contains(draft.kind()));UUID event=UUID.randomUUID();
            jdbc.update("insert into financial_events(id,workspace_id,kind,creator_user_id,source,command_id,operation_group_id) values(?,?,?,?,?,?,?)",event,draft.workspaceId(),draft.kind().name(),actor,source,command,group);
            written.add(append(draft,event,1,actor,reason,false));
        }
        notifyConsumption(written);return List.copyOf(written);
    }
    @Override public List<Written> correct(List<Change> changes,String reason){return revise(changes,LedgerRules.reason(reason),false,false);}
    @Override public List<Written> correctHousehold(Change change,String reason){
        if(change.replacement()==null||change.replacement().kind()!=Kind.HOUSEHOLD_EXPENSE)throw PlatformException.invalid("INVALID_SHARED_CORRECTION");
        return revise(List.of(change),LedgerRules.reason(reason),false,true);
    }
    @Override public List<Written> voidGroup(List<Change> changes,String reason){return revise(changes,LedgerRules.reason(reason),true,false);}
    @Override public List<Written> voidHousehold(Change change,String reason){return revise(List.of(change),LedgerRules.reason(reason),true,true);}
    private List<Written> revise(List<Change> changes,String reason,boolean voiding,boolean household){
        if(changes.isEmpty()||changes.size()>2||changes.stream().map(Change::eventId).distinct().count()!=changes.size())throw PlatformException.invalid("INVALID_LEDGER_GROUP");
        if(!voiding)LedgerRules.group(changes.stream().map(Change::replacement).toList());
        UUID actor=household?access.requireWritable(changes.getFirst().workspaceId()).actorId():authorize(changes.stream().map(Change::workspaceId).toList());List<Written> result=new ArrayList<>();
        Set<UUID> ids=new HashSet<>(changes.stream().map(Change::eventId).toList());
        for(var change:changes.stream().sorted(Comparator.comparing(Change::eventId)).toList()){
            var event=row("financial_events",change.workspaceId(),change.eventId());long version=((Number)event.get("version")).longValue();
            if(household&&(!Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND","CONTRIBUTION","ALLOWANCE_TRANSFER").contains(event.get("kind"))||!"HOUSEHOLD".equals(access.requireWritable(change.workspaceId()).kind())||!actor.equals(event.get("creator_user_id"))&&!"OWNER".equals(access.requireWritable(change.workspaceId()).role())))
                throw new PlatformException(403,"AUTHOR_REQUIRED","Only the author or household owner may correct this shared entry.");
            EntityTags.check(EntityTags.of(change.expectedVersion()),version);
            if(household&&"ALLOWANCE_TRANSFER".equals(event.get("kind")))access.requireOwner(change.workspaceId());
            if(!"POSTED".equals(event.get("state")))throw conflict("EVENT_VOIDED");
            var group=jdbc.queryForList("select id from financial_events where operation_group_id=?",UUID.class,event.get("operation_group_id"));
            if(!ids.equals(new HashSet<>(group)))throw conflict("COMPLETE_GROUP_REQUIRED");
            if(voiding&&"OPENING".equals(event.get("kind")))throw conflict("OPENING_CANNOT_VOID");
            references.requireClear(change.workspaceId(),change.eventId(),household?(voiding?FinancialReferencePolicy.Action.HOUSEHOLD_VOID:FinancialReferencePolicy.Action.HOUSEHOLD_CORRECT):voiding?FinancialReferencePolicy.Action.VOID:FinancialReferencePolicy.Action.CORRECT);
            UUID old=(UUID)event.get("current_revision_id");
            Draft draft=change.replacement();
            if(voiding){var r=jdbc.queryForMap("select * from event_revisions where id=?",old);draft=new Draft(change.workspaceId(),Kind.valueOf((String)event.get("kind")),((java.sql.Date)r.get("effective_date")).toLocalDate(),(String)r.get("title"),(String)r.get("notes"),new Money((java.math.BigDecimal)r.get("amount")),List.of(),List.of());}
            else {
                boolean basicReclassification=Set.of("INCOME","EXPENSE").contains(event.get("kind"))&&Set.of(Kind.INCOME,Kind.EXPENSE).contains(draft.kind());
                basicReclassification=basicReclassification||Set.of("EXPENSE","FUNDING_OUT").contains(event.get("kind"))&&Set.of(Kind.EXPENSE,Kind.FUNDING_OUT).contains(draft.kind())||Set.of("INCOME","FUNDING_IN").contains(event.get("kind"))&&Set.of(Kind.INCOME,Kind.FUNDING_IN).contains(draft.kind());
                if(!draft.workspaceId().equals(change.workspaceId())||!draft.kind().name().equals(event.get("kind"))&&!basicReclassification)throw PlatformException.invalid("EVENT_KIND_IMMUTABLE");
                if(draft.kind()==Kind.OPENING&&!draft.postings().getFirst().accountId().equals(jdbc.queryForObject("select account_id from account_postings where revision_id=? and reversal_of is null",UUID.class,old)))throw PlatformException.invalid("OPENING_ACCOUNT_IMMUTABLE");
                validate(draft,old);
            }
            var next=append(draft,change.eventId(),version+1,actor,reason,voiding);
            reverse("account_postings",change.workspaceId(),change.eventId(),old,next.revisionId());
            reverse("report_effects",change.workspaceId(),change.eventId(),old,next.revisionId());
            if(voiding)jdbc.update("update usage_counters set active_event_count=active_event_count-1 where workspace_id=?",change.workspaceId());
            result.add(next);
        }notifyConsumption(result);return List.copyOf(result);
    }
    private void notifyConsumption(List<Written> written){
        var periods=new HashSet<LedgerConsumptionObserver.Period>();
        for(var v:written)jdbc.query("""
            select distinct date_trunc('month',effective_date)::date as month from report_effects
            where workspace_id=? and effect_type='CONSUMPTION' and (revision_id=? or event_id in (
              select sibling.source_event_id from event_links changed join event_links sibling
                on sibling.workspace_id=changed.workspace_id and sibling.target_event_id=changed.target_event_id
              where changed.workspace_id=? and changed.source_event_id=?
                and changed.link_type='REFUND_OF' and sibling.link_type='REFUND_OF'))
            """,r->{periods.add(new LedgerConsumptionObserver.Period(v.workspaceId(),YearMonth.from(r.getObject("month",LocalDate.class))));},v.workspaceId(),v.revisionId(),v.workspaceId(),v.eventId());
        if(!periods.isEmpty())observers.orderedStream().forEach(observer->observer.changed(Set.copyOf(periods)));
    }
    private void reverse(String table,UUID w,UUID event,UUID old,UUID next){
        String columns=table.equals("account_postings")?"account_id":"category_id,effect_type,account_id";
        jdbc.update("insert into "+table+"(id,workspace_id,event_id,revision_id,"+columns+",signed_amount,effective_date,reversal_of) select gen_random_uuid(),workspace_id,event_id,?,"+columns+",-signed_amount,effective_date,id from "+table+" where workspace_id=? and event_id=? and revision_id=? and reversal_of is null",next,w,event,old);
    }
    private Written append(Draft draft,UUID event,long version,UUID actor,String reason,boolean voiding){
        UUID revision=UUID.randomUUID(),w=draft.workspaceId();
        jdbc.update("insert into event_revisions(id,workspace_id,event_id,revision_no,effective_date,title,notes,amount,reason,actor_user_id,kind) values(?,?,?,?,?,?,?,?,?,?,?)",revision,w,event,version,draft.date(),draft.title(),draft.notes(),draft.amount().value(),reason,actor,draft.kind().name());
        for(var p:draft.postings())jdbc.update("insert into account_postings(id,workspace_id,account_id,event_id,revision_id,signed_amount,effective_date) values(?,?,?,?,?,?,?)",UUID.randomUUID(),w,p.accountId(),event,revision,p.amount().value(),draft.date());
        for(var e:draft.effects()){
            UUID account=e.accountId();
            if(account==null&&Set.of(Kind.INCOME,Kind.EXPENSE,Kind.REFUND).contains(draft.kind()))account=draft.postings().getFirst().accountId();
            jdbc.update("insert into report_effects(id,workspace_id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,account_id) values(?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),w,event,revision,e.categoryId(),e.type(),e.amount().value(),draft.date(),account);
        }
        jdbc.update("update financial_events set current_revision_id=?,version=?,state=?,kind=?,updated_at=current_timestamp where workspace_id=? and id=?",revision,version,voiding?"VOIDED":"POSTED",draft.kind().name(),w,event);
        if(draft.kind()==Kind.OPENING)jdbc.update("update accounts set opening_event_id=?,opening_date=? where workspace_id=? and id=?",event,draft.date(),w,draft.postings().getFirst().accountId());
        for(UUID account:draft.postings().stream().map(Posting::accountId).toList())jdbc.update("update accounts set version=version+1,updated_at=current_timestamp where workspace_id=? and id=?",w,account);
        // A void or changed account must also invalidate positions on the previous revision's accounts.
        if(version>1)jdbc.update("update accounts set version=version+1,updated_at=current_timestamp where workspace_id=? and id in (select p.account_id from account_postings p join event_revisions r on r.id=p.revision_id where p.event_id=? and r.revision_no=? and p.reversal_of is null)",w,event,version-1);
        audit.append(actor,voiding?"LEDGER_VOIDED":"LEDGER_POSTED",new ResourceReference("FINANCIAL_EVENT",event),UUID.randomUUID());
        outbox.append(voiding?"LEDGER_VOIDED":"LEDGER_POSTED",event,version,event);
        return new Written(w,event,revision,version);
    }
}
