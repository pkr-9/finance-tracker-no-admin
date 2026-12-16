package com.tracker.finance.modules.ledger.application;

import static com.tracker.finance.modules.ledger.application.AccountViews.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class AccountService {
    private final JdbcTemplate jdbc;
    private final WorkspaceAccess access;
    private final LedgerWriter writer;
    private final LedgerRead ledger;
    private final CommandExecutor commands;
    private final AuditWriter audit;
    private final OutboxWriter outbox;
    private final Clock clock;
    private final TransactionTemplate tx;
    public AccountService(JdbcTemplate jdbc,WorkspaceAccess access,LedgerWriter writer,LedgerRead ledger,CommandExecutor commands,AuditWriter audit,OutboxWriter outbox,Clock clock,PlatformTransactionManager manager){
        this.jdbc=jdbc;this.access=access;this.writer=writer;this.ledger=ledger;this.commands=commands;this.audit=audit;this.outbox=outbox;this.clock=clock;
        tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    private static long version(Map<String,Object> row){return ((Number)row.get("version")).longValue();}
    private static PlatformException conflict(String code){return new PlatformException(409,code,"Review the saved records and area limits before trying again.");}
    private Map<String,Object> row(String table,UUID w,UUID id){
        var rows=jdbc.queryForList("select * from "+table+" where workspace_id=? and id=? for update",w,id);
        if(rows.isEmpty())throw new PlatformException(404,"RESOURCE_NOT_FOUND","This resource is not available.");return rows.getFirst();
    }
    private UUID command(UUID w,RequestCommand intent,String operation,String type,Supplier<UUID> effect){
        UUID actor=Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());
        return commands.execute(new CommandExecutor.Intent(actor,intent.key(),operation,w,intent.digest()),()->access.requireOwner(w),()->new ResourceReference(type,effect.get())).resource().id();
    }
    private void changed(UUID actor,String action,String type,UUID id,long version){audit.append(actor,action,new ResourceReference(type,id),UUID.randomUUID());outbox.append(action,id,version,id);}
    private void unique(String table,UUID w,UUID except,String name,String type){
        int count=jdbc.queryForObject("select count(*) from "+table+" where workspace_id=? and normalized_name=? and id<>?"+(type==null?"":" and applicable_type=?"),Integer.class,
            type==null?new Object[]{w,LedgerRules.normalized(name),except}:new Object[]{w,LedgerRules.normalized(name),except,type});
        if(count>0)throw conflict("NAME_EXISTS");
    }
    private LedgerWriter.Draft opening(UUID w,UUID account,String date,Money amount){return new LedgerWriter.Draft(w,LedgerWriter.Kind.OPENING,FinancialDates.day(date),"Opening balance",null,amount.input(true,true),List.of(new LedgerWriter.Posting(account,amount)),List.of());}
    public Account create(UUID w,CreateAccount body,RequestCommand intent){
        String name=LedgerRules.name(body.name());UUID id=command(w,intent,"ACCOUNT_CREATE","ACCOUNT",()->{
            UUID actor=access.requireOwner(w).actorId();UUID account=UUID.randomUUID();unique("accounts",w,account,name,null);
            int count=jdbc.queryForObject("select account_count from usage_counters where workspace_id=? for update",Integer.class,w);
            if(count>=20)throw conflict("ACCOUNT_LIMIT");
            jdbc.update("insert into accounts(id,workspace_id,name,normalized_name,type,opening_date,created_by) values(?,?,?,?,?,?,?)",account,w,name,LedgerRules.normalized(name),body.type().name(),FinancialDates.day(body.openingDate()),actor);
            writer.post(intent.key(),"MANUAL",List.of(opening(w,account,body.openingDate(),body.openingBalance())),null);
            jdbc.update("update usage_counters set account_count=account_count+1 where workspace_id=?",w);
            jdbc.update("update accounts set label_actor_id=? where id=?",actor,account);changed(actor,"ACCOUNT_CREATED","ACCOUNT",account,1);return account;
        });return get(w,id);
    }
    private Account view(UUID w,UUID id,boolean history){
        var row=row("accounts",w,id);LocalDate today=FinancialDates.today(clock,ZoneId.of(jdbc.queryForObject("select timezone from workspaces where id=?",String.class,w)));
        Money position=ledger.position(w,id,today);Money owed=new Money(position.value().negate().max(java.math.BigDecimal.ZERO));
        var opening=jdbc.queryForMap("select r.* from financial_events e join event_revisions r on r.id=e.current_revision_id where e.workspace_id=? and e.id=?",w,row.get("opening_event_id"));
        var revisions=history?jdbc.query("select * from event_revisions where workspace_id=? and event_id=? order by revision_no desc limit 21",(rs,n)->new OpeningRevision(rs.getObject("id",UUID.class),rs.getLong("revision_no"),rs.getObject("effective_date",LocalDate.class),new Money(rs.getBigDecimal("amount")),rs.getString("reason"),rs.getTimestamp("recorded_at").toInstant()),w,row.get("opening_event_id")):List.<OpeningRevision>of();
        return new Account(id,(String)row.get("name"),AccountType.valueOf((String)row.get("type")),"INR",(Boolean)row.get("archived"),position,
            "CREDIT_CARD".equals(row.get("type"))?owed:Money.parse("0"),today,version(row),((java.sql.Date)row.get("opening_date")).toLocalDate(),new Money((java.math.BigDecimal)opening.get("amount")),(UUID)row.get("opening_event_id"),List.copyOf(revisions.subList(0,Math.min(20,revisions.size()))),revisions.size()>20,(Boolean)row.get("legacy_reconstructed"));
    }
    public Account get(UUID w,UUID id){return tx.execute(s->{access.requireMember(w);return view(w,id,true);});}
    public List<Account> list(UUID w,boolean archived){return tx.execute(s->{
        access.requireMember(w);
        LocalDate today=FinancialDates.today(clock,ZoneId.of(jdbc.queryForObject("select timezone from workspaces where id=?",String.class,w)));
        // One aggregate read for the bounded list; do not reauthorize/reload every account independently.
        return jdbc.query("""
            select a.*,r.amount as opening_amount,coalesce(p.position,0) as position
            from accounts a join financial_events e on e.workspace_id=a.workspace_id and e.id=a.opening_event_id
            join event_revisions r on r.workspace_id=e.workspace_id and r.id=e.current_revision_id
            left join (select account_id,sum(signed_amount) as position from account_postings
                where workspace_id=? and effective_date<=? group by account_id) p on p.account_id=a.id
            where a.workspace_id=? and (? or not a.archived) order by a.normalized_name,a.id
            """,(rs,n)->{
                Money position=new Money(rs.getBigDecimal("position"));AccountType type=AccountType.valueOf(rs.getString("type"));
                Money owed=type==AccountType.CREDIT_CARD?new Money(position.value().negate().max(java.math.BigDecimal.ZERO)):Money.parse("0");
                return new Account(rs.getObject("id",UUID.class),rs.getString("name"),type,"INR",rs.getBoolean("archived"),position,owed,today,rs.getLong("version"),
                    rs.getObject("opening_date",LocalDate.class),new Money(rs.getBigDecimal("opening_amount")),rs.getObject("opening_event_id",UUID.class),List.of(),false,rs.getBoolean("legacy_reconstructed"));
            },w,today,w,archived);
    });}
    public Account update(UUID w,UUID id,UpdateAccount body,String etag){return tx.execute(s->{
        UUID actor=access.requireOwner(w).actorId();var row=row("accounts",w,id);EntityTags.check(etag,version(row));
        if(body.name()==null&&body.archived()==null)throw PlatformException.invalid("EMPTY_UPDATE");
        String name=body.name()==null?(String)row.get("name"):LedgerRules.name(body.name());unique("accounts",w,id,name,null);
        jdbc.update("update accounts set name=?,normalized_name=?,archived=coalesce(?,archived),version=version+1,updated_at=current_timestamp where workspace_id=? and id=? and version=?",name,LedgerRules.normalized(name),body.archived(),w,id,version(row));
        if(body.name()!=null&&!name.equals(row.get("name")))jdbc.update("update accounts set label_actor_id=? where id=?",actor,id);changed(actor,"ACCOUNT_UPDATED","ACCOUNT",id,version(row)+1);return view(w,id,true);
    });}
    public OpeningCorrection correct(UUID w,UUID id,CorrectOpening body,RequestCommand intent){
        UUID result=command(w,intent,"ACCOUNT_OPENING","ACCOUNT",()->{
            var account=row("accounts",w,id);EntityTags.check(intent.etag(),version(account));
            UUID event=(UUID)account.get("opening_event_id");long version=jdbc.queryForObject("select version from financial_events where workspace_id=? and id=?",Long.class,w,event);
            writer.correct(List.of(new LedgerWriter.Change(w,event,version,opening(w,id,body.openingDate(),body.openingBalance()))),body.reason());return id;
        });
        return tx.execute(s->{access.requireMember(w);Account account=view(w,result,true);var event=row("financial_events",w,account.openingEventId());return new OpeningCorrection(account,new LedgerWriter.Written(w,account.openingEventId(),(UUID)event.get("current_revision_id"),version(event)));});
    }
    private Category category(Map<String,Object> row){return new Category((UUID)row.get("id"),(String)row.get("name"),CategoryType.valueOf((String)row.get("applicable_type")),(Boolean)row.get("archived"),(Boolean)row.get("is_default"),version(row));}
    public List<Category> categories(UUID w,boolean archived){return tx.execute(s->{access.requireMember(w);return jdbc.queryForList("select * from categories where workspace_id=? and (? or not archived) order by applicable_type,normalized_name,id",w,archived).stream().map(this::category).toList();});}
    public Category createCategory(UUID w,CreateCategory body,RequestCommand intent){
        String name=LedgerRules.name(body.name());UUID id=command(w,intent,"CATEGORY_CREATE","CATEGORY",()->{
            UUID actor=access.requireOwner(w).actorId(),created=UUID.randomUUID();unique("categories",w,created,name,body.applicableTo().name());
            if(jdbc.queryForObject("select count(*) from categories where workspace_id=?",Integer.class,w)>=200)throw conflict("CATEGORY_LIMIT");
            jdbc.update("insert into categories(id,workspace_id,name,normalized_name,applicable_type) values(?,?,?,?,?)",created,w,name,LedgerRules.normalized(name),body.applicableTo().name());jdbc.update("update categories set label_actor_id=? where id=?",actor,created);changed(actor,"CATEGORY_CREATED","CATEGORY",created,1);return created;
        });return tx.execute(s->{access.requireOwner(w);return category(row("categories",w,id));});
    }
    public Category updateCategory(UUID w,UUID id,UpdateCategory body,String etag){return tx.execute(s->{
        UUID actor=access.requireOwner(w).actorId();var row=row("categories",w,id);EntityTags.check(etag,version(row));
        if(body.name()==null&&body.archived()==null)throw PlatformException.invalid("EMPTY_UPDATE");
        if((Boolean)row.get("is_default"))throw conflict("DEFAULT_CATEGORY_PROTECTED");
        String name=body.name()==null?(String)row.get("name"):LedgerRules.name(body.name());unique("categories",w,id,name,(String)row.get("applicable_type"));
        jdbc.update("update categories set name=?,normalized_name=?,archived=coalesce(?,archived),version=version+1,updated_at=current_timestamp where workspace_id=? and id=? and version=?",name,LedgerRules.normalized(name),body.archived(),w,id,version(row));
        if(body.name()!=null&&!name.equals(row.get("name")))jdbc.update("update categories set label_actor_id=? where id=?",actor,id);changed(actor,"CATEGORY_UPDATED","CATEGORY",id,version(row)+1);return category(row("categories",w,id));
    });}
}
