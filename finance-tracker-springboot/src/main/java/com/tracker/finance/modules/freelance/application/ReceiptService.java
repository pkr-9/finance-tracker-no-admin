package com.tracker.finance.modules.freelance.application;

import static com.tracker.finance.modules.freelance.application.FreelanceViews.*;
import static com.tracker.finance.modules.freelance.application.FreelanceAccess.conflict;
import static com.tracker.finance.modules.freelance.application.InvoiceService.ZERO;
import com.tracker.finance.modules.freelance.domain.InvoiceAmounts;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.LocalDate;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public final class ReceiptService {
    private final FreelanceStore store;
    private final FreelanceAccess access;
    private final LedgerWriter ledger;
    private final FinancialReferences references;
    private final ObjectProvider<ReceiptClaimAllocations> claims;
    public ReceiptService(FreelanceStore store,FreelanceAccess access,LedgerWriter ledger,FinancialReferences references,ObjectProvider<ReceiptClaimAllocations> claims){
        this.store=store;this.access=access;this.ledger=ledger;this.references=references;this.claims=claims;
    }
    public ReceiptPage list(UUID w,Integer limit,String cursor){
        return access.read(w,()->{
            int size=CursorCodec.limit(limit);String scope="receipts:"+w;
            var rows=store.receipts(w,access.after(scope,cursor),size+1);
            var items=rows.stream().limit(size).toList();
            return new ReceiptPage(items,rows.size()>size?access.cursor(scope,items.getLast().eventId()):null);
        });
    }
    public ReceiptDetail detail(UUID w,UUID id,Long before,Integer limit){
        return access.read(w,()->{
            var receipt=store.receipt(w,id);
            int size=CursorCodec.limit(limit==null?10:limit);
            var rows=store.history(w,id,before==null?Long.MAX_VALUE:before,size+1);
            return new ReceiptDetail(receipt,rows.stream().limit(size).map(row->new AllocationRevision(row.version(),row.recordedAt(),row.reason(),row.allocations(),
                claims.getIfAvailable()==null?List.of():claims.getObject().read(w,id,row.version()))).toList(),rows.size()>size?rows.get(size-1).version():null);
        });
    }
    private UUID event(UUID w,ReceiptInput in,RequestCommand cmd,LocalDate today){
        if(in.existingEventId()!=null){
            if(in.newReceipt()!=null)throw PlatformException.invalid("CHOOSE_ONE_CASH_SOURCE");
            UUID id=in.existingEventId();var source=store.source(w,id);
            if(!"POSTED".equals(source.state()) || !"INCOME".equals(source.kind()))throw conflict("INELIGIBLE_RECEIPT","Choose a posted income in this freelance area.");
            if(store.registered(w,id))throw conflict("RECEIPT_EXISTS","Review or replace the allocations on the existing receipt.");
            references.requireClear(w,id,FinancialReferencePolicy.Action.CORRECT);
            return id;
        }
        Draft draft;
        if(in.newReceipt()==null){
            if(in.invoiceAllocations().stream().noneMatch(a->a.withholdingAmount().value().signum()>0))
                throw PlatformException.invalid("CASH_OR_WITHHOLDING_REQUIRED");
            draft=new Draft(w,Kind.WITHHOLDING_ONLY,today,"Recorded withholding",null,ZERO,List.of(),List.of());
        }else{
            var input=in.newReceipt();Money cash=input.cashAmount().input(false,false);
            var date=FinancialDates.day(input.date());
            if(date.isAfter(today))throw PlatformException.invalid("INVALID_ACTUAL_DATE");
            draft=new Draft(w,Kind.RECEIPT,date,input.title().strip(),input.notes(),cash,List.of(new Posting(input.accountId(),cash)),
                List.of(new Effect(store.incomeCategory(w),"INCOME",cash,input.accountId())));
        }
        return ledger.post(cmd.key(),"MANUAL",List.of(draft),null).getFirst().eventId();
    }
    public ReceiptDetail create(UUID w,ReceiptInput in,RequestCommand cmd){
        UUID id=access.command(w,"RECEIPT_CREATE",cmd,()->{
            var today=access.today(w);UUID event=event(w,in,cmd,today);store.register(w,event);
            allocate(w,event,1,in.invoiceAllocations(),in.reimbursementAllocations(),null,today);
            return event;
        });
        return detail(w,id,null,null);
    }
    public ReceiptDetail replace(UUID w,UUID event,AllocationEdit in,RequestCommand cmd){
        access.command(w,"RECEIPT_ALLOCATE",cmd,()->{
            var receipt=store.receipt(w,event);EntityTags.check(cmd.etag(),receipt.version());
            if(!"ACTIVE".equals(receipt.status()))throw conflict("RECEIPT_CLOSED","Only active income and withholding entries can receive allocations.");
            if(!store.allocated(w,event))references.requireClear(w,event,FinancialReferencePolicy.Action.CORRECT);
            allocate(w,event,store.allocationVersion(w,event)+1,in.invoiceAllocations(),in.reimbursementAllocations(),LedgerRules.reason(in.reason()),access.today(w));
            return event;
        });
        return detail(w,event,null,null);
    }
    private Money claimCash(List<ClaimAllocation> requested){
        if(!requested.isEmpty() && claims.getIfAvailable()==null)throw PlatformException.invalid("REIMBURSEMENTS_UNAVAILABLE");
        Money sum=ZERO;var seen=new HashSet<UUID>();
        for(var row:requested){
            if(!seen.add(row.claimId()))throw PlatformException.invalid("DUPLICATE_CLAIM");
            sum=sum.plus(row.cashAmount().input(false,false));
        }
        return sum;
    }
    private void allocate(UUID w,UUID event,long version,List<Allocation> rows,List<ClaimAllocation> requested,String reason,LocalDate today){
        var claimRows=requested==null?List.<ClaimAllocation>of():requested;
        Money recovery=claimCash(claimRows),totalCash=recovery;
        Map<UUID,Money> previous=new HashMap<>();
        if(version>1) for(var a:store.allocations(w,event,version-1))previous.put(a.invoiceId(),a.cashAmount().plus(a.withholdingAmount()));
        var touched=new TreeSet<>(previous.keySet());
        var amounts=new HashMap<UUID,Money>();
        for(var row:rows){
            var sum=InvoiceAmounts.allocation(row.cashAmount(),row.withholdingAmount(),row.withholdingDate(),row.reference(),today);
            if(amounts.putIfAbsent(row.invoiceId(),sum)!=null)throw PlatformException.invalid("DUPLICATE_INVOICE_ALLOCATION");
            totalCash=totalCash.plus(row.cashAmount());
            touched.add(row.invoiceId());
        }
        var source=store.source(w,event);
        InvoiceAmounts.requireCash(totalCash,source.cash());
        for(UUID invoice:touched){
            var saved=store.invoice(w,invoice,today);
            InvoiceAmounts.requireOutstanding(amounts.getOrDefault(invoice,ZERO),saved.outstanding(),previous.getOrDefault(invoice,ZERO));
            if(saved.status()==Status.DRAFT || saved.status()==Status.VOIDED)
                throw conflict("INVOICE_ALLOCATION_LIMIT","Review the invoice status and its remaining outstanding amount.");
            store.changeInvoice(w,invoice,"ALLOCATIONS",today,ZERO,reason,access.actor(),event);
            access.changed("INVOICE","INVOICE_ALLOCATED",invoice,saved.version()+1);
        }
        store.saveRevision(w,event,version,reason,access.actor(),rows,recovery);
        var policy=claims.getIfAvailable();
        if(policy!=null)policy.replace(w,event,version,claimRows);
        store.publish(w,event,version);
        access.changed("RECEIPT","RECEIPT_ALLOCATED",event,version);
    }
}
