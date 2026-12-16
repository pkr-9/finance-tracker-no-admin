package com.tracker.finance.modules.ledger.application;
import static com.tracker.finance.modules.ledger.application.TransactionViews.*;
import static com.tracker.finance.modules.ledger.application.FinanceTransactionService.*;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public final class TransactionQueries {
    private final FinanceTransactionService service;private final ObjectProvider<CursorCodec> cursors;
    public TransactionQueries(FinanceTransactionService service,ObjectProvider<CursorCodec> cursors){this.service=service;this.cursors=cursors;}
    public record Filters(String from,String to,UUID accountId,UUID categoryId,String type,String q,String source,UUID participantId,UUID clientId,Integer limit,String cursor,LedgerReportRead.Measure reportMeasure) {}
    public TransactionPage list(UUID w,Filters f){return service.tx.execute(s->{
        UUID actor=service.access.requireMember(w).actorId();int limit=CursorCodec.limit(f.limit());
        if(f.clientId()!=null){
            if(!"FREELANCE".equals(service.access.requireMember(w).kind()))throw PlatformException.invalid("FILTER_NOT_AVAILABLE");
            if(!service.jdbc.queryForObject("select exists(select 1 from freelance_clients where workspace_id=? and id=?)",Boolean.class,w,f.clientId()))throw missing();
        }
        LocalDate today=FinancialDates.today(service.clock,ZoneId.of(service.jdbc.queryForObject("select timezone from workspaces where id=?",String.class,w)));
        LocalDate from=f.from()==null?today.withDayOfMonth(1):FinancialDates.day(f.from()),to=f.to()==null?today.withDayOfMonth(today.lengthOfMonth()):FinancialDates.day(f.to());
        if(from.isAfter(to)||ChronoUnit.DAYS.between(from,to)>365)throw PlatformException.invalid("INVALID_DATE_RANGE");
        if(f.q()!=null&&f.q().length()>100)throw PlatformException.invalid("SEARCH_TOO_LONG");
        if(f.type()!=null&&!Arrays.stream(LedgerWriter.Kind.values()).map(Enum::name).toList().contains(f.type()))throw PlatformException.invalid("INVALID_TYPE");
        if(f.source()!=null&&!Set.of("MANUAL","CSV","RECURRING","MIGRATED").contains(f.source()))throw PlatformException.invalid("INVALID_SOURCE");
        // Match the full revision key. This lets PostgreSQL bound the revision
        // scan by workspace and date and look up each event by its primary key
        // even when a reused plan underestimates a common title search.
        StringBuilder sql=new StringBuilder("select e.*,r.effective_date,r.title,r.amount"
                +(f.reportMeasure()==null?"":",report.contribution")
                +" from financial_events e join event_revisions r on r.workspace_id=e.workspace_id"
                +" and r.event_id=e.id and r.id=e.current_revision_id");
        List<Object> args=new ArrayList<>();
        if(f.reportMeasure()!=null){
            sql.append(" join (select event_id,sum(amount) as contribution from ledger_report_contributions where workspace_id=? and effective_date between ? and ? and report_scope=? and measure=?");
            args.addAll(List.of(w,from,to,f.accountId()==null?"AREA":"ACCOUNT",f.reportMeasure().name()));
            if(f.accountId()!=null){sql.append(" and account_id=?");args.add(f.accountId());}
            if(f.categoryId()!=null){sql.append(" and category_id=?");args.add(f.categoryId());}
            sql.append(" group by event_id having sum(amount)<>0) report on report.event_id=e.id");
        }
        sql.append(" where e.workspace_id=? and r.effective_date between ? and ?");args.addAll(List.of(w,from,to));
        if(f.accountId()!=null){service.row("accounts",w,f.accountId());sql.append(" and exists(select 1 from account_postings p where p.revision_id=r.id and p.account_id=? and (p.reversal_of is null or e.state='VOIDED'))");args.add(f.accountId());}
        if(f.categoryId()!=null){service.row("categories",w,f.categoryId());sql.append(" and exists(select 1 from report_effects p where p.revision_id=r.id and p.category_id=? and (p.reversal_of is null or e.state='VOIDED'))");args.add(f.categoryId());}
        if(f.participantId()!=null){service.sharedDetails.getObject().requireParticipant(w,f.participantId());sql.append(" and exists(select 1 from ledger_household_participants hp where hp.workspace_id=e.workspace_id and hp.event_id=e.id and hp.revision_id=e.current_revision_id and hp.participant_id=?)");args.add(f.participantId());}
        if(f.clientId()!=null){
            sql.append(" ").append("""
                and (exists(select 1 from current_invoice_allocations a join invoices i on i.id=a.invoice_id
                  where a.workspace_id=e.workspace_id and a.event_id=e.id and i.client_id=?)
                or exists(select 1 from current_claim_allocations a join reimbursement_claims c on c.id=a.claim_id
                  where a.workspace_id=e.workspace_id and a.event_id=e.id and c.client_id=?)
                or exists(select 1 from business_classifications c where c.workspace_id=e.workspace_id and c.client_id=?
                  and (c.event_id=e.id or c.event_id in(select target_event_id from event_links
                    where workspace_id=e.workspace_id and source_event_id=e.id and link_type='REFUND_OF'))))
                """);
            args.add(f.clientId());args.add(f.clientId());args.add(f.clientId());
        }
        if(f.type()!=null){sql.append(" and e.kind=?");args.add(f.type());}
        if(f.source()!=null){sql.append(" and e.source=?");args.add(f.source());}
        if(f.q()!=null){sql.append(" and r.title ilike ? escape '!'");args.add("%"+f.q().replace("!","!!").replace("%","!%").replace("_","!_")+"%");}
        String scope="transactions:"+actor+":"+args.toString()+":date,id:desc";
        if(f.cursor()!=null){String[] position=cursors.getObject().decode(scope,f.cursor()).split("\\|",-1);if(position.length!=2)throw PlatformException.invalid("INVALID_CURSOR");sql.append(" and (r.effective_date,e.id)<(?,?)");args.add(FinancialDates.day(position[0]));args.add(Identifiers.uuid(position[1]));}
        sql.append(" order by r.effective_date desc,e.id desc limit ?");args.add(limit+1);
        var rows=service.jdbc.queryForList(sql.toString(),args.toArray());boolean more=rows.size()>limit;var page=rows.subList(0,Math.min(limit,rows.size()));
        var items=page.stream().map(e->{UUID revision=(UUID)e.get("current_revision_id");var effects=service.effects(revision);var category=effects.isEmpty()?null:new Display(effects.getFirst().categoryId(),effects.getFirst().categoryName());
            return new Summary((UUID)e.get("id"),(String)e.get("kind"),(String)e.get("state"),date(e,"effective_date"),(String)e.get("title"),money(e,"amount"),"INR",category,service.postings(revision).stream().map(p->new Display(p.accountId(),p.accountName())).distinct().toList(),(String)e.get("source"),version(e),f.reportMeasure()==null?null:money(e,"contribution"));}).toList();
        String next=more?cursors.getObject().encode(scope,date(page.getLast(),"effective_date")+"|"+page.getLast().get("id")):null;
        return new TransactionPage(items,next,from,to);
    });}
    public History history(UUID w,UUID id,Integer requested,String cursor){return service.tx.execute(s->{
        UUID actor=service.access.requireMember(w).actorId();service.event(w,id);int limit=CursorCodec.limit(requested);String scope="history:"+actor+":"+w+":"+id+":revision:desc";
        long before=Long.MAX_VALUE;if(cursor!=null){try{before=Long.parseLong(cursors.getObject().decode(scope,cursor));}catch(NumberFormatException ex){throw PlatformException.invalid("INVALID_CURSOR");}}
        var rows=service.jdbc.queryForList("select r.*,coalesce(u.display_name,'Former member') as display_name from event_revisions r left join identity_users u on u.id=r.actor_user_id where r.workspace_id=? and r.event_id=? and r.revision_no<? order by r.revision_no desc limit ?",w,id,before,limit+1);
        boolean more=rows.size()>limit;var items=rows.subList(0,Math.min(limit,rows.size())).stream().map(r->new Revision((UUID)r.get("id"),((Number)r.get("revision_no")).longValue(),(String)r.get("kind"),date(r,"effective_date"),(String)r.get("title"),(String)r.get("notes"),new Money((java.math.BigDecimal)r.get("amount")),(String)r.get("reason"),((java.sql.Timestamp)r.get("recorded_at")).toInstant(),(String)r.get("display_name"),service.postings((UUID)r.get("id")),service.effects((UUID)r.get("id")),service.sharedDetails.getIfAvailable()==null?null:service.sharedDetails.getObject().revision(w,id,(UUID)r.get("id")))).toList();
        return new History(items,more?cursors.getObject().encode(scope,Long.toString(items.getLast().version())):null);
    });}
}
