package com.tracker.finance.modules.dataexchange.infrastructure;

import com.tracker.finance.modules.dataexchange.application.ExportStore.Job;
import com.tracker.finance.modules.dataexchange.application.ExportViews.*;
import java.util.*;

/** Closed projections: adding a database column must never silently add it to an export. */
final class ExportDatasets {
    record Dataset(String name,String meaning,String sql,List<Object> args) {}
    private ExportDatasets() {}
    private static void table(List<Dataset> out,UUID w,String table,String columns,String meaning){
        out.add(new Dataset(table,meaning,"select "+columns+" from "+table+" where workspace_id=? order by 1,2",List.of(w)));
    }
    static List<Dataset> archive(Scope scope,UUID requester){
        UUID w=scope.workspaceId();var out=new ArrayList<Dataset>();
        out.add(new Dataset("area","Finance-area metadata and date interpretation at snapshot time.","select id,name,kind,currency,timezone,status from workspaces where id=?",List.of(w)));
        table(out,w,"accounts","id,name,type,currency,archived,opening_date,opening_event_id,version,created_at,updated_at","Financial accounts, including archived accounts. Positions are the sum of signed account postings.");
        table(out,w,"categories","id,name,applicable_type,is_default,archived,version","Historical category identifiers and current labels.");
        table(out,w,"financial_events","id,kind,state,current_revision_id,source,version,created_at,updated_at","Current event roots. Revisions, postings and contributions are separate files; do not sum all revision amounts as spending.");
        table(out,w,"event_revisions","id,event_id,revision_no,effective_date,title,notes,amount,currency,reason,recorded_at,kind","Complete immutable revisions, including corrections and voids. Amounts are historical, not additive totals.");
        table(out,w,"account_postings","id,account_id,event_id,revision_id,signed_amount,effective_date,reversal_of","Signed cash history; sum by account and effective date for balance as of a date. Reversals are included.");
        table(out,w,"report_effects","id,event_id,revision_id,category_id,effect_type,signed_amount,effective_date,reversal_of,account_id","Original append-only effects. Use canonical report_contributions for current classified totals.");
        table(out,w,"ledger_report_contributions","event_id,account_id,category_id,effective_date,report_scope,measure,amount","Canonical report amounts. Select exactly one report_scope and one measure before summing; measures overlap.");
        table(out,w,"event_links","source_event_id,target_event_id,link_type","Same-area relationships, including refund parents.");
        table(out,w,"account_reconciliations","id,account_id,statement_date,statement_balance,calculated_balance,adjustment_event_id,reason,created_at","Explained statement reconciliations; adjustment cash is already in postings.");
        table(out,w,"monthly_budgets","id,category_id,month_start,limit_amount,alert_threshold_percent,alerts_enabled,version,created_at,updated_at,deleted_at","Monthly budget settings, including removed settings. Recompute spending from canonical contributions.");
        table(out,w,"budget_threshold_crossings","id,budget_id,month_start,threshold_percent,budget_version,category_id,limit_amount,spent_amount,cause,created_at","Historical alert threshold crossings; not additional spending.");
        table(out,w,"recurring_rules","id,name,state,version,active_revision,generated_through,paused_day,stopped_day,created_at,updated_at","Recurring rule roots; expected entries never represent actual cash.");
        table(out,w,"recurring_revisions","rule_id,rule_version,valid_from,valid_through,frequency,repeat_interval,start_date,end_date,day_of_month,timezone,template_kind,template,direction,expected_amount,account_id,category_id,title,reason,created_at","All schedule revisions and validated same-area templates. JSON contains structured rule parameters.");
        table(out,w,"recurring_occurrences","id,rule_id,due_date,rule_version,state,event_id,version,reason,cancelled,created_at,updated_at","Expected, posted and skipped due items; event_id points to actual cash where posted.");
        table(out,w,"recurring_outcomes","id,occurrence_id,occurrence_version,action,previous_event_id,event_id,reason,created_at","Complete due-item outcome history.");
        out.add(new Dataset("recurring_pauses","Applied pauses and missed-item policy.","select p.id,p.rule_id,p.from_date,p.through_date,p.missed_policy,p.created_at from recurring_pauses p join recurring_rules r on r.id=p.rule_id where r.workspace_id=? order by p.id",List.of(w)));
        if(scope.kind().equals("HOUSEHOLD")){
            out.add(new Dataset("participants","Shared participant labels and historical responsibility; no email or private account information.","select p.id,p.kind,coalesce(p.alias,u.display_name,'Former member') display_name,p.responsible_participant_id,p.active,p.version from participants p left join identity_users u on u.id=p.user_id where p.workspace_id=? order by p.id",List.of(w)));
            out.add(new Dataset("memberships","Shared roles and access history, identified by household participant.","select p.id participant_id,m.role,m.status,m.version,m.joined_at,m.ended_at from memberships m join participants p on p.workspace_id=m.workspace_id and p.user_id=m.user_id where m.workspace_id=? order by p.id",List.of(w)));
            table(out,w,"household_event_data","event_id,revision_id,kind,method,original_event_id,contributor_id,dependent_id","Shared event metadata for every revision.");
            table(out,w,"household_payers","id,event_id,revision_id,participant_id,shared_account_id,amount,original_payer_row_id","Shared payer allocation; shared_account_id can only identify an account within this household.");
            table(out,w,"household_shares","event_id,revision_id,participant_id,responsible_adult_id,amount,percent","Consumption allocation and responsibility recorded at that revision.");
            table(out,w,"obligation_entries","id,event_id,revision_id,participant_id,signed_amount,reason,reversal_of,created_at","Signed member obligations; positive means owed to the participant. Sum all entries, including reversals.");
            table(out,w,"settlements","id,from_participant_id,to_participant_id,proposer_id,payment_date,amount,note,state,decided_by,event_id,version,created_at","Two-party settlements; confirmed effects already appear in obligations, never in consumption.");
            table(out,w,"settlement_reversals","id,settlement_id,requested_by,reason,state,decided_by,event_id,version,created_at","Settlement reversal requests and decisions.");
            table(out,w,"area_history","id,recorded_at,action,subject_id,description,reason","Shared changes only. Private funding, invitations and security audit payloads are excluded.");
        }
        if(scope.kind().equals("FREELANCE")){
            table(out,w,"freelance_clients","id,name,email,notes,archived,version","Owner-only client records.");
            table(out,w,"invoice_positions","id,client_id,reference,issued_date,due_date,total,notes,draft,void_date,version,adjustment_total,cash_allocated,withholding_allocated,outstanding","Current full-history invoice positions at snapshot time, not selected-period cash.");
            table(out,w,"invoice_changes","id,invoice_id,version,action,effective_date,amount,reason,recorded_at,receipt_event_id","All invoice adjustments and changes.");
            table(out,w,"freelance_receipts","event_id,version","Current receipt allocation revision pointers.");
            table(out,w,"receipt_revisions","event_id,version,reason,recorded_at,claim_cash","Complete receipt allocation revisions. claim_cash is included in allocated cash, not new income.");
            table(out,w,"receipt_invoice_allocations","event_id,version,invoice_id,cash,withholding,withholding_date,reference","All historical invoice allocations. Join the receipt's current version for current allocations; withholding is noncash.");
            table(out,w,"business_classifications","event_id,nature,business_use_percent,tax_review,client_id,version","Current business classifications; percentages use exact decimals and never change recorded cash.");
            table(out,w,"claim_positions","id,client_id,cost_event_id,expected_amount,notes,waived,version,recovered,outstanding","Current complete-history claim positions. A waiver releases unpaid recovery, not cash.");
            table(out,w,"receipt_claim_allocations","event_id,version,claim_id,cash","Complete recovery allocation revisions, including superseded versions.");
            table(out,w,"equipment_records","id,purchase_event_id,description,acquisition_date,business_use_percent,disposed_date,version","Equipment metadata. Disposal dates do not create sale proceeds or depreciation.");
            table(out,w,"tax_plans","id,year,estimated_liability,notes,version","April-March worksheets; blank liability means not estimated, zero means an explicit zero estimate.");
            table(out,w,"tax_payments","id,plan_id,event_id,reference,active,version","Worksheet links to actual tax payments; inactive links do not void cash.");
            table(out,w,"tax_planned_payments","id,plan_id,due_date,amount,notes,completed_payment_id,deleted,version","Planned tax dates, including removed dates; never count plans as paid cash.");
            table(out,w,"business_changes","id,resource_id,action,version,reason,facts,recorded_at","Complete business, equipment, claim and worksheet change history; facts is a structured JSON snapshot.");
        }
        out.add(new Dataset("import_receipts","Only the requester's durable import outcomes, including corrections; temporary source files and staged cells are excluded.","select r.import_id,r.row_number,r.outcome,r.event_id,r.event_version,r.error_code,r.undo_outcome,r.undo_error from import_row_receipts r join imports i on i.id=r.import_id where r.workspace_id=? and i.owner_user_id=? order by r.import_id,r.row_number",List.of(w,requester)));
        return out;
    }
    static Dataset transactions(Job job){
        var f=job.filters();var args=new ArrayList<Object>();
        StringBuilder sql=new StringBuilder("""
            select e.id event_id,r.effective_date,e.kind type,e.state status,r.title,r.notes,r.amount recorded_amount,
              'INR' currency,e.source,e.version,
              coalesce(totals.income,0) income,coalesce(totals.consumption,0) consumption,
              coalesce(totals.period_surplus,0) period_surplus,coalesce(totals.net_cash_change,0) net_cash_change,
              coalesce(totals.cash_inflow,0) cash_inflow,coalesce(totals.cash_outflow,0) cash_outflow,
              coalesce(totals.reimbursement_recovery,0) reimbursement_recovery,
              coalesce(totals.reimbursable_cost,0) reimbursable_cost,coalesce(totals.capital_cost,0) capital_cost,
              coalesce(totals.tax_payment,0) tax_payment,coalesce(movements.items,'[]') account_movements,
              coalesce(totals.items,'[]') report_contributions
            """);
        if(job.kind()==Kind.HOUSEHOLD)sql.append("""
            ,(select coalesce(jsonb_agg(jsonb_build_object('participantId',p.participant_id,'sharedAccountId',p.shared_account_id,'amount',p.amount) order by p.id),'[]') from household_payers p where p.revision_id=r.id) payers,
             (select coalesce(jsonb_agg(jsonb_build_object('participantId',p.participant_id,'responsibleAdultId',p.responsible_adult_id,'amount',p.amount) order by p.participant_id),'[]') from household_shares p where p.revision_id=r.id) shares,
             coalesce(obligations.items,'[]') obligations
            """);
        if(f.reportMeasure()!=null)sql.append(",totals.").append(f.reportMeasure().toLowerCase(Locale.ROOT)).append(" report_contribution");
        // Aggregate the workspace projections once. A correlated aggregate per event
        // can rescan the entire ledger for every exported row on a multi-area database.
        // Keep all details in JSON, applying scope and date filters only to the totals.
        sql.append("""
             from financial_events e join event_revisions r on r.id=e.current_revision_id
             left join (
               select p.event_id,jsonb_agg(jsonb_build_object('accountId',p.account_id,'amount',p.amount)
                 order by p.account_id) items
               from ledger_report_movements p where p.workspace_id=? group by p.event_id
             ) movements on movements.event_id=e.id
             left join (
               select c.event_id,jsonb_agg(jsonb_build_object('scope',c.report_scope,'measure',c.measure,
                 'accountId',c.account_id,'categoryId',c.category_id,'amount',c.amount)
                 order by c.measure,c.account_id,c.report_scope,c.category_id,c.effective_date,c.amount) items,
            """);
        args.add(job.workspace());
        var measures=Arrays.stream(com.tracker.finance.modules.ledger.application.LedgerReportRead.Measure.values()).map(Enum::name).toList();
        sql.append(String.join(",",measures.stream().map(m->"sum(c.amount) filter(where c.in_scope and c.measure='"+m+"') "+m.toLowerCase(Locale.ROOT)).toList()));
        sql.append(" from (select c.*,(c.effective_date between ?::date and ?::date and c.report_scope=?");
        args.addAll(List.of(f.from(),f.to(),f.accountId()==null?"AREA":"ACCOUNT"));
        if(f.accountId()!=null){sql.append(" and c.account_id=?");args.add(f.accountId());}
        if(f.categoryId()!=null){sql.append(" and c.category_id=?");args.add(f.categoryId());}
        sql.append(") in_scope from ledger_report_contributions c where c.workspace_id=?) c group by c.event_id) totals on totals.event_id=e.id");
        args.add(job.workspace());
        if(job.kind()==Kind.HOUSEHOLD){
            sql.append("""
                 left join (
                   select o.event_id,jsonb_agg(jsonb_build_object('participantId',o.participant_id,'amount',o.amount)
                     order by o.participant_id) items
                   from (select event_id,participant_id,sum(signed_amount) amount from obligation_entries
                         where workspace_id=? group by event_id,participant_id) o group by o.event_id
                 ) obligations on obligations.event_id=e.id
                """);
            args.add(job.workspace());
        }
        sql.append(" where e.workspace_id=? and r.effective_date between ?::date and ?::date");args.addAll(List.of(job.workspace(),f.from(),f.to()));
        if(f.accountId()!=null){sql.append(" and exists(select 1 from account_postings p where p.revision_id=r.id and p.account_id=? and (p.reversal_of is null or e.state='VOIDED'))");args.add(f.accountId());}
        if(f.categoryId()!=null){sql.append(" and exists(select 1 from report_effects p where p.revision_id=r.id and p.category_id=? and (p.reversal_of is null or e.state='VOIDED'))");args.add(f.categoryId());}
        if(f.participantId()!=null){sql.append(" and exists(select 1 from ledger_household_participants p where p.revision_id=r.id and p.participant_id=?)");args.add(f.participantId());}
        if(f.clientId()!=null){sql.append("""
             and (exists(select 1 from current_invoice_allocations a join invoices i on i.id=a.invoice_id where a.workspace_id=e.workspace_id and a.event_id=e.id and i.client_id=?)
              or exists(select 1 from current_claim_allocations a join reimbursement_claims c on c.id=a.claim_id where a.workspace_id=e.workspace_id and a.event_id=e.id and c.client_id=?)
              or exists(select 1 from business_classifications c where c.workspace_id=e.workspace_id and c.client_id=? and (c.event_id=e.id or c.event_id in(select target_event_id from event_links where workspace_id=e.workspace_id and source_event_id=e.id and link_type='REFUND_OF'))))
            """);args.addAll(List.of(f.clientId(),f.clientId(),f.clientId()));}
        if(f.type()!=null){sql.append(" and e.kind=?");args.add(f.type());}
        if(f.source()!=null){sql.append(" and e.source=?");args.add(f.source());}
        if(f.reportMeasure()!=null)sql.append(" and totals.").append(f.reportMeasure().toLowerCase(Locale.ROOT)).append("<>0");
        if(f.q()!=null){sql.append(" and r.title ilike ? escape '!'");args.add("%"+f.q().replace("!","!!").replace("%","!%").replace("_","!_")+"%");}
        sql.append(" order by r.effective_date,e.id");
        return new Dataset("transactions","Current event details in the selected inclusive period. recorded_amount is not spending: use exact canonical report contributions, choosing one scope and measure. Structured columns preserve allocations without duplicating a transaction's amount.",sql.toString(),args);
    }
    static List<Dataset> selected(Job job){
        var out=new ArrayList<Dataset>();out.add(transactions(job));
        if(job.kind()!=Kind.FREELANCE)return out;
        var f=job.filters();UUID w=job.workspace();
        // Client-only supplemental positions deliberately use a separate record_type and full-history label.
        String client=f.clientId()==null?"":" and client_id=?";
        var positionArgs=new ArrayList<Object>(List.of(w));if(f.clientId()!=null)positionArgs.add(f.clientId());
        out.add(new Dataset("invoice_positions","Current full-history positions at snapshot time, independent of selected-period cash; draft and void flags are explicit.","select id invoice_id,client_id,reference,issued_date,due_date,total invoice_total,adjustment_total,cash_allocated,withholding_allocated,outstanding,draft,void_date from invoice_positions where workspace_id=?"+client+" order by id",positionArgs));
        out.add(new Dataset("claim_positions","Current full-history recovery positions at snapshot time, independent of selected-period cash.","select id claim_id,client_id,cost_event_id,expected_amount,recovered,outstanding,waived from claim_positions where workspace_id=?"+client+" order by id",positionArgs));
        var periodArgs=new ArrayList<Object>(List.of(w,f.from(),f.to()));if(f.clientId()!=null)periodArgs.add(f.clientId());
        out.add(new Dataset("withholding","Current allocated noncash withholding by its own effective date in the selected period.","select a.event_id,a.invoice_id,i.client_id,a.withholding_date,a.withholding,a.reference from current_invoice_allocations a join invoices i on i.id=a.invoice_id where a.workspace_id=? and a.withholding>0 and a.withholding_date between ?::date and ?::date"+(f.clientId()==null?"":" and i.client_id=?")+" order by a.withholding_date,a.event_id,a.invoice_id",periodArgs));
        return out;
    }
}
