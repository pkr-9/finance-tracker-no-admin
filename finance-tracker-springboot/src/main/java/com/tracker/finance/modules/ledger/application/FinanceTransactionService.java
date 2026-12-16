package com.tracker.finance.modules.ledger.application;

import static com.tracker.finance.modules.ledger.application.TransactionViews.*;
import static com.tracker.finance.modules.ledger.application.LedgerWriter.*;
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
public final class FinanceTransactionService implements LedgerTemplates {
    final JdbcTemplate jdbc; final WorkspaceAccess access; final LedgerWriter writer; final LedgerRead ledger;
    final CommandExecutor commands; final FinancialReferences references; final Clock clock; final TransactionTemplate tx;
    final org.springframework.beans.factory.ObjectProvider<SharedFinancialDetails> sharedDetails;
    private final org.springframework.beans.factory.ObjectProvider<SharedFinancialCommands> sharedCommands;
    private final AuditWriter audit;private final OutboxWriter outbox;
    public FinanceTransactionService(JdbcTemplate jdbc,WorkspaceAccess access,LedgerWriter writer,LedgerRead ledger,CommandExecutor commands,FinancialReferences references,Clock clock,PlatformTransactionManager manager,AuditWriter audit,OutboxWriter outbox,org.springframework.beans.factory.ObjectProvider<SharedFinancialDetails> sharedDetails,org.springframework.beans.factory.ObjectProvider<SharedFinancialCommands> sharedCommands){
        this.jdbc=jdbc;this.access=access;this.writer=writer;this.ledger=ledger;this.commands=commands;this.references=references;this.clock=clock;
        tx=new TransactionTemplate(manager);tx.setTimeout(30);
        this.audit=audit;this.outbox=outbox;this.sharedDetails=sharedDetails;this.sharedCommands=sharedCommands;
    }
    static PlatformException conflict(String code){return new PlatformException(409,code,"Review the saved transaction and its linked records before trying again.");}
    static PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This resource is not available.");}
    static long version(Map<String,Object> r){return ((Number)r.get("version")).longValue();}
    static Money money(Map<String,Object> r,String key){return new Money((java.math.BigDecimal)r.get(key));}
    static LocalDate date(Map<String,Object> r,String key){return ((java.sql.Date)r.get(key)).toLocalDate();}
    Map<String,Object> row(String table,UUID w,UUID id){var rows=jdbc.queryForList("select * from "+table+" where workspace_id=? and id=? for update",w,id);if(rows.isEmpty())throw missing();return rows.getFirst();}
    Map<String,Object> event(UUID w,UUID id){
        var rows=jdbc.queryForList("select e.*,r.effective_date,r.title,r.notes,r.amount from financial_events e join event_revisions r on r.id=e.current_revision_id where e.workspace_id=? and e.id=? for update of e",w,id);
        if(rows.isEmpty())throw missing();return rows.getFirst();
    }
    private UUID actor(){return Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());}
    private UUID command(UUID w,RequestCommand intent,String op,Runnable authorize,Supplier<UUID> effect){
        return commands.execute(new CommandExecutor.Intent(actor(),intent.key(),op,w,intent.digest()),authorize,()->new ResourceReference(op,effect.get())).resource().id();
    }
    private UUID post(UUID w,RequestCommand intent,String op,Supplier<UUID> effect){return command(w,intent,op,()->access.requireOwner(w),effect);}
    private void basicAllowed(UUID w,Kind kind){if("HOUSEHOLD".equals(access.requireOwner(w).kind())&&kind==Kind.EXPENSE)throw conflict("SPECIALIZED_ACTION_REQUIRED");}
    private void active(Map<String,Object> e){if(!"POSTED".equals(e.get("state")))throw conflict("EVENT_VOIDED");}
    private void kind(Map<String,Object> e,String... allowed){active(e);if(!Set.of(allowed).contains(e.get("kind")))throw conflict("SPECIALIZED_ACTION_REQUIRED");}
    private Draft basic(UUID w,Kind kind,UUID account,UUID category,String day,Money amount,String title,String notes){
        return new Draft(w,kind,FinancialDates.day(day),title,notes,amount.input(false,false),List.of(new Posting(account,kind==Kind.EXPENSE?amount.negate():amount)),
            List.of(new Effect(category,kind==Kind.INCOME?"INCOME":"CONSUMPTION",kind==Kind.REFUND?amount.negate():amount)));
    }
    List<PostingView> postings(UUID revision){return jdbc.query("select p.*,a.name from account_postings p join accounts a on a.id=p.account_id where p.revision_id=? order by p.reversal_of nulls first,p.signed_amount,p.id",(r,n)->new PostingView(r.getObject("account_id",UUID.class),r.getString("name"),new Money(r.getBigDecimal("signed_amount")),r.getObject("effective_date",LocalDate.class),r.getObject("reversal_of")!=null),revision);}
    List<EffectView> effects(UUID revision){return jdbc.query("select p.*,c.name from report_effects p left join categories c on c.id=p.category_id where p.revision_id=? order by p.reversal_of nulls first,p.id",(r,n)->new EffectView(r.getObject("category_id",UUID.class),r.getString("name"),r.getString("effect_type"),new Money(r.getBigDecimal("signed_amount")),r.getObject("effective_date",LocalDate.class),r.getObject("reversal_of")!=null),revision);}
    Money remaining(UUID id,Money amount){return amount.plus(new Money(jdbc.queryForObject("select coalesce(sum(r.amount),0) from event_links l join financial_events e on e.id=l.source_event_id join event_revisions r on r.id=e.current_revision_id where l.target_event_id=? and l.link_type='REFUND_OF' and e.state='POSTED'",java.math.BigDecimal.class,id)).negate());}
    List<FinancialReferencePolicy.Blocker> blockers(UUID w,Map<String,Object> e,FinancialReferencePolicy.Action action){
        var result=new ArrayList<>(references.blockers(w,(UUID)e.get("id"),action));
        if(!"POSTED".equals(e.get("state")))result.add(new FinancialReferencePolicy.Blocker("EVENT_VOIDED","This transaction has already been voided."));
        if(Set.of("OPENING","TRANSFER_LEG").contains(e.get("kind")))result.add(new FinancialReferencePolicy.Blocker("SPECIALIZED_ACTION_REQUIRED","Use the account opening or complete transfer workflow."));
        return List.copyOf(result);
    }
    Detail detail(UUID w,UUID id){
        var grant=access.requireMember(w);var e=event(w,id);UUID revision=(UUID)e.get("current_revision_id");
        var blockers=blockers(w,e,FinancialReferencePolicy.Action.VOID);var actions=new ArrayList<String>();
        Money refundable=Set.of("EXPENSE","HOUSEHOLD_EXPENSE").contains(e.get("kind"))&&"POSTED".equals(e.get("state"))?remaining(id,money(e,"amount")):Money.parse("0");
        if("OWNER".equals(grant.role())&&"POSTED".equals(e.get("state"))){
            if(blockers.isEmpty()){actions.add("VOID");if(Set.of("INCOME","EXPENSE","FUNDING_OUT","FUNDING_IN").contains(e.get("kind")))actions.add("EDIT");if("TRANSFER".equals(e.get("kind")))actions.add("EDIT_TRANSFER");}
            if(refundable.value().signum()>0&&references.blockers(w,id,FinancialReferencePolicy.Action.REFUND).isEmpty()&&!"HOUSEHOLD".equals(grant.kind()))actions.add("REFUND");
            if("TRANSFER_LEG".equals(e.get("kind")))actions.add("MANAGE_OWNED_TRANSFER");
        }
        if("HOUSEHOLD".equals(grant.kind())&&Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND","CONTRIBUTION","ALLOWANCE_TRANSFER").contains(e.get("kind")))actions.add("MANAGE_SHARED");
        if("HOUSEHOLD_EXPENSE".equals(e.get("kind"))&&"POSTED".equals(e.get("state"))&&("OWNER".equals(grant.role())||grant.actorId().equals(e.get("creator_user_id")))) {
            if(references.blockers(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_CORRECT).isEmpty())actions.add("EDIT_SHARED");
            if(refundable.value().signum()>0&&references.blockers(w,id,FinancialReferencePolicy.Action.REFUND).isEmpty())actions.add("REFUND_SHARED");
        }
        if(Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND","CONTRIBUTION","ALLOWANCE_TRANSFER").contains(e.get("kind"))&&"POSTED".equals(e.get("state"))&&("OWNER".equals(grant.role())||grant.actorId().equals(e.get("creator_user_id")))&&(!"ALLOWANCE_TRANSFER".equals(e.get("kind"))||"OWNER".equals(grant.role()))&&references.blockers(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_VOID).isEmpty())actions.add("VOID_SHARED");
        var links=jdbc.query("select link_type,case when source_event_id=? then target_event_id else source_event_id end as other from event_links where workspace_id=? and (source_event_id=? or target_event_id=?) order by link_type,other",(r,n)->new LinkView(r.getString("link_type"),r.getObject("other",UUID.class)),id,w,id,id);
        boolean importOwner="OWNER".equals(grant.role())&&grant.actorId().equals(e.get("creator_user_id"));
        return new Detail(id,w,(String)e.get("kind"),(String)e.get("state"),date(e,"effective_date"),(String)e.get("title"),money(e,"amount"),"INR",(String)e.get("notes"),(String)e.get("source"),version(e),((java.sql.Timestamp)e.get("created_at")).toInstant(),((java.sql.Timestamp)e.get("updated_at")).toInstant(),
            jdbc.queryForObject("select coalesce((select display_name from identity_users where id=?),'Former member')",String.class,e.get("creator_user_id")),postings(revision),effects(revision),links,actions,blockers,refundable,
            "TRANSFER_LEG".equals(e.get("kind"))&&!"HOUSEHOLD".equals(grant.kind())?(UUID)e.get("operation_group_id"):null,sharedDetails.getIfAvailable()==null?null:sharedDetails.getObject().revision(w,id,revision),importOwner?(UUID)e.get("import_id"):null,importOwner?(Integer)e.get("import_row_number"):null);
    }
    public Detail get(UUID w,UUID id){return tx.execute(s->detail(w,id));}
    public Detail create(UUID w,CreateTransaction b,RequestCommand intent){UUID id=post(w,intent,"TX_CREATE",()->{Kind type=Kind.valueOf(b.type().name());basicAllowed(w,type);return writer.post(intent.key(),"MANUAL",List.of(basic(w,type,b.accountId(),b.categoryId(),b.date(),b.amount(),b.title().strip(),b.notes())),null).getFirst().eventId();});return get(w,id);}
    /** Import owns the durable row command and capacity reservation; all normal ledger rules still apply. */
    public UUID postImported(UUID w,CreateTransaction body,UUID command,UUID reservation) {
        CommandExecutor.requireTransaction();access.requireOwner(w);Kind kind=Kind.valueOf(body.type().name());basicAllowed(w,kind);
        return writer.post(command,"CSV",List.of(basic(w,kind,body.accountId(),body.categoryId(),body.date(),body.amount(),body.title().strip(),body.notes())),reservation).getFirst().eventId();
    }
    public UUID transferImported(UUID w,Transfer body,UUID command,UUID reservation) {
        CommandExecutor.requireTransaction();access.requireOwner(w);
        return writer.post(command,"CSV",List.of(transfer(w,body.fromAccountId(),body.toAccountId(),body.date(),body.amount(),body.notes())),reservation).getFirst().eventId();
    }
    public void voidImported(UUID w,UUID id,long expectedVersion,String reason) {
        CommandExecutor.requireTransaction();access.requireOwner(w);var saved=event(w,id);EntityTags.check(EntityTags.of(expectedVersion),version(saved));
        if(!"CSV".equals(saved.get("source"))||!Set.of("INCOME","EXPENSE","TRANSFER").contains(saved.get("kind"))||!blockers(w,saved,FinancialReferencePolicy.Action.VOID).isEmpty())throw conflict("LINKED_RECORDS_REQUIRE_REVIEW");
        writer.voidGroup(List.of(new Change(w,id,expectedVersion,null)),reason);
    }
    public Detail update(UUID w,UUID id,UpdateTransaction b,String etag){return tx.execute(s->{
        access.requireOwner(w);var e=event(w,id);EntityTags.check(etag,version(e));kind(e,"INCOME","EXPENSE","FUNDING_OUT","FUNDING_IN");
        if(Set.of("FUNDING_OUT","FUNDING_IN").contains(e.get("kind"))&&b.type==null)throw PlatformException.invalid("EXPLICIT_CLASSIFICATION_REQUIRED");
        if(b.type==null&&b.accountId==null&&b.categoryId==null&&b.date==null&&b.amount==null&&b.title==null&&!b.notesPresent())throw PlatformException.invalid("EMPTY_UPDATE");
        Kind type=b.type==null?Kind.valueOf((String)e.get("kind")):Kind.valueOf(b.type.name());basicAllowed(w,type);
        UUID revision=(UUID)e.get("current_revision_id");
        var draft=basic(w,type,b.accountId==null?postings(revision).getFirst().accountId():b.accountId,b.categoryId==null?(effects(revision).isEmpty()?null:effects(revision).getFirst().categoryId()):b.categoryId,b.date==null?date(e,"effective_date").toString():b.date,b.amount==null?money(e,"amount"):b.amount,b.title==null?(String)e.get("title"):b.title.strip(),b.notesPresent()?b.getNotes():(String)e.get("notes"));
        writer.correct(List.of(new Change(w,id,version(e),draft)),b.reason);return detail(w,id);
    });}
    private boolean isShared(UUID w,UUID id){return Boolean.TRUE.equals(tx.execute(s->{access.requireMember(w);return Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND","CONTRIBUTION","ALLOWANCE_TRANSFER").contains(event(w,id).get("kind"));}));}
    public VoidPreview preview(UUID w,UUID id){if(isShared(w,id))return sharedCommands.getObject().previewVoid(w,id);return tx.execute(s->{access.requireOwner(w);var e=event(w,id);var blockers=blockers(w,e,FinancialReferencePolicy.Action.VOID);return new VoidPreview(blockers.isEmpty(),blockers,List.of("Account positions","Income and spending on the original dates"),version(e));});}
    public Detail voidEvent(UUID w,UUID id,Reason b,RequestCommand intent){if(isShared(w,id))return sharedCommands.getObject().voidEvent(w,id,b,intent);UUID result=post(w,intent,"TX_VOID",()->{
        var e=event(w,id);EntityTags.check(intent.etag(),version(e));if(!blockers(w,e,FinancialReferencePolicy.Action.VOID).isEmpty())throw conflict("LINKED_RECORDS_REQUIRE_REVIEW");
        writer.voidGroup(List.of(new Change(w,id,version(e),null)),b.reason());return id;
    });return get(w,result);}
    @Override public void validateTemplate(UUID w,LedgerTemplates.BasicTemplate b) {
        CommandExecutor.requireTransaction();access.requireOwner(w);
        if(b==null||b.type()==null||b.accountId()==null||b.categoryId()==null||b.amount()==null)throw PlatformException.invalid("INVALID_TEMPLATE");
        Kind kind=Kind.valueOf(b.type().name());basicAllowed(w,kind);
        LedgerRules.validate(basic(w,kind,b.accountId(),b.categoryId(),"2000-01-01",b.amount(),b.title(),b.notes()));
        var account=row("accounts",w,b.accountId());var category=row("categories",w,b.categoryId());
        if((Boolean)account.get("archived"))throw conflict("ACCOUNT_ARCHIVED");
        if((Boolean)category.get("archived"))throw conflict("CATEGORY_ARCHIVED");
        if(!category.get("applicable_type").equals(b.type().name()))throw PlatformException.invalid("CATEGORY_TYPE_MISMATCH");
    }
    @Override public UUID postTemplate(UUID w,UUID command,LedgerTemplates.BasicTemplate template,CreateTransaction actual) {
        CommandExecutor.requireTransaction();access.requireOwner(w);
        if(actual==null||actual.type()!=template.type()||!template.categoryId().equals(actual.categoryId()))throw PlatformException.invalid("OCCURRENCE_EVENT_MISMATCH");
        basicAllowed(w,Kind.valueOf(actual.type().name()));
        return writer.post(command,"RECURRING",List.of(basic(w,Kind.valueOf(actual.type().name()),actual.accountId(),actual.categoryId(),actual.date(),actual.amount(),actual.title(),actual.notes())),null).getFirst().eventId();
    }
    @Override public void linkTemplate(UUID w,LedgerTemplates.BasicTemplate template,UUID id) {
        CommandExecutor.requireTransaction();access.requireOwner(w);var saved=event(w,id);active(saved);
        if(!template.type().name().equals(saved.get("kind")))throw PlatformException.invalid("OCCURRENCE_EVENT_MISMATCH");
        var effects=effects((UUID)saved.get("current_revision_id")).stream().filter(e->!e.reversal()).toList();
        if(effects.size()!=1||!template.categoryId().equals(effects.getFirst().categoryId()))throw PlatformException.invalid("OCCURRENCE_EVENT_MISMATCH");
        references.requireClear(w,id,FinancialReferencePolicy.Action.CORRECT);
    }
    public Detail refund(UUID w,UUID id,Refund b,RequestCommand intent){
        boolean shared=Boolean.TRUE.equals(tx.execute(s->"HOUSEHOLD".equals(access.requireMember(w).kind())));
        if(shared)return sharedCommands.getObject().refund(w,id,b,intent);
        UUID result=post(w,intent,"REFUND_CREATE",()->{
        var e=event(w,id);kind(e,"EXPENSE");if(b.householdRefund()!=null||"HOUSEHOLD".equals(access.requireOwner(w).kind()))throw conflict("SPECIALIZED_ACTION_REQUIRED");
        references.requireClear(w,id,FinancialReferencePolicy.Action.REFUND);Money amount=b.amount().input(false,false);
        if(amount.value().compareTo(remaining(id,money(e,"amount")).value())>0)throw conflict("REFUND_EXCEEDS_REMAINING");
        if(FinancialDates.day(b.date()).isBefore(date(e,"effective_date")))throw PlatformException.invalid("REFUND_BEFORE_PURCHASE");
        UUID revision=(UUID)e.get("current_revision_id");var draft=basic(w,Kind.REFUND,b.accountId()==null?postings(revision).getFirst().accountId():b.accountId(),effects(revision).getFirst().categoryId(),b.date(),amount,"Refund: "+((String)e.get("title")).substring(0,Math.min(192,((String)e.get("title")).length())),b.notes());
        UUID refund=writer.postExplained(intent.key(),"MANUAL",List.of(draft),b.reason()).getFirst().eventId();
        jdbc.update("insert into event_links(workspace_id,source_event_id,target_event_id,link_type,operation_group_id) values(?,?,?,'REFUND_OF',?)",w,refund,id,UUID.randomUUID());return refund;
    });return get(w,result);}
    private Draft transfer(UUID w,UUID from,UUID to,String day,Money amount,String notes){return new Draft(w,Kind.TRANSFER,FinancialDates.day(day),"Transfer",notes,amount.input(false,false),List.of(new Posting(from,amount.negate()),new Posting(to,amount)),List.of());}
    public Detail transfer(UUID w,Transfer b,RequestCommand intent){UUID id=post(w,intent,"TRANSFER_CREATE",()->writer.post(intent.key(),"MANUAL",List.of(transfer(w,b.fromAccountId(),b.toAccountId(),b.date(),b.amount(),b.notes())),null).getFirst().eventId());return get(w,id);}
    public Detail updateTransfer(UUID w,UUID id,UpdateTransfer b,String etag){return tx.execute(s->{
        access.requireOwner(w);var e=event(w,id);EntityTags.check(etag,version(e));kind(e,"TRANSFER");
        if(b.fromAccountId==null&&b.toAccountId==null&&b.date==null&&b.amount==null&&!b.notesPresent())throw PlatformException.invalid("EMPTY_UPDATE");
        var p=postings((UUID)e.get("current_revision_id")).stream().filter(x->!x.reversal()).toList();
        Draft draft=transfer(w,b.fromAccountId==null?p.getFirst().accountId():b.fromAccountId,b.toAccountId==null?p.getLast().accountId():b.toAccountId,b.date==null?date(e,"effective_date").toString():b.date,b.amount==null?money(e,"amount"):b.amount,b.notesPresent()?b.getNotes():(String)e.get("notes"));
        writer.correct(List.of(new Change(w,id,version(e),draft)),b.reason);return detail(w,id);
    });}
    private void ownedAccess(UUID from,UUID to){
        if(from.equals(to))throw PlatformException.invalid("DISTINCT_AREAS_REQUIRED");
        var grants=List.of(from,to).stream().sorted().map(access::requireOwner).toList();
        if(!new HashSet<>(grants.stream().map(WorkspaceAccess.Grant::kind).toList()).equals(Set.of("PERSONAL","FREELANCE")))throw conflict("PRIVATE_TRANSFER_ONLY");
    }
    private Map<String,Object> group(UUID id){
        var rows=jdbc.queryForList("select * from transfer_groups where id=? and owner_user_id=?",id,actor());if(rows.isEmpty())throw missing();var g=rows.getFirst();
        ownedAccess((UUID)g.get("from_workspace_id"),(UUID)g.get("to_workspace_id"));return jdbc.queryForMap("select * from transfer_groups where id=? for update",id);
    }
    private TransferGroup groupView(UUID id){var g=group(id);return new TransferGroup(id,version(g),(String)g.get("state"),detail((UUID)g.get("from_workspace_id"),(UUID)g.get("from_event_id")),detail((UUID)g.get("to_workspace_id"),(UUID)g.get("to_event_id")));}
    public TransferGroup getGroup(UUID id){return tx.execute(s->groupView(id));}
    private Draft leg(UUID w,UUID account,String day,Money amount,String notes,boolean outgoing){return new Draft(w,Kind.TRANSFER_LEG,FinancialDates.day(day),"Transfer between own areas",notes,amount.input(false,false),List.of(new Posting(account,outgoing?amount.negate():amount)),List.of());}
    public TransferGroup owned(OwnedTransfer b,RequestCommand intent){UUID id=command(null,intent,"OWNED_TRANSFER_CREATE",()->ownedAccess(b.fromWorkspaceId(),b.toWorkspaceId()),()->{
        var written=writer.post(intent.key(),"MANUAL",List.of(leg(b.fromWorkspaceId(),b.fromAccountId(),b.date(),b.amount(),b.notes(),true),leg(b.toWorkspaceId(),b.toAccountId(),b.date(),b.amount(),b.notes(),false)),null);
        UUID group=(UUID)event(b.fromWorkspaceId(),written.getFirst().eventId()).get("operation_group_id");
        jdbc.update("insert into transfer_groups(id,owner_user_id,from_workspace_id,to_workspace_id,from_event_id,to_event_id) values(?,?,?,?,?,?)",group,actor(),b.fromWorkspaceId(),b.toWorkspaceId(),written.getFirst().eventId(),written.getLast().eventId());return group;
    });return getGroup(id);}
    private void reviseGroup(UUID id,UpdateOwnedTransfer b,String reason,String etag,boolean voiding){
        var g=group(id);EntityTags.check(etag,version(g));active(g);var changes=new ArrayList<Change>();
        for(String side:List.of("from","to")){
            UUID w=(UUID)g.get(side+"_workspace_id"),event=(UUID)g.get(side+"_event_id");var e=event(w,event);
            Draft draft=voiding?null:leg(w,postings((UUID)e.get("current_revision_id")).stream().filter(p->!p.reversal()).findFirst().orElseThrow().accountId(),b.date==null?date(e,"effective_date").toString():b.date,b.amount==null?money(e,"amount"):b.amount,b.notesPresent()?b.getNotes():(String)e.get("notes"),side.equals("from"));
            changes.add(new Change(w,event,version(e),draft));
        }
        if(voiding)writer.voidGroup(changes,reason);else writer.correct(changes,reason);
        jdbc.update("update transfer_groups set state=?,version=version+1,updated_at=current_timestamp where id=?",voiding?"VOIDED":"POSTED",id);
    }
    public TransferGroup updateOwned(UUID id,UpdateOwnedTransfer b,String etag){return tx.execute(s->{if(b.date==null&&b.amount==null&&!b.notesPresent())throw PlatformException.invalid("EMPTY_UPDATE");reviseGroup(id,b,b.reason,etag,false);return groupView(id);});}
    public TransferGroup voidOwned(UUID id,Reason b,RequestCommand intent){UUID result=command(null,intent,"OWNED_TRANSFER_VOID",()->group(id),()->{reviseGroup(id,null,b.reason(),intent.etag(),true);return id;});return getGroup(result);}
    private ReconciliationPreview reconciliation(UUID w,UUID id,String day,Money balance){
        access.requireOwner(w);var a=row("accounts",w,id);LocalDate date=FinancialDates.day(day);balance.input(true,true);
        LocalDate today=FinancialDates.today(clock,ZoneId.of(jdbc.queryForObject("select timezone from workspaces where id=?",String.class,w)));
        if(date.isBefore(date(a,"opening_date"))||date.isAfter(today))throw PlatformException.invalid("INVALID_STATEMENT_DATE");
        if((Boolean)a.get("archived"))throw conflict("ACCOUNT_ARCHIVED");Money calculated=ledger.position(w,id,date);
        return new ReconciliationPreview(calculated,balance.plus(calculated.negate()),version(a));
    }
    public ReconciliationPreview reconciliationPreview(UUID w,UUID id,Statement b){return tx.execute(s->reconciliation(w,id,b.statementDate(),b.statementBalance()));}
    public Reconciliation reconcile(UUID w,UUID account,Reconcile b,RequestCommand intent){UUID id=post(w,intent,"RECONCILE_CREATE",()->{
        var preview=reconciliation(w,account,b.statementDate(),b.statementBalance());EntityTags.check(intent.etag(),preview.accountVersion());UUID event=null;
        if(preview.difference().value().signum()!=0)event=writer.postExplained(intent.key(),"MANUAL",List.of(new Draft(w,Kind.ADJUSTMENT,FinancialDates.day(b.statementDate()),"Statement reconciliation",null,preview.difference(),List.of(new Posting(account,preview.difference())),List.of())),b.reason()).getFirst().eventId();
        else jdbc.update("update accounts set version=version+1,updated_at=current_timestamp where workspace_id=? and id=?",w,account);
        UUID result=UUID.randomUUID();jdbc.update("insert into account_reconciliations(id,workspace_id,account_id,statement_date,statement_balance,calculated_balance,adjustment_event_id,reason,created_by) values(?,?,?,?,?,?,?,?,?)",result,w,account,FinancialDates.day(b.statementDate()),b.statementBalance().value(),preview.calculatedBalance().value(),event,LedgerRules.reason(b.reason()),actor());
        audit.append(actor(),"ACCOUNT_RECONCILED",new ResourceReference("RECONCILIATION",result),UUID.randomUUID());outbox.append("ACCOUNT_RECONCILED",result,1,result);return result;
    });return tx.execute(s->{access.requireOwner(w);var r=row("account_reconciliations",w,id);return new Reconciliation(id,account,date(r,"statement_date"),money(r,"statement_balance"),money(r,"calculated_balance"),money(r,"statement_balance").plus(money(r,"calculated_balance").negate()),(UUID)r.get("adjustment_event_id"),(String)r.get("reason"),version(row("accounts",w,account)));});}
}
