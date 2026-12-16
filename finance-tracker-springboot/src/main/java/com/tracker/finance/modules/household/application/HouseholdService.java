package com.tracker.finance.modules.household.application;

import static com.tracker.finance.modules.household.application.HouseholdViews.*;
import static com.tracker.finance.modules.household.domain.HouseholdMath.zero;
import static com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import static com.tracker.finance.modules.ledger.application.SharedFinancialDetails.*;
import com.tracker.finance.modules.household.domain.HouseholdMath;
import com.tracker.finance.modules.ledger.application.*;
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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class HouseholdService implements SharedFinancialCommands,SharedFinancialDetails {
    final HouseholdStore store; final WorkspaceAccess access; final LedgerWriter writer; final FinancialReferences references;
    final CommandExecutor commands; final OutboxWriter outbox; final AuditWriter audit; final Clock clock;
    final TransactionTemplate tx; private final FinanceTransactionService transactions;
    public HouseholdService(HouseholdStore store,WorkspaceAccess access,LedgerWriter writer,FinancialReferences references,
        CommandExecutor commands,OutboxWriter outbox,AuditWriter audit,Clock clock,PlatformTransactionManager manager,FinanceTransactionService transactions) {
        this.store=store;this.access=access;this.writer=writer;this.references=references;this.commands=commands;
        this.outbox=outbox;this.audit=audit;this.clock=clock;this.transactions=transactions;tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    static PlatformException conflict(String code) { return new PlatformException(409,code,"Review the saved shared record and its allocations before continuing."); }
    static PlatformException forbidden() { return new PlatformException(403,"AUTHOR_REQUIRED","Only the author or household owner may change this shared entry."); }
    UUID actor() { return Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName()); }
    WorkspaceAccess.Grant household(UUID w,boolean write) {
        var grant=write?access.requireWritable(w):access.requireMember(w);
        if(!"HOUSEHOLD".equals(grant.kind()))throw conflict("HOUSEHOLD_REQUIRED");return grant;
    }
    void active(HouseholdStore.Event event) { if(!"POSTED".equals(event.state()))throw conflict("EVENT_VOIDED"); }
    void author(UUID w,HouseholdStore.Event event) {
        var grant=household(w,true);active(event);
        if(!grant.actorId().equals(event.creator())&&!"OWNER".equals(grant.role()))throw forbidden();
    }
    UUID execute(UUID w,String operation,RequestCommand command,Runnable authorize,Supplier<UUID> effect) {
        return commands.execute(new CommandExecutor.Intent(actor(),command.key(),operation,w,command.digest()),authorize,
            ()->new ResourceReference(operation,effect.get())).resource().id();
    }
    void changed(UUID actor,String action,Written written) {
        audit.append(actor,action,new ResourceReference("HOUSEHOLD_EVENT",written.eventId()),UUID.randomUUID());
        outbox.append("HOUSEHOLD_CHANGED",written.eventId(),written.version(),written.eventId());
    }
    LocalDate day(UUID w,String value) {
        var day=FinancialDates.day(value);
        if(day.isAfter(FinancialDates.today(clock,ZoneId.of(store.timezone(w))))||day.getYear()<1||day.getYear()>9999)throw PlatformException.invalid("INVALID_ACTUAL_DATE");
        return day;
    }
    private HouseholdStore.Person person(UUID w,UUID id,boolean retained) {
        var value=store.person(w,id);if(!retained&&!value.active())throw conflict("PARTICIPANT_INACTIVE");return value;
    }
    Preview prepare(UUID w,SharedExpenseInput body,Allocation previous,boolean planning) {
        household(w,true);body.amount().input(false,false);
        if(body.payers()==null||body.payers().isEmpty()||body.payers().size()>30||body.split()==null)throw PlatformException.invalid("INVALID_SPLIT");
        var category=store.category(w,body.categoryId());
        if(!category.type().equals("EXPENSE"))throw PlatformException.invalid("CATEGORY_TYPE_MISMATCH");
        if(category.archived()&&previous==null)throw conflict("CATEGORY_ARCHIVED");
        LocalDate date=planning?null:day(w,body.date());
        var paid=new HashMap<UUID,Money>();var payers=new ArrayList<Payer>();var payerKeys=new HashSet<UUID>();Money sum=zero();
        for(var input:body.payers()) {
            if(input==null||(input.participantId()==null)==(input.sharedAccountId()==null))throw PlatformException.invalid("INVALID_PAYER");
            Money amount=input.amount().input(false,false);UUID key=input.participantId()!=null?input.participantId():input.sharedAccountId();
            if(!payerKeys.add(key))throw PlatformException.invalid("DUPLICATE_PAYER");
            boolean retained=previous!=null&&previous.payers().stream().anyMatch(p->Objects.equals(p.participantId(),input.participantId())&&Objects.equals(p.sharedAccountId(),input.sharedAccountId()));
            String label;
            if(input.participantId()!=null) {
                var person=person(w,key,retained);if(!person.kind().equals("ADULT"))throw PlatformException.invalid("ADULT_PAYER_REQUIRED");
                paid.put(key,amount);label=person.name();
            } else {
                var account=store.account(w,key);if(account.archived()&&!retained)throw conflict("ACCOUNT_ARCHIVED");
                if(date!=null&&date.isBefore(account.opening()))throw conflict("BEFORE_ACCOUNT_OPENING");label=account.name();
            }
            payers.add(new Payer(UUID.randomUUID(),input.participantId(),input.sharedAccountId(),label,amount,null));sum=sum.plus(amount);
        }
        if(!sum.equals(body.amount()))throw PlatformException.invalid("PAYER_TOTAL_MISMATCH");
        var amounts=HouseholdMath.shares(body.amount(),body.split().method(),body.split().shares().stream().map(s->new HouseholdMath.Weight(s.participantId(),s.amount(),s.percent())).toList());
        var shares=new ArrayList<Share>();
        for(var input:body.split().shares()) {
            var old=previous==null?Optional.<Share>empty():previous.shares().stream().filter(s->s.participantId().equals(input.participantId())).findFirst();
            var beneficiary=person(w,input.participantId(),old.isPresent());
            UUID responsible=old.map(Share::responsibleAdultId).orElseGet(()->beneficiary.kind().equals("ADULT")?beneficiary.id():beneficiary.responsible());
            var adult=person(w,responsible,old.isPresent());if(!adult.kind().equals("ADULT"))throw PlatformException.invalid("RESPONSIBLE_ADULT_REQUIRED");
            shares.add(new Share(beneficiary.id(),beneficiary.name(),adult.id(),adult.name(),amounts.get(beneficiary.id()),input.percent()));
        }
        var net=nets(payers,shares);
        return new Preview(body.amount(),List.copyOf(payers),List.copyOf(shares),net.entrySet().stream().map(e->new Obligation(e.getKey(),store.person(w,e.getKey()).name(),e.getValue())).toList(),
            "Amounts use exact paise. Largest remainders receive the extra paise; participant UUID order breaks ties. Only the member-funded fraction creates obligations.",
            "All household members can see the title, notes, category, amount, date, payers, beneficiaries and changes. Declaring a payer never debits their private account. Shared account movements and balances are visible.");
    }
    static Map<UUID,Money> nets(List<Payer> payers,List<Share> shares) {
        var paid=new HashMap<UUID,Money>();payers.stream().filter(p->p.participantId()!=null).forEach(p->paid.merge(p.participantId(),p.amount(),Money::plus));
        return HouseholdMath.obligations(paid,shares.stream().map(s->new HouseholdMath.Share(s.participantId(),s.responsibleAdultId(),s.amount())).toList());
    }
    private Draft expenseDraft(UUID w,SharedExpenseInput body,Preview prepared) {
        return new Draft(w,Kind.HOUSEHOLD_EXPENSE,day(w,body.date()),body.title().strip(),body.notes(),body.amount(),
            prepared.payers().stream().filter(p->p.sharedAccountId()!=null).map(p->new Posting(p.sharedAccountId(),p.amount().negate())).toList(),
            List.of(new Effect(body.categoryId(),"CONSUMPTION",body.amount())));
    }
    public Preview preview(UUID w,SharedExpenseInput body,UUID existing) { return tx.execute(s->{
        if(existing==null)return prepare(w,body,null,false);
        household(w,true);var event=store.event(w,existing);author(w,event);
        if(!event.kind().equals("HOUSEHOLD_EXPENSE"))throw conflict("SPECIALIZED_ACTION_REQUIRED");
        if(!Objects.equals(event.category(),body.categoryId())&&store.category(w,body.categoryId()).archived())throw conflict("CATEGORY_ARCHIVED");
        return prepare(w,body,store.allocation(w,existing,event.revision()),false);
    }); }
    public TransactionViews.Detail create(UUID w,SharedExpenseInput body,RequestCommand command) {
        UUID id=execute(w,"HOUSE_EXPENSE_CREATE",command,()->household(w,true),()->post(w,command.key(),body,"MANUAL"));return transactions.get(w,id);
    }
    UUID post(UUID w,UUID command,SharedExpenseInput body,String source) {
        return post(w,command,body,source,null);
    }
    public UUID postImported(UUID w,UUID account,UUID command,SharedExpenseInput body,UUID reservation) {
        CommandExecutor.requireTransaction();access.requireOwner(w);
        if(body.payers().size()!=1||!account.equals(body.payers().getFirst().sharedAccountId())||!body.amount().equals(body.payers().getFirst().amount()))throw PlatformException.invalid("IMPORT_ACCOUNT_PAYER_REQUIRED");
        return post(w,command,body,"CSV",reservation);
    }
    private UUID post(UUID w,UUID command,SharedExpenseInput body,String source,UUID reservation) {
        var prepared=prepare(w,body,null,false);var result=writer.post(command,source,List.of(expenseDraft(w,body,prepared)),reservation).getFirst();
        store.save(result,"HOUSEHOLD_EXPENSE",body.split().method().name(),null,null,null,prepared.payers(),prepared.shares(),nets(prepared.payers(),prepared.shares()),"Shared purchase");
        changed(actor(),"HOUSEHOLD_CREATED",result);return result.eventId();
    }
    public TransactionViews.Detail update(UUID w,UUID id,SharedExpenseInput body,String etag) {
        return tx.execute(s->{household(w,true);var old=store.event(w,id);author(w,old);EntityTags.check(etag,old.version());
            if(!old.kind().equals("HOUSEHOLD_EXPENSE"))throw conflict("SPECIALIZED_ACTION_REQUIRED");
            String reason=LedgerRules.reason(body.reason());references.requireClear(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_CORRECT);
            var previous=store.allocation(w,id,old.revision());
            if(!Objects.equals(old.category(),body.categoryId())&&store.category(w,body.categoryId()).archived())throw conflict("CATEGORY_ARCHIVED");
            var prepared=prepare(w,body,previous,false);var result=writer.correctHousehold(new Change(w,id,old.version(),expenseDraft(w,body,prepared)),reason).getFirst();
            store.reverseObligations(w,id,old.revision(),result.revisionId(),reason);
            store.save(result,"HOUSEHOLD_EXPENSE",body.split().method().name(),null,null,null,prepared.payers(),prepared.shares(),nets(prepared.payers(),prepared.shares()),reason);
            // Always apply the same detach policy. Shared responses never reveal another adult's private bridge.
            store.detachShared(w,id,actor());changed(actor(),"HOUSEHOLD_CORRECTED",result);return transactions.get(w,id);
        });
    }
    public Balances balances(UUID w) { return tx.execute(s->{household(w,false);return new Balances(store.balances(w),true,clock.instant());}); }
    private HouseholdStore.Event voidable(UUID w,UUID id) {
        household(w,true);var event=store.event(w,id);author(w,event);
        if(!Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND","CONTRIBUTION","ALLOWANCE_TRANSFER").contains(event.kind()))throw conflict("SPECIALIZED_ACTION_REQUIRED");
        if(event.kind().equals("ALLOWANCE_TRANSFER"))access.requireOwner(w);return event;
    }
    @Override public TransactionViews.VoidPreview previewVoid(UUID w,UUID id) {
        return tx.execute(s->{var event=voidable(w,id);var blockers=references.blockers(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_VOID);
            return new TransactionViews.VoidPreview(blockers.isEmpty(),blockers,List.of("Shared account movements and consumption on the original date","Member obligations; existing settlements remain","Private links detach; private cash and funding classification stay unchanged"),event.version());});
    }
    @Override public TransactionViews.Detail voidEvent(UUID w,UUID id,TransactionViews.Reason body,RequestCommand command) {
        UUID result=execute(w,"HOUSE_EVENT_VOID",command,()->{household(w,true);var event=store.event(w,id);var grant=household(w,true);if(!actor().equals(event.creator())&&!grant.role().equals("OWNER"))throw forbidden();},()->{
            var event=voidable(w,id);EntityTags.check(command.etag(),event.version());references.requireClear(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_VOID);
            var previous=store.allocation(w,id,event.revision());var written=writer.voidHousehold(new Change(w,id,event.version(),null),body.reason()).getFirst();
            store.reverseObligations(w,id,event.revision(),written.revisionId(),body.reason());
            store.save(written,event.kind(),previous.method(),previous.originalEventId(),previous.contributorId(),previous.dependentId(),
                previous.payers().stream().map(p->new Payer(UUID.randomUUID(),p.participantId(),p.sharedAccountId(),p.displayName(),p.amount(),p.originalPayerRowId())).toList(),previous.shares(),Map.of(),body.reason());
            store.detachShared(w,id,actor());changed(actor(),"HOUSEHOLD_VOIDED",written);return id;
        });return transactions.get(w,result);
    }
    public void voidImported(UUID w,UUID id,long version,String reason) {
        CommandExecutor.requireTransaction();access.requireOwner(w);var event=voidable(w,id);EntityTags.check(EntityTags.of(version),event.version());
        if(!event.kind().equals("HOUSEHOLD_EXPENSE"))throw conflict("SPECIALIZED_ACTION_REQUIRED");
        references.requireClear(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_VOID);
        var previous=store.allocation(w,id,event.revision());var written=writer.voidHousehold(new Change(w,id,event.version(),null),reason).getFirst();
        store.reverseObligations(w,id,event.revision(),written.revisionId(),reason);
        store.save(written,event.kind(),previous.method(),previous.originalEventId(),previous.contributorId(),previous.dependentId(),previous.payers().stream().map(p->new Payer(UUID.randomUUID(),p.participantId(),p.sharedAccountId(),p.displayName(),p.amount(),p.originalPayerRowId())).toList(),previous.shares(),Map.of(),reason);
        store.detachShared(w,id,actor());changed(actor(),"HOUSEHOLD_VOIDED",written);
    }
    @Override public Allocation revision(UUID w,UUID event,UUID revision) {
        CommandExecutor.requireTransaction();access.requireMember(w);return store.allocation(w,event,revision);
    }
    @Override public void requireParticipant(UUID w,UUID participant) {
        if(!"HOUSEHOLD".equals(access.requireMember(w).kind()))throw PlatformException.invalid("INVALID_PARTICIPANT_FILTER");
        store.person(w,participant);
    }
    private static Money sum(Collection<Money> amounts) { return amounts.stream().reduce(zero(),Money::plus); }
    private List<Payer> residualPayers(Allocation original,Map<UUID,Money> reductions) {
        return original.payers().stream().map(p->new Payer(p.id(),p.participantId(),p.sharedAccountId(),p.displayName(),p.amount().plus(reductions.getOrDefault(p.id(),zero()).negate()),null)).toList();
    }
    private List<Share> residualShares(Allocation original,Map<UUID,Money> reductions) {
        return original.shares().stream().map(p->new Share(p.participantId(),p.displayName(),p.responsibleAdultId(),p.responsibleAdultName(),p.amount().plus(reductions.getOrDefault(p.participantId(),zero()).negate()),null)).toList();
    }
    @Override public TransactionViews.Detail refund(UUID w,UUID id,TransactionViews.Refund body,RequestCommand command) {
        UUID refund=execute(w,"HOUSE_REFUND_CREATE",command,()->{household(w,true);author(w,store.event(w,id));},()->{
            var original=store.event(w,id);if(!original.kind().equals("HOUSEHOLD_EXPENSE"))throw conflict("SPECIALIZED_ACTION_REQUIRED");
            if(body.householdRefund()==null||body.accountId()!=null)throw PlatformException.invalid("HOUSEHOLD_REFUND_REQUIRED");
            references.requireClear(w,id,FinancialReferencePolicy.Action.REFUND);body.amount().input(false,false);
            var date=day(w,body.date());if(date.isBefore(original.date()))throw PlatformException.invalid("REFUND_BEFORE_PURCHASE");
            var allocation=store.allocation(w,id,original.revision());var payerUsed=new HashMap<>(store.refundedPayers(w,id));var shareUsed=new HashMap<>(store.refundedShares(w,id));
            var before=nets(residualPayers(allocation,payerUsed),residualShares(allocation,shareUsed));
            var payers=new ArrayList<Payer>();var shares=new ArrayList<Share>();var seen=new HashSet<UUID>();
            for(var input:body.householdRefund().payerReturns()) {
                input.amount().input(false,false);if(!seen.add(input.originalPayerRowId()))throw PlatformException.invalid("DUPLICATE_PAYER");
                var p=allocation.payers().stream().filter(v->v.id().equals(input.originalPayerRowId())).findFirst().orElseThrow(()->PlatformException.invalid("INVALID_REFUND_PAYER"));
                Money used=payerUsed.merge(p.id(),input.amount(),Money::plus);if(used.value().compareTo(p.amount().value())>0)throw conflict("REFUND_EXCEEDS_PAYER");
                payers.add(new Payer(UUID.randomUUID(),p.participantId(),p.sharedAccountId(),p.displayName(),input.amount(),p.id()));
            }
            seen.clear();
            for(var input:body.householdRefund().shareReductions()) {
                input.amount().input(false,false);if(!seen.add(input.participantId()))throw PlatformException.invalid("DUPLICATE_BENEFICIARY");
                var share=allocation.shares().stream().filter(v->v.participantId().equals(input.participantId())).findFirst().orElseThrow(()->PlatformException.invalid("INVALID_REFUND_SHARE"));
                Money used=shareUsed.merge(share.participantId(),input.amount(),Money::plus);if(used.value().compareTo(share.amount().value())>0)throw conflict("REFUND_EXCEEDS_SHARE");
                shares.add(new Share(share.participantId(),share.displayName(),share.responsibleAdultId(),share.responsibleAdultName(),input.amount(),null));
            }
            if(!sum(payers.stream().map(Payer::amount).toList()).equals(body.amount())||!sum(shares.stream().map(Share::amount).toList()).equals(body.amount()))throw PlatformException.invalid("REFUND_TOTAL_MISMATCH");
            var after=nets(residualPayers(allocation,payerUsed),residualShares(allocation,shareUsed));var delta=new TreeMap<UUID,Money>();
            before.forEach((p,a)->delta.put(p,a.negate()));after.forEach((p,a)->delta.merge(p,a,Money::plus));
            var draft=new Draft(w,Kind.HOUSEHOLD_REFUND,date,"Refund: "+original.title().substring(0,Math.min(192,original.title().length())),body.notes(),body.amount(),
                payers.stream().filter(p->p.sharedAccountId()!=null).map(p->new Posting(p.sharedAccountId(),p.amount())).toList(),List.of(new Effect(original.category(),"CONSUMPTION",body.amount().negate())));
            var result=writer.postExplained(command.key(),"MANUAL",List.of(draft),body.reason()).getFirst();
            store.save(result,"HOUSEHOLD_REFUND","EXACT",id,null,null,payers,shares,delta,body.reason());store.refundLink(w,result.eventId(),id);changed(actor(),"HOUSEHOLD_REFUNDED",result);return result.eventId();
        });return transactions.get(w,refund);
    }
    public TransactionViews.Detail contribute(UUID w,Contribution body,RequestCommand command) {
        UUID id=execute(w,"HOUSE_CONTRIBUTION",command,()->{var g=household(w,true);var p=person(w,body.participantId(),false);if(!p.kind().equals("ADULT"))throw PlatformException.invalid("ADULT_PAYER_REQUIRED");if(!g.actorId().equals(p.userId())&&!g.role().equals("OWNER"))throw forbidden();},()->{
            var result=writer.post(command.key(),"MANUAL",List.of(new Draft(w,Kind.CONTRIBUTION,day(w,body.date()),"Joint fund contribution",body.notes(),body.amount().input(false,false),List.of(new Posting(body.sharedAccountId(),body.amount())),List.of())),null).getFirst();
            store.save(result,"CONTRIBUTION",null,null,body.participantId(),null,List.of(),List.of(),Map.of(),"Joint funding; no member receivable");changed(actor(),"HOUSEHOLD_CONTRIBUTION",result);return result.eventId();
        });return transactions.get(w,id);
    }
    public TransactionViews.Detail allowance(UUID w,Allowance body,RequestCommand command) {
        UUID id=execute(w,"HOUSE_ALLOWANCE",command,()->{household(w,true);access.requireOwner(w);},()->{
            var dependent=person(w,body.dependentId(),false);if(!dependent.kind().equals("DEPENDENT"))throw PlatformException.invalid("DEPENDENT_REQUIRED");
            body.amount().input(false,false);
            if(body.toTrackedAccountId()!=null) {
                if(body.categoryId()!=null)throw PlatformException.invalid("TRACKED_ALLOWANCE_CATEGORY");
                var draft=new Draft(w,Kind.ALLOWANCE_TRANSFER,day(w,body.date()),"Tracked allowance: "+dependent.name(),body.notes(),body.amount(),List.of(new Posting(body.fromAccountId(),body.amount().negate()),new Posting(body.toTrackedAccountId(),body.amount())),List.of());
                var result=writer.post(command.key(),"MANUAL",List.of(draft),null).getFirst();store.save(result,"ALLOWANCE_TRANSFER",null,null,null,dependent.id(),List.of(),List.of(),Map.of(),"Tracked allowance transfer");changed(actor(),"HOUSEHOLD_ALLOWANCE",result);return result.eventId();
            }
            if(body.categoryId()==null)throw PlatformException.invalid("CATEGORY_REQUIRED");
            return post(w,command.key(),new SharedExpenseInput(body.date(),body.amount(),"Allowance: "+dependent.name(),body.notes(),body.categoryId(),List.of(new PayerInput(null,body.fromAccountId(),body.amount())),new Split(HouseholdMath.Method.EQUAL,List.of(new ShareInput(dependent.id(),null,null))),null),"MANUAL");
        });return transactions.get(w,id);
    }
}
