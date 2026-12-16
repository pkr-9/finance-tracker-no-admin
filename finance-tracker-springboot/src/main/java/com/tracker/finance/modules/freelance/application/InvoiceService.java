package com.tracker.finance.modules.freelance.application;

import static com.tracker.finance.modules.freelance.application.FreelanceViews.*;
import static com.tracker.finance.modules.freelance.application.FreelanceAccess.conflict;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.modules.freelance.domain.InvoiceAmounts;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.LocalDate;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public final class InvoiceService {
    static final Money ZERO=Money.parse("0");
    private final FreelanceStore store;
    private final FreelanceAccess access;
    public InvoiceService(FreelanceStore store,FreelanceAccess access){this.store=store;this.access=access;}
    public ClientPage clients(UUID w,String q,boolean archived,Integer limit,String cursor){
        if(q!=null && q.length()>100) throw PlatformException.invalid("SEARCH_TOO_LONG");
        return access.read(w,()->{
            int size=CursorCodec.limit(limit);String search=Objects.toString(q,"");
            String scope="clients:"+w+":"+archived+":"+search;
            var rows=store.clients(w,search,archived,access.after(scope,cursor),size+1);
            var page=rows.stream().limit(size).toList();
            return new ClientPage(page,rows.size()>size?access.cursor(scope,page.getLast().id()):null);
        });
    }
    public Client createClient(UUID w,ClientInput input,RequestCommand cmd){
        UUID id=access.command(w,"CLIENT_CREATE",cmd,()->{
            UUID created=UUID.randomUUID();
            store.createClient(w,created,new ClientInput(LedgerRules.name(input.name()),input.email(),input.notes()));
            access.changed("CLIENT","CLIENT_CREATED",created,1);
            return created;
        });
        return access.read(w,()->store.client(w,id));
    }
    public Client editClient(UUID w,UUID id,ClientEdit input,String etag){
        return access.edit(w,()->{
            var c=store.client(w,id);EntityTags.check(etag,c.version());
            if(input.name==null && input.archived==null && !input.changesEmail() && !input.changesNotes())throw PlatformException.invalid("EMPTY_UPDATE");
            store.updateClient(w,new Client(id,input.name==null?c.name():LedgerRules.name(input.name),
                input.changesEmail()?input.email:c.email(),input.changesNotes()?input.notes:c.notes(),
                input.archived==null?c.archived():input.archived,c.version()));
            access.changed("CLIENT","CLIENT_UPDATED",id,c.version()+1);return store.client(w,id);
        });
    }
    public InvoicePage invoices(UUID w,FreelanceStore.InvoiceFilter filter,Integer limit,String cursor){
        return access.read(w,()->{
            if(filter.clientId()!=null)store.client(w,filter.clientId());
            if(filter.from()!=null && filter.to()!=null && filter.from().isAfter(filter.to()))throw PlatformException.invalid("INVALID_DATE_RANGE");
            int size=CursorCodec.limit(limit);String scope="invoices:"+w+":"+filter;
            var rows=store.invoices(w,filter,access.today(w),access.after(scope,cursor),size+1);
            var page=rows.stream().limit(size).toList();
            return new InvoicePage(page,rows.size()>size?access.cursor(scope,page.getLast().id()):null);
        });
    }
    public InvoiceDetail detail(UUID w,UUID id,Long before,String paymentCursor,Integer limit){
        return access.read(w,()->{
            var invoice=store.invoice(w,id,access.today(w));int size=CursorCodec.limit(limit);
            String scope="invoice-payments:"+w+":"+id;
            var changes=store.changes(w,id,before==null?Long.MAX_VALUE:before,size+1);
            var payments=store.payments(w,id,access.after(scope,paymentCursor),size+1);
            return new InvoiceDetail(invoice,changes.stream().limit(size).toList(),payments.stream().limit(size).toList(),
                changes.size()>size?changes.get(size-1).version():null,payments.size()>size?access.cursor(scope,payments.get(size-1).eventId()):null);
        });
    }
    private Invoice read(UUID w,UUID id){return access.read(w,()->store.invoice(w,id,access.today(w)));}
    private static void dates(LocalDate issued,LocalDate due,LocalDate today){
        if(issued.isAfter(today)||due.isBefore(issued))throw PlatformException.invalid("INVALID_INVOICE_DATES");
    }
    static void uniqueReference(Runnable save){
        try{save.run();}catch(DuplicateKeyException ex){throw conflict("DUPLICATE_INVOICE_REFERENCE","This client already has an invoice with that reference.");}
    }
    private void change(UUID w,UUID id,String action,LocalDate date,Money amount,String reason,long version){
        store.changeInvoice(w,id,action,date,amount,reason,access.actor(),null);
        access.changed("INVOICE","INVOICE_"+action,id,version);
    }
    public Invoice create(UUID w,InvoiceInput input,RequestCommand cmd){
        UUID id=access.command(w,"INVOICE_CREATE",cmd,()->{
            if(store.client(w,input.clientId()).archived())throw conflict("CLIENT_ARCHIVED","Restore the client before tracking a new invoice.");
            LocalDate issued=FinancialDates.day(input.issuedDate()),due=FinancialDates.day(input.dueDate());
            dates(issued,due,access.today(w));input.total().input(false,false);LedgerRules.name(input.reference());
            UUID created=UUID.randomUUID();
            uniqueReference(()->store.createInvoice(w,created,input,issued,due));
            change(w,created,input.draft()?"DRAFTED":"OPENED",issued,ZERO,null,1);return created;
        });
        return read(w,id);
    }
    public Invoice edit(UUID w,UUID id,InvoiceEdit input,String etag){
        return access.edit(w,()->{
            LocalDate today=access.today(w);var i=store.invoice(w,id,today);EntityTags.check(etag,i.version());
            if(i.status()==Status.VOIDED || Boolean.TRUE.equals(input.draft) && i.status()!=Status.DRAFT)
                throw conflict("INVOICE_STATE","An opened invoice cannot return to draft. A voided invoice is final.");
            if(input.reference==null && input.dueDate==null && input.draft==null && !input.changesNotes())throw PlatformException.invalid("EMPTY_UPDATE");
            var due=input.dueDate==null?i.dueDate():FinancialDates.day(input.dueDate);
            dates(i.issuedDate(),due,today);
            String ref=input.reference==null?i.reference():LedgerRules.name(input.reference);
            boolean draft=input.draft==null?i.status()==Status.DRAFT:input.draft;
            uniqueReference(()->store.updateInvoice(w,id,ref,due,input.changesNotes()?input.notes:i.notes(),draft,null));
            change(w,id,i.status()==Status.DRAFT&&!draft?"OPENED":"UPDATED",today,ZERO,LedgerRules.reason(input.reason),i.version()+1);
            return store.invoice(w,id,today);
        });
    }
    public Invoice adjust(UUID w,UUID id,InvoiceAdjustment input,RequestCommand cmd){
        access.command(w,"INVOICE_ADJUST",cmd,()->{
            LocalDate today=access.today(w);var i=store.invoice(w,id,today);EntityTags.check(cmd.etag(),i.version());
            if(i.status()==Status.VOIDED || i.status()==Status.DRAFT)throw conflict("INVOICE_STATE","Open the invoice before adjusting it.");
            LocalDate date=FinancialDates.day(input.date());Money amount=input.amount();
            if(date.isBefore(i.issuedDate())||date.isAfter(today))throw PlatformException.invalid("INVALID_ADJUSTMENT_DATE");
            InvoiceAmounts.requireAdjustment(i.total(),i.adjustmentTotal(),i.outstanding(),amount);
            change(w,id,"ADJUSTED",date,amount,LedgerRules.reason(input.reason()),i.version()+1);return id;
        });
        return read(w,id);
    }
    public Invoice voidInvoice(UUID w,UUID id,InvoiceReason input,RequestCommand cmd){
        access.command(w,"INVOICE_VOID",cmd,()->{
            LocalDate today=access.today(w);var i=store.invoice(w,id,today);EntityTags.check(cmd.etag(),i.version());
            if(i.status()==Status.VOIDED || i.cashAllocated().plus(i.withholdingAllocated()).value().signum()!=0)
                throw conflict("INVOICE_VOID_BLOCKED","Remove current receipt allocations before voiding this invoice.");
            store.updateInvoice(w,id,i.reference(),i.dueDate(),i.notes(),i.status()==Status.DRAFT,today);
            change(w,id,"VOIDED",today,ZERO,LedgerRules.reason(input.reason()),i.version()+1);return id;
        });
        return read(w,id);
    }
}
