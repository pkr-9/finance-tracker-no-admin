package com.tracker.finance.modules.freelance.infrastructure;

import com.tracker.finance.modules.freelance.application.*;
import static com.tracker.finance.modules.freelance.application.BusinessViews.*;
import com.tracker.finance.modules.freelance.application.FreelanceViews.ClaimAllocation;
import com.tracker.finance.modules.ledger.application.LedgerConsumptionObserver;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class JdbcBusinessStore implements BusinessStore {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ObjectProvider<LedgerConsumptionObserver> observers;
    public JdbcBusinessStore(JdbcTemplate db,ObjectMapper json,ObjectProvider<LedgerConsumptionObserver> observers){
        this.db=db;this.json=json;this.observers=observers;
    }
    private static <T> T one(List<T> rows){
        if(rows.isEmpty())throw new PlatformException(404,"RESOURCE_NOT_FOUND","This record is unavailable.");
        return rows.getFirst();
    }
    private static UUID id(ResultSet r,String key)throws SQLException{return r.getObject(key,UUID.class);}
    private static Money money(ResultSet r,String key)throws SQLException{return new Money(r.getBigDecimal(key));}
    public UUID expenseCategory(UUID w){return db.queryForObject("select id from categories where workspace_id=? and is_default and applicable_type='EXPENSE'",UUID.class,w);}
    public Cost cost(UUID w,UUID event){
        return one(db.query("""
            select e.id,e.version,r.amount,r.effective_date,r.title,r.amount-coalesce((
              select sum(x.amount) from event_links l join financial_events f on f.id=l.source_event_id and f.state='POSTED'
              join event_revisions x on x.id=f.current_revision_id where l.workspace_id=e.workspace_id and l.target_event_id=e.id and l.link_type='REFUND_OF'
            ),0) net from financial_events e join event_revisions r on r.id=e.current_revision_id
            where e.workspace_id=? and e.id=? and e.kind='EXPENSE' and e.state='POSTED'
            """,(r,n)->new Cost(id(r,"id"),money(r,"amount"),money(r,"net"),r.getObject("effective_date",LocalDate.class),r.getLong("version"),r.getString("title")),w,event));
    }
    public Classification classification(UUID w,UUID event){
        var rows=db.query("select * from business_classifications where workspace_id=? and event_id=?",
            (r,n)->new Classification(event,Nature.valueOf(r.getString("nature")),money(r,"business_use_percent"),
                TaxReview.valueOf(r.getString("tax_review")),id(r,"client_id"),r.getLong("version")),w,event);
        return rows.isEmpty()?new Classification(event,Nature.OPERATING,Money.parse("100"),TaxReview.NEEDS_REVIEW,null,0):rows.getFirst();
    }
    public void classify(UUID w,Classification c){
        db.update("""
            insert into business_classifications(workspace_id,event_id,nature,business_use_percent,tax_review,client_id,version)
            values(?,?,?,?,?,?,?) on conflict(event_id) do update set nature=excluded.nature,business_use_percent=excluded.business_use_percent,
            tax_review=excluded.tax_review,client_id=excluded.client_id,version=excluded.version
            """,w,c.eventId(),c.nature().name(),c.businessUsePercent().value(),c.taxReview().name(),c.clientId(),c.version());
    }
    public List<BusinessChange> history(UUID w,UUID id,long before,int limit){
        return db.query("select * from business_changes where workspace_id=? and resource_id=? and version<? order by version desc limit ?",
            (r,n)->new BusinessChange(r.getString("action"),r.getLong("version"),r.getString("reason"),r.getTimestamp("recorded_at").toInstant(),r.getString("facts")),w,id,before,limit);
    }
    public void history(UUID w,UUID resource,String action,long version,String reason,UUID actor,Object facts){
        db.update("insert into business_changes(id,workspace_id,resource_id,action,version,reason,actor_id,facts) values(?,?,?,?,?,?,?,cast(? as jsonb))",
            UUID.randomUUID(),w,resource,action,version,reason,actor,json.writeValueAsString(facts));
    }
    public void consumptionChanged(UUID w,UUID event){
        var periods=new HashSet<LedgerConsumptionObserver.Period>();
        db.query("""
            select distinct date_trunc('month',effective_date)::date as month from ledger_original_effects
            where workspace_id=? and (event_id=? or event_id in(select source_event_id from event_links where workspace_id=? and target_event_id=? and link_type='REFUND_OF'))
            """,r->{periods.add(new LedgerConsumptionObserver.Period(w,YearMonth.from(r.getObject("month",LocalDate.class))));},w,event,w,event);
        observers.orderedStream().forEach(o->o.changed(Set.copyOf(periods)));
    }
    private static final String CLAIMS="""
        select p.*,c.name client_name,r.title,case when p.waived then 'WAIVED' when p.outstanding=0 then 'RECOVERED'
        when p.recovered>0 then 'PART_RECOVERED' else 'OPEN' end status
        from claim_positions p join freelance_clients c on c.id=p.client_id
        join financial_events e on e.id=p.cost_event_id join event_revisions r on r.id=e.current_revision_id
        """;
    private Claim claim(ResultSet r,int n)throws SQLException{return new Claim(id(r,"id"),id(r,"client_id"),r.getString("client_name"),
        id(r,"cost_event_id"),r.getString("title"),money(r,"expected_amount"),money(r,"recovered"),money(r,"outstanding"),r.getBoolean("waived"),r.getString("status"),r.getString("notes"),r.getLong("version"));}
    public List<Claim> claims(UUID w,UUID client,String status,UUID after,int limit){
        return db.query("select * from ("+CLAIMS+") p where workspace_id=? and (cast(? as uuid) is null or client_id=?) and (cast(? as text) is null or status=?) and (cast(? as uuid) is null or id>?) order by id limit ?",
            this::claim,w,client,client,status,status,after,after,limit);
    }
    public Claim claim(UUID w,UUID claim){return one(db.query(CLAIMS+" where p.workspace_id=? and p.id=?",this::claim,w,claim));}
    public Money reserved(UUID w,UUID cost,UUID except){
        return new Money(db.queryForObject("select coalesce(sum(case when waived then recovered else expected_amount end),0) from claim_positions where workspace_id=? and cost_event_id=? and id<>?",java.math.BigDecimal.class,w,cost,except));
    }
    public void createClaim(UUID w,UUID id,ClaimInput in){db.update("insert into reimbursement_claims(id,workspace_id,client_id,cost_event_id,expected_amount,notes) values(?,?,?,?,?,?)",id,w,in.clientId(),in.costEventId(),in.expectedAmount().value(),in.notes());}
    public void updateClaim(UUID w,UUID id,Money amount,String notes,boolean waived){db.update("update reimbursement_claims set expected_amount=?,notes=?,waived=?,version=version+1 where workspace_id=? and id=?",amount.value(),notes,waived,w,id);}
    public void touchClaim(UUID w,UUID id){db.update("update reimbursement_claims set version=version+1 where workspace_id=? and id=?",w,id);}
    public List<ClaimAllocation> claimRows(UUID w,UUID e,long v){return db.query("select * from receipt_claim_allocations where workspace_id=? and event_id=? and version=? order by claim_id",
        (r,n)->new ClaimAllocation(id(r,"claim_id"),money(r,"cash")),w,e,v);}
    public void insertClaimRows(UUID w,UUID e,long v,List<ClaimAllocation> rows){
        for(var row:rows)db.update("insert into receipt_claim_allocations(workspace_id,event_id,version,claim_id,cash) values(?,?,?,?,?)",w,e,v,row.claimId(),row.cashAmount().value());
    }
    private static final String EQUIPMENT="select q.*,r.amount purchase_cost from equipment_records q join financial_events e on e.id=q.purchase_event_id join event_revisions r on r.id=e.current_revision_id ";
    private Equipment equipment(ResultSet r,int n)throws SQLException{return new Equipment(id(r,"id"),id(r,"purchase_event_id"),r.getString("description"),
        r.getObject("acquisition_date",LocalDate.class),money(r,"purchase_cost"),money(r,"business_use_percent"),r.getObject("disposed_date",LocalDate.class),r.getLong("version"));}
    public List<Equipment> equipment(UUID w,boolean disposed,UUID after,int limit){return db.query(EQUIPMENT+"where q.workspace_id=? and (? or disposed_date is null) and (cast(? as uuid) is null or q.id>?) order by q.id limit ?",this::equipment,w,disposed,after,after,limit);}
    public Equipment equipment(UUID w,UUID id){return one(db.query(EQUIPMENT+"where q.workspace_id=? and q.id=?",this::equipment,w,id));}
    public void createEquipment(UUID w,UUID id,EquipmentInput in){db.update("insert into equipment_records(id,workspace_id,purchase_event_id,description,acquisition_date,business_use_percent) values(?,?,?,?,?,?)",id,w,in.purchaseEventId(),in.description(),LocalDate.parse(in.acquisitionDate()),in.businessUsePercent().value());}
    public void updateEquipment(UUID w,UUID id,String description,Money percent,LocalDate disposed){db.update("update equipment_records set description=?,business_use_percent=?,disposed_date=?,version=version+1 where workspace_id=? and id=?",description,percent.value(),disposed,w,id);}
    public Optional<Plan> plan(UUID w,int year){
        return db.query("select * from tax_plans where workspace_id=? and year=?",(r,n)->new Plan(id(r,"id"),r.getBigDecimal("estimated_liability")==null?null:money(r,"estimated_liability"),r.getString("notes"),r.getLong("version")),w,year).stream().findFirst();
    }
    public Plan ensurePlan(UUID w,int year){db.update("insert into tax_plans(id,workspace_id,year) values(?,?,?) on conflict(workspace_id,year) do nothing",UUID.randomUUID(),w,year);return plan(w,year).orElseThrow();}
    public void estimate(UUID w,int year,TaxEstimate in){db.update("update tax_plans set estimated_liability=?,notes=?,version=version+1 where workspace_id=? and year=?",in.estimatedLiability().value(),in.notes(),w,year);}
    private static final String PAYMENTS="select t.*,r.amount,r.effective_date from tax_payments t join tax_plans p on p.id=t.plan_id join financial_events e on e.id=t.event_id join event_revisions r on r.id=e.current_revision_id where t.workspace_id=? and p.year=? ";
    private TaxPayment payment(ResultSet r,int n)throws SQLException{return new TaxPayment(id(r,"id"),id(r,"event_id"),r.getObject("effective_date",LocalDate.class),money(r,"amount"),r.getString("reference"),r.getBoolean("active"),r.getLong("version"));}
    public List<TaxPayment> payments(UUID w,int year){return db.query(PAYMENTS+"order by r.effective_date,t.id",this::payment,w,year);}
    public TaxPayment payment(UUID w,int year,UUID id){return one(db.query(PAYMENTS+"and t.id=?",this::payment,w,year,id));}
    public void addPayment(UUID w,int year,UUID id,UUID event,String reference){db.update("insert into tax_payments(id,workspace_id,plan_id,event_id,reference) values(?,?,?,?,?)",id,w,ensurePlan(w,year).id(),event,reference);}
    public void unlinkPayment(UUID w,int year,UUID id){
        payment(w,year,id);
        db.update("update tax_payments set active=false,version=version+1 where workspace_id=? and id=?",w,id);
    }
    public boolean paymentLinked(UUID w,UUID event){return db.queryForObject("select exists(select 1 from tax_payments where workspace_id=? and event_id=? and active)",Boolean.class,w,event);}
    private static final String DATES="select d.* from tax_planned_payments d join tax_plans p on p.id=d.plan_id where d.workspace_id=? and p.year=? and not d.deleted ";
    private TaxDate date(ResultSet r,int n)throws SQLException{return new TaxDate(id(r,"id"),r.getObject("due_date",LocalDate.class),money(r,"amount"),r.getString("notes"),id(r,"completed_payment_id"),r.getLong("version"));}
    public List<TaxDate> dates(UUID w,int year){return db.query(DATES+"order by due_date,d.id",this::date,w,year);}
    public TaxDate date(UUID w,int year,UUID id){return one(db.query(DATES+"and d.id=?",this::date,w,year,id));}
    public void addDate(UUID w,int year,UUID id,TaxDateInput in){db.update("insert into tax_planned_payments(id,workspace_id,plan_id,due_date,amount,notes) values(?,?,?,?,?,?)",id,w,ensurePlan(w,year).id(),LocalDate.parse(in.dueDate()),in.amount().value(),in.notes());}
    public void updateDate(UUID w,int year,UUID id,LocalDate due,Money amount,String notes,UUID payment){
        date(w,year,id);db.update("update tax_planned_payments set due_date=?,amount=?,notes=?,completed_payment_id=?,version=version+1 where workspace_id=? and id=?",due,amount.value(),notes,payment,w,id);
    }
    public void deleteDate(UUID w,int year,UUID id){date(w,year,id);db.update("update tax_planned_payments set deleted=true,version=version+1 where workspace_id=? and id=?",w,id);}
    public String protectedNature(UUID w,UUID event){
        if(paymentLinked(w,event))return "TAX";
        if(db.queryForObject("select exists(select 1 from equipment_records where workspace_id=? and purchase_event_id=?)",Boolean.class,w,event))return "EQUIPMENT";
        if(reserved(w,event,new UUID(0,0)).value().signum()>0)return "REIMBURSABLE";
        return null;
    }
    public boolean costLinked(UUID w,UUID event){return protectedNature(w,event)!=null;}
    public BusinessReport report(UUID w,LocalDate from,LocalDate to,UUID client){
        String filter="""
            workspace_id=? and effective_date between ? and ? and report_scope='AREA'
            and (cast(? as uuid) is null or event_id in (
              select event_id from business_classifications where workspace_id=? and client_id=?
              union select a.event_id from current_invoice_allocations a join invoices i on i.id=a.invoice_id where a.workspace_id=? and i.client_id=?
              union select a.event_id from current_claim_allocations a join reimbursement_claims c on c.id=a.claim_id where a.workspace_id=? and c.client_id=?
              union select l.source_event_id from event_links l join business_classifications c on c.event_id=l.target_event_id
                where l.workspace_id=? and c.client_id=? and l.link_type='REFUND_OF'
            ))
            """;
        var amounts=new HashMap<String,Money>();
        db.query("select measure,sum(amount) amount from ledger_report_contributions where "+filter+" group by measure",r->{amounts.put(r.getString("measure"),money(r,"amount"));},w,from,to,client,w,client,w,client,w,client,w,client);
        if(client!=null){
            Money invoiceCash=new Money(db.queryForObject("""
                select coalesce(sum(a.cash),0) from current_invoice_allocations a join invoices i on i.id=a.invoice_id
                where a.workspace_id=? and i.client_id=? and a.receipt_date between ? and ?
                """,java.math.BigDecimal.class,w,client,from,to));
            Money recovery=new Money(db.queryForObject("""
                select coalesce(sum(a.cash),0) from current_claim_allocations a join reimbursement_claims c on c.id=a.claim_id
                where a.workspace_id=? and c.client_id=? and a.effective_date between ? and ?
                """,java.math.BigDecimal.class,w,client,from,to));
            amounts.put("INCOME",invoiceCash);amounts.put("REIMBURSEMENT_RECOVERY",recovery);
        }
        var metrics=new ArrayList<BusinessMetric>();
        for(String[] item:new String[][]{{"INCOME","Cash revenue"},{"CONSUMPTION","Operating business costs"},{"REIMBURSABLE_COST","Client costs paid"},{"REIMBURSEMENT_RECOVERY","Client cost recoveries"},{"CAPITAL_COST","Equipment purchases"},{"TAX_PAYMENT","Actual tax cash"}}){
            String drill=client==null?"/w/"+w+"/transactions?from="+from+"&to="+to+"&reportMeasure="+item[0]:null;
            metrics.add(new BusinessMetric(item[0],item[1],amounts.getOrDefault(item[0],Money.parse("0")),"Signed actual amounts in this period.",drill));
        }
        Money outstanding=new Money(db.queryForObject("""
            select coalesce(sum(i.total+coalesce((select sum(amount) from invoice_changes j where j.invoice_id=i.id and j.effective_date<=?),0)
              -coalesce((select sum(case when a.receipt_date<=? then a.cash else 0 end+case when a.withholding_date<=? then a.withholding else 0 end)
                from current_invoice_allocations a where a.invoice_id=i.id),0)),0)
            from invoices i where workspace_id=? and not draft and issued_date<=? and (void_date is null or void_date>?)
            and (cast(? as uuid) is null or client_id=?)
            """,java.math.BigDecimal.class,to,to,to,w,to,to,client,client));
        Money withheld=new Money(db.queryForObject("select coalesce(sum(a.withholding),0) from current_invoice_allocations a join invoices i on i.id=a.invoice_id where a.workspace_id=? and a.withholding_date between ? and ? and (cast(? as uuid) is null or i.client_id=?)",java.math.BigDecimal.class,w,from,to,client,client));
        Money claims=new Money(db.queryForObject("select coalesce(sum(outstanding),0) from claim_positions where workspace_id=? and (cast(? as uuid) is null or client_id=?)",java.math.BigDecimal.class,w,client,client));
        Money personal=new Money(db.queryForObject("select coalesce(sum(case when f.nature='PERSONAL' then f.amount else f.amount-f.business_amount end),0) from freelance_cost_effects f left join business_classifications c on c.event_id=f.cost_id where f.workspace_id=? and f.effective_date between ? and ? and f.nature in ('OPERATING','PERSONAL') and (cast(? as uuid) is null or c.client_id=?)",java.math.BigDecimal.class,w,from,to,client,client));
        Money equipmentShare=new Money(db.queryForObject("select coalesce(sum(f.business_amount),0) from freelance_cost_effects f left join business_classifications c on c.event_id=f.cost_id where f.workspace_id=? and f.effective_date between ? and ? and f.nature='EQUIPMENT' and (cast(? as uuid) is null or c.client_id=?)",java.math.BigDecimal.class,w,from,to,client,client));
        metrics.add(new BusinessMetric("RECEIVABLES","Unpaid invoices",outstanding,"Invoice balance through the report end date.","/w/"+w+"/invoices"+(client==null?"":"?clientId="+client)));
        metrics.add(new BusinessMetric("WITHHOLDING","Recorded withholding",withheld,"Withholding dated in this period.",null));
        metrics.add(new BusinessMetric("CLAIM_BALANCE","Unrecovered client costs",claims,"Current open claim balance.","/w/"+w+"/claims"));
        metrics.add(new BusinessMetric("PERSONAL_SHARE","Personal-use costs",personal,"Personal portion excluded from business consumption.",null));
        metrics.add(new BusinessMetric("EQUIPMENT_SHARE","Equipment business-use share",equipmentShare,"User-classified share of equipment cost.",null));
        return new BusinessReport(from,to,client,metrics,List.of("Amounts use your classifications and recorded payments.","Business-use shares and tax-review labels are user estimates.","Client revenue and recovery use the exact allocations to that client. Cost filters use the explicit classification client."));
    }
}
