package com.tracker.finance.modules.privacy.infrastructure;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
/** Called under identity -> ordered-workspace locks. Only identity/text is redacted; amounts and allocations stay unchanged. */
@Component public final class JdbcSharedErasure {
 private final JdbcTemplate db;private static final String U="current_setting('app.privacy.user')::uuid";
 public JdbcSharedErasure(JdbcTemplate db){this.db=db;}
 private int update(String table,String changes,String where,int batch){return db.update("update "+table+" set "+changes+" where ctid in(select t.ctid from "+table+" t where "+where+" limit ?)",batch);}
 private int delete(String table,String where,int batch){return db.update("delete from "+table+" where ctid in(select t.ctid from "+table+" t where "+where+" limit ?)",batch);}
 public boolean step(UUID user,int batch){
  db.queryForObject("select set_config('app.privacy.user',?,true)",String.class,user.toString());
  String ownParticipant="select id from participants where user_id="+U;
  String ownRule="select id from recurring_rules where owner_user_id="+U;
  String ownEvent="select id from financial_events where creator_user_id="+U;
  if(delete("funding_link_history","t.actor_user_id="+U+" or t.link_id in(select id from funding_links where owner_user_id="+U+")",batch)>0)return false;
  if(delete("funding_links","t.owner_user_id="+U,batch)>0)return false;
  if(update("settlements","note=null,state=case when state in ('PROPOSED','DISPUTED') then 'CANCELLED' else state end,version=version+1","(t.from_participant_id in("+ownParticipant+") or t.to_participant_id in("+ownParticipant+")) and (t.note is not null or t.state in ('PROPOSED','DISPUTED'))",batch)>0)return false;
  if(update("settlement_reversals","reason='Removed member request',state=case when state='PROPOSED' then 'CANCELLED' else state end,version=version+1","t.settlement_id in(select id from settlements where from_participant_id in("+ownParticipant+") or to_participant_id in("+ownParticipant+")) and (t.reason<>'Removed member request' or t.state='PROPOSED')",batch)>0)return false;
  if(update("obligation_entries","reason='Shared financial movement'","t.event_id in("+ownEvent+") and t.reason<>'Shared financial movement'",batch)>0)return false;
  if(update("event_revisions","actor_user_id=case when actor_user_id="+U+" then null else actor_user_id end,title='Removed member entry',notes=null,reason='Redacted for account deletion'","(t.actor_user_id="+U+" or t.event_id in("+ownEvent+")) and (t.actor_user_id="+U+" or t.title<>'Removed member entry' or t.notes is not null or t.reason is distinct from 'Redacted for account deletion')",batch)>0)return false;
  if(update("household_changes","actor_user_id=null,reason=null","t.actor_user_id="+U,batch)>0)return false;
  if(update("account_reconciliations","created_by=null,reason='Removed member reconciliation'","t.created_by="+U,batch)>0)return false;
  if(update("recurring_occurrences","reason=null,version=version+1","t.reason is not null and t.id in(select occurrence_id from recurring_outcomes where actor_user_id="+U+")",batch)>0)return false;
  if(update("recurring_outcomes","actor_user_id=null,reason=null","t.actor_user_id="+U,batch)>0)return false;
  if(update("recurring_rules","state='STOPPED',version=version+1","t.state<>'STOPPED' and (t.owner_user_id="+U+" or t.id in(select rule_id from recurring_revisions where actor_user_id="+U+"))",batch)>0)return false;
  if(update("recurring_occurrences","reason=null,cancelled=case when state='EXPECTED' then true else cancelled end,version=version+1","(t.rule_id in("+ownRule+") or t.rule_id in(select rule_id from recurring_revisions where actor_user_id="+U+")) and (t.reason is not null or (t.state='EXPECTED' and not t.cancelled))",batch)>0)return false;
  if(update("recurring_revisions","actor_user_id=case when actor_user_id="+U+" then null else actor_user_id end,title='Removed member plan',reason=null,template=(template-'notes'-'reason')||jsonb_build_object('title','Removed member plan')","(t.rule_id in("+ownRule+") or t.actor_user_id="+U+") and (t.actor_user_id="+U+" or t.title<>'Removed member plan' or t.reason is not null or jsonb_exists(t.template,'notes') or jsonb_exists(t.template,'reason') or t.template->>'title' is distinct from 'Removed member plan')",batch)>0)return false;
  if(update("recurring_rules","label_actor_id=null,name='Removed member plan',version=version+1","t.label_actor_id="+U,batch)>0)return false;
  if(update("recurring_rules","owner_user_id=null,name='Removed member plan',state='STOPPED',version=version+1","t.owner_user_id="+U,batch)>0)return false;
  if(update("accounts","created_by=null,label_actor_id=null,name='Shared account '||id::text,normalized_name='shared account '||id::text,version=version+1","t.created_by="+U+" or t.label_actor_id="+U,batch)>0)return false;
  if(update("categories","label_actor_id=null,name='Shared category '||id::text,normalized_name='shared category '||id::text,version=version+1","t.label_actor_id="+U,batch)>0)return false;
  if(update("workspaces","label_actor_id=null,name='Shared household',version=version+1","t.label_actor_id="+U,batch)>0)return false;
  if(update("participants","label_actor_id=null,alias='Dependent alias removed',version=version+1","t.label_actor_id="+U,batch)>0)return false;
  if(update("monthly_budgets","created_by=null","t.created_by="+U,batch)>0)return false;
  if(update("financial_events","creator_user_id=null","t.creator_user_id="+U,batch)>0)return false;
  if(update("participants","alias='Former dependent',active=false,anonymized=true,version=version+1","t.responsible_participant_id in("+ownParticipant+") and not t.anonymized",batch)>0)return false;
  if(update("participants","user_id=null,active=false,anonymized=true,version=version+1","t.user_id="+U,batch)>0)return false;
  if(delete("memberships","t.user_id="+U,batch)>0)return false;
  return true;
 }
}
