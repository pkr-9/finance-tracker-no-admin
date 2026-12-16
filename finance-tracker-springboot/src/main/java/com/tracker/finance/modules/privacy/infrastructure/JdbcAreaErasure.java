package com.tracker.finance.modules.privacy.infrastructure;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
/** Dependency-ordered, row-bounded erasure. The area's closed status and PURGING marker gate immutable-history removal. */
@Component public final class JdbcAreaErasure {
 private final JdbcTemplate db;
 public JdbcAreaErasure(JdbcTemplate db){this.db=db;}
 private int remove(String table,String where,UUID area,int batch){
  return db.update("delete from "+table+" where ctid in(select t.ctid from "+table+" t where "+where+" limit ?)",area,batch);
 }
 public boolean step(UUID area,int batch){
  if(!Boolean.TRUE.equals(db.queryForObject("select privacy_area_erasing(?)",Boolean.class,area)))throw new IllegalStateException("Area is not approved for purge");
  // Break nullable current-head links before deleting immutable revision batches. These rows are no longer readable.
  if(db.update("update accounts set opening_event_id=null where id in(select id from accounts where workspace_id=? and opening_event_id is not null limit ?)",area,batch)>0)return false;
  if(db.update("update financial_events set current_revision_id=null where id in(select id from financial_events where workspace_id=? and current_revision_id is not null limit ?)",area,batch)>0)return false;
  if(db.update("update recurring_rules set active_revision=null where id in(select id from recurring_rules where workspace_id=? and active_revision is not null limit ?)",area,batch)>0)return false;
  if(db.update("update freelance_receipts set version=null where event_id in(select event_id from freelance_receipts where workspace_id=? and version is not null limit ?)",area,batch)>0)return false;
  if(remove("funding_link_history","t.link_id in(select id from funding_links where household_workspace_id=? or private_workspace_id=?)".replace("or private_workspace_id=?","or private_workspace_id=current_setting('app.privacy.area')::uuid"),area,batch)>0)return false;
  if(remove("funding_links","t.household_workspace_id=? or t.private_workspace_id=current_setting('app.privacy.area')::uuid",area,batch)>0)return false;
  if(remove("transfer_groups","t.from_workspace_id=? or t.to_workspace_id=current_setting('app.privacy.area')::uuid",area,batch)>0)return false;
  if(remove("invitation_mail","t.id in(select id from invitations where workspace_id=?)",area,batch)>0)return false;
  if(remove("recurring_pauses","t.rule_id in(select id from recurring_rules where workspace_id=?)",area,batch)>0)return false;
  for(String table:List.of("notification_digest_items","notifications")){
   String where=table.equals("notifications")?"t.workspace_id=?":"t.notification_id in(select id from notifications where workspace_id=?)";
   if(remove(table,where,area,batch)>0)return false;
  }
  for(String table:List.of("business_changes","tax_planned_payments","tax_payments","tax_plans","equipment_records","business_classifications","receipt_claim_allocations","reimbursement_claims","receipt_invoice_allocations","invoice_changes","receipt_revisions","freelance_receipts","invoices","freelance_clients","import_row_receipts","imports","exports","budget_threshold_crossings","monthly_budgets","recurring_outcomes","recurring_occurrences","recurring_revisions","recurring_rules","settlement_reversals","settlements","household_changes","household_shares","household_payers","household_event_data","obligation_entries","account_reconciliations","account_postings","report_effects","event_links","event_revisions","financial_events","capacity_reservations","usage_counters","accounts","categories","invitations","command_receipts")){
   String where="t.workspace_id=?";
   if(Set.of("obligation_entries","account_postings","report_effects").contains(table))where+=" and not exists(select 1 from "+table+" child where child.reversal_of=t.id)";
   if(table.equals("household_payers"))where+=" and not exists(select 1 from household_payers child where child.original_payer_row_id=t.id)";
   if(remove(table,where,area,batch)>0)return false;
  }
  if(remove("participants","t.workspace_id=? and not exists(select 1 from participants child where child.responsible_participant_id=t.id)",area,batch)>0)return false;
  db.update("delete from memberships where workspace_id=?",area);db.update("delete from workspaces where id=?",area);return true;
 }
}
