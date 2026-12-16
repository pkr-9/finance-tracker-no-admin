package com.tracker.finance.modules.freelance.application;

import static com.tracker.finance.modules.freelance.application.BusinessViews.*;
import static com.tracker.finance.modules.freelance.application.FreelanceAccess.conflict;
import com.tracker.finance.modules.freelance.domain.BusinessMath;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public final class TaxService {
    private final FreelanceAccess access;
    private final FreelanceStore freelance;
    private final BusinessStore store;
    private final BusinessService business;
    private final LedgerWriter ledger;
    private final FinancialReferences references;
    public TaxService(FreelanceAccess access,FreelanceStore freelance,BusinessStore store,BusinessService business,LedgerWriter ledger,FinancialReferences references){
        this.access=access;this.freelance=freelance;this.store=store;this.business=business;this.ledger=ledger;this.references=references;
    }
    private TaxPlan read(UUID w,int year){
        var start=BusinessMath.start(year);var end=BusinessMath.end(year);
        var plan=store.plan(w,year);var payments=store.payments(w,year);
        Money paid=Money.parse("0");for(var p:payments)if(p.active())paid=paid.plus(p.amount());
        Money withholding=freelance.withholding(w,start,end),estimate=plan.map(BusinessStore.Plan::estimate).orElse(null);
        return new TaxPlan(year,start,end,estimate,withholding,paid,estimate==null?null:estimate.plus(withholding.negate()).plus(paid.negate()),
            plan.map(BusinessStore.Plan::notes).orElse(null),plan.map(BusinessStore.Plan::version).orElse(null),payments,store.dates(w,year),
            List.of("Enter your annual estimate, with professional advice if needed.","Recorded withholding uses the dates you supplied.","Planned payments affect reminders only. Negative remaining amount is a planning excess."));
    }
    public TaxPlan get(UUID w,int year){BusinessMath.start(year);return access.read(w,()->read(w,year));}
    public TaxPlan save(UUID w,int year,TaxEstimate in,String etag,String none){
        BusinessMath.start(year);
        return access.edit(w,()->{
            var old=store.plan(w,year);
            if(old.isPresent()&&"*".equals(none))throw new PlatformException(412,"STALE_VERSION","This plan already exists. Reload it before editing.");
            if(old.isPresent())EntityTags.check(etag,old.get().version());
            else if(!"*".equals(none))throw new PlatformException(428,"PRECONDITION_REQUIRED","Use If-None-Match * to create this plan.");
            in.estimatedLiability().input(true,false);
            store.ensurePlan(w,year);store.estimate(w,year,in);
            var saved=store.plan(w,year).orElseThrow();
            business.changed(w,saved.id(),"TAX_ESTIMATE_SAVED",saved.version(),null,in);
            return read(w,year);
        });
    }
    public TaxPayment payment(UUID w,int year,TaxPaymentInput in,RequestCommand cmd){
        BusinessMath.start(year);
        // Actual creation uses the ledger writer inside this command's transaction.
        UUID id=access.command(w,"TAX_PAYMENT",cmd,()->{
            if((in.existingEventId()==null)==(in.newPayment()==null))throw PlatformException.invalid("CHOOSE_ONE_CASH_SOURCE");
            if(store.payments(w,year).size()>=100)throw conflict("TAX_PAYMENT_LIMIT","A tax year supports up to 100 payment records.");
            UUID event=in.existingEventId();
            if(event==null)event=newPayment(w,year,in.newPayment(),cmd);
            var cost=store.cost(w,event);BusinessMath.inYear(cost.date(),year);
            if(!cost.net().equals(cost.amount()))throw conflict("TAX_PAYMENT_REFUNDED","Choose a payment without refunds.");
            references.requireClear(w,event,FinancialReferencePolicy.Action.CORRECT);
            business.classify(w,event,Nature.TAX,Money.parse("100"),TaxReview.NOT_DEDUCTIBLE,null,"Tax payment linked to worksheet");
            UUID created=UUID.randomUUID();store.addPayment(w,year,created,event,in.reference());
            business.changed(w,created,"TAX_PAYMENT_LINKED",1,null,Map.of("eventId",event,"year",year));
            return created;
        });
        return access.read(w,()->store.payment(w,year,id));
    }
    private UUID newPayment(UUID w,int year,NewTaxPayment in,RequestCommand cmd){
        var date=FinancialDates.day(in.date());BusinessMath.inYear(date,year);
        if(date.isAfter(access.today(w)))throw PlatformException.invalid("INVALID_ACTUAL_DATE");
        Money amount=in.amount().input(false,false);
        var draft=new LedgerWriter.Draft(w,LedgerWriter.Kind.EXPENSE,date,in.title()==null?"Tax payment":LedgerRules.name(in.title()),in.notes(),amount,
            List.of(new LedgerWriter.Posting(in.accountId(),amount.negate())),
            List.of(new LedgerWriter.Effect(store.expenseCategory(w),"TAX_PAYMENT",amount,in.accountId())));
        return ledger.post(cmd.key(),"MANUAL",List.of(draft),null).getFirst().eventId();
    }
    public TaxPlan unlink(UUID w,int year,UUID id,String reason,RequestCommand cmd){
        BusinessMath.start(year);
        access.command(w,"TAX_PAYMENT_UNLINK",cmd,()->{
            var p=store.payment(w,year,id);EntityTags.check(cmd.etag(),p.version());
            if(!p.active())throw conflict("PAYMENT_UNLINKED","This payment is already unlinked.");
            store.unlinkPayment(w,year,id);
            for(var date:store.dates(w,year))if(id.equals(date.completedPaymentId())){
                store.updateDate(w,year,date.id(),date.dueDate(),date.amount(),date.notes(),null);
                business.changed(w,date.id(),"TAX_DATE_REOPENED",date.version()+1,LedgerRules.reason(reason),Map.of("unlinkedPaymentId",id));
            }
            business.changed(w,id,"TAX_PAYMENT_UNLINKED",p.version()+1,LedgerRules.reason(reason),Map.of("eventId",p.eventId()));
            return id;
        });
        return get(w,year);
    }
    public TaxDate addDate(UUID w,int year,TaxDateInput in,RequestCommand cmd){
        BusinessMath.start(year);
        UUID id=access.command(w,"TAX_DATE_CREATE",cmd,()->{
            BusinessMath.inYear(FinancialDates.day(in.dueDate()),year);in.amount().input(false,false);
            if(store.dates(w,year).size()>=100)throw conflict("TAX_DATE_LIMIT","A tax year supports up to 100 planned dates.");
            UUID created=UUID.randomUUID();store.addDate(w,year,created,in);
            business.changed(w,created,"TAX_DATE_CREATED",1,null,in);return created;
        });
        return access.read(w,()->store.date(w,year,id));
    }
    public TaxDate editDate(UUID w,int year,UUID id,TaxDateEdit in,String etag){
        BusinessMath.start(year);
        return access.edit(w,()->{
            var saved=store.date(w,year,id);EntityTags.check(etag,saved.version());
            LocalDate date=in.dueDate()==null?saved.dueDate():FinancialDates.day(in.dueDate());BusinessMath.inYear(date,year);
            Money amount=in.amount()==null?saved.amount():in.amount().input(false,false);
            UUID payment=in.changesCompletion()?in.completedPaymentId():saved.completedPaymentId();
            if(payment!=null&&!store.payment(w,year,payment).active())throw conflict("PAYMENT_UNLINKED","Choose an active payment from this tax year.");
            store.updateDate(w,year,id,date,amount,in.notes()==null?saved.notes():in.notes(),payment);
            var result=store.date(w,year,id);business.changed(w,id,"TAX_DATE_UPDATED",result.version(),null,result);return result;
        });
    }
    public void deleteDate(UUID w,int year,UUID id,String etag){
        BusinessMath.start(year);
        access.edit(w,()->{
            var saved=store.date(w,year,id);EntityTags.check(etag,saved.version());store.deleteDate(w,year,id);
            business.changed(w,id,"TAX_DATE_DELETED",saved.version()+1,null,saved);return null;
        });
    }
}
