package com.tracker.finance.modules.freelance.infrastructure;

import static com.tracker.finance.modules.freelance.application.FreelanceViews.*;
import com.tracker.finance.modules.freelance.application.FreelanceStore;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class JdbcFreelanceStore implements FreelanceStore {
    private final JdbcTemplate db;
    public JdbcFreelanceStore(JdbcTemplate db){this.db=db;}
    private static <T> T one(List<T> found){
        return found.stream().findFirst().orElseThrow(()->new PlatformException(404,"RESOURCE_NOT_FOUND","This freelance record is unavailable."));
    }
    private static Money money(ResultSet r,String name)throws SQLException{return new Money(r.getBigDecimal(name));}
    private static UUID id(ResultSet r,String name)throws SQLException{return r.getObject(name,UUID.class);}
    public ZoneId zone(UUID w){return ZoneId.of(db.queryForObject("select timezone from workspaces where id=?",String.class,w));}
    private Client client(ResultSet r,int n)throws SQLException{
        return new Client(id(r,"id"),r.getString("name"),r.getString("email"),r.getString("notes"),r.getBoolean("archived"),r.getLong("version"));
    }
    public Client client(UUID w,UUID id){return one(db.query("select * from freelance_clients where workspace_id=? and id=?",this::client,w,id));}
    public List<Client> clients(UUID w,String query,boolean archived,UUID after,int limit){
        return db.query("""
            select * from freelance_clients where workspace_id=? and (? or not archived)
            and strpos(lower(name),lower(?))>0 and (cast(? as uuid) is null or id>?) order by id limit ?
            """,this::client,w,archived,query,after,after,limit);
    }
    public void createClient(UUID w,UUID id,ClientInput in){
        db.update("insert into freelance_clients(id,workspace_id,name,email,notes) values(?,?,?,?,?)",id,w,in.name(),in.email(),in.notes());
    }
    public void updateClient(UUID w,Client c){
        db.update("update freelance_clients set name=?,email=?,notes=?,archived=?,version=version+1 where workspace_id=? and id=?",
            c.name(),c.email(),c.notes(),c.archived(),w,c.id());
    }
    private static final String INVOICES="""
        select v.*,(status in ('OPEN','PART_PAID') and due_date<?) overdue from
        (select p.*,case when void_date is not null then 'VOIDED' when draft then 'DRAFT' when outstanding=0 then 'PAID'
        when cash_allocated+withholding_allocated>0 then 'PART_PAID' else 'OPEN' end status from invoice_positions p) v
        where workspace_id=?
        """;
    private Invoice invoice(ResultSet r,int n)throws SQLException{
        return new Invoice(id(r,"id"),id(r,"client_id"),r.getString("client_name"),r.getString("reference"),
            r.getObject("issued_date",LocalDate.class),r.getObject("due_date",LocalDate.class),money(r,"total"),money(r,"adjustment_total"),
            money(r,"cash_allocated"),money(r,"withholding_allocated"),money(r,"outstanding"),Status.valueOf(r.getString("status")),
            r.getBoolean("overdue"),r.getString("notes"),r.getLong("version"));
    }
    public Invoice invoice(UUID w,UUID id,LocalDate today){return one(db.query(INVOICES+" and id=?",this::invoice,today,w,id));}
    public List<Invoice> invoices(UUID w,InvoiceFilter f,LocalDate today,UUID after,int limit){
        var sql=new StringBuilder(INVOICES);
        var args=new ArrayList<Object>(List.of(today,w));
        if(f.clientId()!=null){sql.append(" and client_id=?");args.add(f.clientId());}
        if(f.status()!=null){sql.append(" and status=?");args.add(f.status().name());}
        if(f.from()!=null){sql.append(" and issued_date>=?");args.add(f.from());}
        if(f.to()!=null){sql.append(" and issued_date<=?");args.add(f.to());}
        if(f.overdue()){sql.append(" and due_date<? and status in ('OPEN','PART_PAID')");args.add(today);}
        if(after!=null){sql.append(" and id>?");args.add(after);}
        sql.append(" order by id limit ?");args.add(limit);
        return db.query(sql.toString(),this::invoice,args.toArray());
    }
    public void createInvoice(UUID w,UUID id,InvoiceInput in,LocalDate issued,LocalDate due){
        db.update("insert into invoices(id,workspace_id,client_id,reference,issued_date,due_date,total,notes,draft) values(?,?,?,?,?,?,?,?,?)",
            id,w,in.clientId(),in.reference().strip(),issued,due,in.total().value(),in.notes(),in.draft());
    }
    public void updateInvoice(UUID w,UUID id,String ref,LocalDate due,String notes,boolean draft,LocalDate voidDate){
        db.update("update invoices set reference=?,due_date=?,notes=?,draft=?,void_date=? where workspace_id=? and id=?",ref,due,notes,draft,voidDate,w,id);
    }
    public void changeInvoice(UUID w,UUID id,String action,LocalDate date,Money amount,String reason,UUID actor,UUID receipt){
        db.update("""
            with changed as (update invoices set version=version+1,updated_at=now() where workspace_id=? and id=? returning version)
            insert into invoice_changes(id,workspace_id,invoice_id,version,action,effective_date,amount,reason,actor_id,receipt_event_id)
            select gen_random_uuid(),?,?,version,?,?,?,?,?,? from changed
            """,w,id,w,id,action,date,amount.value(),reason,actor,receipt);
    }
    public List<InvoiceChange> changes(UUID w,UUID invoice,long before,int limit){
        return db.query("select * from invoice_changes where workspace_id=? and invoice_id=? and version<? order by version desc limit ?",
            (r,n)->new InvoiceChange(r.getLong("version"),r.getString("action"),r.getObject("effective_date",LocalDate.class),money(r,"amount"),
                r.getString("reason"),r.getTimestamp("recorded_at").toInstant(),id(r,"receipt_event_id")),w,invoice,before,limit);
    }
    private Allocation allocation(ResultSet r)throws SQLException{
        return new Allocation(id(r,"invoice_id"),money(r,"cash"),money(r,"withholding"),r.getString("withholding_date"),r.getString("reference"));
    }
    public List<InvoicePayment> payments(UUID w,UUID invoice,UUID after,int limit){
        return db.query("""
            select * from current_invoice_allocations where workspace_id=? and invoice_id=?
            and (cast(? as uuid) is null or event_id>?) order by event_id limit ?
            """,(r,n)->new InvoicePayment(id(r,"event_id"),r.getObject("receipt_date",LocalDate.class),allocation(r)),w,invoice,after,after,limit);
    }
    public Source source(UUID w,UUID event){
        return one(db.query("""
            select e.kind,e.state,e.version,r.amount,r.effective_date from financial_events e join event_revisions r on r.id=e.current_revision_id
            where e.workspace_id=? and e.id=?
            """,(r,n)->new Source(event,r.getString("kind"),r.getString("state"),money(r,"amount"),r.getObject("effective_date",LocalDate.class),r.getLong("version")),w,event));
    }
    public UUID incomeCategory(UUID w){
        return db.queryForObject("select id from categories where workspace_id=? and is_default and applicable_type='INCOME'",UUID.class,w);
    }
    public boolean registered(UUID w,UUID e){return db.queryForObject("select exists(select 1 from freelance_receipts where workspace_id=? and event_id=?)",Boolean.class,w,e);}
    public boolean allocated(UUID w,UUID e){return db.queryForObject("select exists(select 1 from freelance_receipt_positions where workspace_id=? and event_id=? and (allocated_cash>0 or withholding>0))",Boolean.class,w,e);}
    public void register(UUID w,UUID event){db.update("insert into freelance_receipts(workspace_id,event_id) values(?,?)",w,event);}
    public long allocationVersion(UUID w,UUID e){return db.queryForObject("select version from freelance_receipts where workspace_id=? and event_id=?",Long.class,w,e);}
    public void saveRevision(UUID w,UUID e,long version,String reason,UUID actor,List<Allocation> rows,Money claimCash){
        db.update("insert into receipt_revisions(workspace_id,event_id,version,reason,actor_id,claim_cash) values(?,?,?,?,?,?)",w,e,version,reason,actor,claimCash.value());
        for(var row:rows){
            db.update("""
                insert into receipt_invoice_allocations(workspace_id,event_id,version,invoice_id,cash,withholding,withholding_date,reference)
                values(?,?,?,?,?,?,?,?)
                """,w,e,version,row.invoiceId(),row.cashAmount().value(),row.withholdingAmount().value(),
                row.withholdingDate()==null?null:LocalDate.parse(row.withholdingDate()),row.reference());
        }
    }
    public void publish(UUID w,UUID e,long version){db.update("update freelance_receipts set version=? where workspace_id=? and event_id=?",version,w,e);}
    private Receipt receipt(ResultSet r,int n)throws SQLException{
        Money cash=money(r,"cash_amount"),allocated=money(r,"allocated_cash");
        return new Receipt(id(r,"event_id"),r.getObject("effective_date",LocalDate.class),r.getString("title"),cash,allocated,
            money(r,"withholding"),cash.plus(allocated.negate()),r.getString("receipt_status"),r.getLong("version"));
    }
    public Receipt receipt(UUID w,UUID e){return one(db.query("select * from freelance_receipt_positions where workspace_id=? and event_id=?",this::receipt,w,e));}
    public List<Receipt> receipts(UUID w,UUID after,int limit){
        return db.query("select * from freelance_receipt_positions where workspace_id=? and (cast(? as uuid) is null or event_id>?) order by event_id limit ?",this::receipt,w,after,after,limit);
    }
    public List<Allocation> allocations(UUID w,UUID e,long version){
        return db.query("select * from receipt_invoice_allocations where workspace_id=? and event_id=? and version=? order by invoice_id",(r,n)->allocation(r),w,e,version);
    }
    public List<AllocationRevision> history(UUID w,UUID e,long before,int limit){
        return db.query("select * from receipt_revisions where workspace_id=? and event_id=? and version<? order by version desc limit ?",
            (r,n)->new AllocationRevision(r.getLong("version"),r.getTimestamp("recorded_at").toInstant(),r.getString("reason"),allocations(w,e,r.getLong("version"))),w,e,before,limit);
    }
    public Money outstandingThrough(UUID w,LocalDate through){
        return new Money(db.queryForObject("""
            select coalesce(sum(i.total
               +coalesce((select sum(amount) from invoice_changes j where j.invoice_id=i.id and j.effective_date<=?),0)
               -coalesce((select sum(case when a.receipt_date<=? then a.cash else 0 end
                  +case when a.withholding_date<=? then a.withholding else 0 end)
                  from current_invoice_allocations a where a.workspace_id=i.workspace_id and a.invoice_id=i.id),0)),0)
            from invoices i where workspace_id=? and not draft and issued_date<=? and (void_date is null or void_date>?)
            """,java.math.BigDecimal.class,through,through,through,w,through,through));
    }
    public Money withholding(UUID w,LocalDate from,LocalDate to){
        return new Money(db.queryForObject("select coalesce(sum(withholding),0) from current_invoice_allocations where workspace_id=? and withholding_date between ? and ?",java.math.BigDecimal.class,w,from,to));
    }
}
