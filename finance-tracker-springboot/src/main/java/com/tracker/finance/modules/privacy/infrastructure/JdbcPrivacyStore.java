package com.tracker.finance.modules.privacy.infrastructure;

import static com.tracker.finance.modules.privacy.application.PrivacyViews.*;
import com.tracker.finance.modules.privacy.application.*;
import com.tracker.finance.modules.privacy.domain.PrivacyDates;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component public final class JdbcPrivacyStore implements PrivacyStore {
 private final JdbcTemplate db;private final Clock clock;private final TransactionTemplate tx;private final List<RetentionContributor> contributors;
 private final ObjectProvider<PrivateObjectStore> objects;private final JdbcAreaErasure areaErasure;private final JdbcSharedErasure shared;private final ClosureNotices closureNotices;private final com.tracker.finance.modules.workspace.infrastructure.InvitationSecrets invitations;
 public JdbcPrivacyStore(JdbcTemplate db,Clock clock,PlatformTransactionManager manager,List<RetentionContributor> contributors,ObjectProvider<PrivateObjectStore> objects,JdbcAreaErasure areaErasure,JdbcSharedErasure shared,ClosureNotices closureNotices,com.tracker.finance.modules.workspace.infrastructure.InvitationSecrets invitations){
  this.db=db;this.clock=clock;this.contributors=contributors;this.objects=objects;this.areaErasure=areaErasure;this.shared=shared;this.closureNotices=closureNotices;this.invitations=invitations;tx=new TransactionTemplate(manager);tx.setTimeout(30);
 }
 private Timestamp now(){return at(clock.instant());}private static Timestamp at(Instant v){return Timestamp.from(v.truncatedTo(java.time.temporal.ChronoUnit.MICROS));}
 private static PlatformException conflict(String code,String message){return new PlatformException(409,code,message);}
 private static String digest(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 public Preview preview(UUID user){
  var rows=db.query("""
   select w.id,w.name,w.kind,w.owner_user_id,w.status,
    (select count(*) from memberships m join identity_users u on u.id=m.user_id where m.workspace_id=w.id and m.user_id<>? and m.status='ACTIVE' and u.status='ACTIVE') others
   from workspaces w where w.owner_user_id=? or exists(select 1 from memberships m where m.workspace_id=w.id and m.user_id=? and m.status='ACTIVE') order by w.id
   """,(r,n)->new Area(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(3).equals("HOUSEHOLD")&&user.equals(r.getObject(4,UUID.class))&&!r.getString(5).equals("CLOSED")&&r.getInt(6)>0,r.getString(3).equals("HOUSEHOLD")&&user.equals(r.getObject(4,UUID.class))&&r.getInt(6)==0),user,user,user);
  return new Preview(rows,30,35,42);
 }
 public DeletionReceipt begin(UUID user,Deletion input){
  CommandExecutor.requireTransaction();if(!Boolean.TRUE.equals(input.acknowledgedSharedRetention())||!Boolean.TRUE.equals(input.acknowledgedBackupRetention()))throw PlatformException.invalid("PRIVACY_ACKNOWLEDGMENT_REQUIRED");
  lockUser(user);lockAreas(user);var plan=preview(user);
  if(plan.areas().stream().anyMatch(Area::ownershipTransferRequired))throw conflict("HOUSEHOLD_OWNERSHIP_REQUIRED","Transfer household ownership to another active adult before deleting your account.");
  if(plan.areas().stream().anyMatch(Area::soleAdultClosure)&&!Boolean.TRUE.equals(input.acknowledgedSoleOwnerClosure()))throw conflict("SOLE_OWNER_CLOSURE_REQUIRED","Acknowledge closure of households where you are the only remaining adult.");
  UUID request=UUID.randomUUID();Instant requested=clock.instant();
  db.update("insert into privacy_deletions(user_id,id,receipt_digest,requested_at,purge_due_at,next_attempt_at) values(?,?,?,?,?,?)",user,request,digest(input.receiptToken()),at(requested),at(PrivacyDates.purgeDue(requested)),at(requested.plusSeconds(300)));
  suppressUser(user,requested);return new DeletionReceipt(request,"REQUESTED",requested,PrivacyDates.purgeDue(requested),null);
 }
 private void lockUser(UUID user){db.queryForList("select id from identity_users where id=? for update",UUID.class,user);}
 private void lockAreas(UUID user){db.queryForList("select id from workspaces where owner_user_id=? or id in(select workspace_id from memberships where user_id=?) order by id for update",UUID.class,user,user);}
 private void suppressUser(UUID user,Instant requested){
  db.update("update identity_users set status='DELETING',security_version=security_version+1 where id=? and status<>'DELETING'",user);
  db.update("delete from spring_session where principal_name=?",user.toString());db.update("delete from session_metadata where user_id=?",user);
  db.update("update identity_tokens set consumed_at=coalesce(consumed_at,?) where user_id=?",now(),user);db.update("update identity_mail set envelope=null where user_id=?",user);
  db.update("update notification_digests set state='SUPPRESSED' where user_id=? and state in ('QUEUED','RETRY')",user);
  db.update("delete from jobs where payload_reference in(select id from identity_mail where user_id=? union select id from notification_digests where user_id=? union select id from imports where owner_user_id=? union select id from exports where requester_id=?)",user,user,user,user);
  db.update("update memberships set status='LEFT',version=version+1,ended_at=? where user_id=? and status='ACTIVE' and role<>'OWNER'",now(),user);
  var owned=db.queryForList("select id from workspaces where owner_user_id=? order by id",UUID.class,user);
  for(UUID w:owned){
   // A restored snapshot can predate an ownership transfer already required before deletion.
   var successors=db.queryForList("select m.user_id from memberships m join identity_users u on u.id=m.user_id join workspaces w on w.id=m.workspace_id where w.id=? and w.kind='HOUSEHOLD' and w.status<>'CLOSED' and m.user_id<>? and m.status='ACTIVE' and u.status='ACTIVE' order by m.joined_at,m.user_id limit 1",UUID.class,w,user);
   if(!successors.isEmpty()){
    UUID next=successors.getFirst();db.update("update memberships set role='MEMBER',status='LEFT',ended_at=?,version=version+1 where workspace_id=? and user_id=?",now(),w,user);
    db.update("update memberships set role='OWNER',version=version+1 where workspace_id=? and user_id=?",w,next);
    db.update("update workspaces set owner_user_id=?,version=version+1 where id=?",next,w);continue;
   }
   db.update("insert into workspace_closures(workspace_id,id,reason,requested_at,readable_until,purge_due_at,next_attempt_at,state) values(?,?,'DELETION',?,?,?,?,'PURGING') on conflict(workspace_id) do update set state='PURGING',readable_until=excluded.readable_until,purge_due_at=least(workspace_closures.purge_due_at,excluded.purge_due_at),next_attempt_at=excluded.next_attempt_at",w,UUID.randomUUID(),at(requested),now(),at(PrivacyDates.purgeDue(requested)),now());
   db.update("update workspaces set status='CLOSED',version=version+1 where id=? and status<>'CLOSED'",w);
  }
 }
 public DeletionReceipt status(String token){
  var rows=db.query("select id,state,requested_at,purge_due_at,completed_at from privacy_deletions where receipt_digest=? and (completed_at is null or completed_at>?)",(r,n)->new DeletionReceipt(r.getObject(1,UUID.class),r.getString(2).equals("COMPLETED")?"COMPLETED":"REQUESTED",r.getTimestamp(3).toInstant(),r.getTimestamp(4).toInstant(),r.getTimestamp(5)==null?null:r.getTimestamp(5).toInstant()),digest(token),at(clock.instant().minus(Duration.ofDays(42))));
  if(rows.isEmpty())throw new PlatformException(404,"RECEIPT_UNAVAILABLE","This deletion receipt is unavailable or has expired.");return rows.getFirst();
 }
 public ClosureView close(UUID w,UUID actor,Closure input){
  CommandExecutor.requireTransaction();if(!Boolean.TRUE.equals(input.acknowledgedRetention()))throw PlatformException.invalid("CLOSURE_ACKNOWLEDGMENT_REQUIRED");
  var existing=db.query("select readable_until,purge_due_at from workspace_closures where workspace_id=? and state<>'NOTICE'",(r,n)->new ClosureView(w,"CLOSING",r.getTimestamp(1).toInstant(),r.getTimestamp(2).toInstant()),w);if(!existing.isEmpty())return existing.getFirst();
  var row=db.queryForMap("select kind,owner_user_id from workspaces where id=? for update",w);if(!actor.equals(row.get("owner_user_id")))throw new PlatformException(403,"OWNER_REQUIRED","Only the owner can close this area.");
  if(row.get("kind").equals("HOUSEHOLD")){
   boolean blocked=db.queryForObject("select exists(select participant_id from obligation_entries where workspace_id=? group by participant_id having sum(signed_amount)<>0) or exists(select 1 from settlements where workspace_id=? and state in ('PROPOSED','DISPUTED')) or exists(select 1 from settlement_reversals where workspace_id=? and state='PROPOSED') or exists(select 1 from invitations where workspace_id=? and state='PENDING')",Boolean.class,w,w,w,w);
   if(blocked)throw conflict("WORKSPACE_CLOSURE_BLOCKED","Resolve outstanding balances, settlement decisions and pending invitations before closing this household. Account deletion has separate privacy rules.");
  }else if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from funding_links f join workspaces w on w.id=f.household_workspace_id where f.private_workspace_id=? and f.detached_at is null and w.status='ACTIVE')",Boolean.class,w)))throw conflict("WORKSPACE_LINKS_ACTIVE","Detach private funding links to active households before closing this area.");
  Instant requested=clock.instant(),readable=requested.plus(Duration.ofDays(30)),due=readable.plus(Duration.ofDays(30));
  db.update("insert into workspace_closures(workspace_id,id,reason,requested_at,readable_until,purge_due_at,next_attempt_at) values(?,?,'USER',?,?,?,?) on conflict(workspace_id) do update set reason='USER',requested_at=excluded.requested_at,readable_until=excluded.readable_until,purge_due_at=excluded.purge_due_at,state='REQUESTED',next_attempt_at=excluded.next_attempt_at",w,UUID.randomUUID(),at(requested),at(readable),at(due),at(readable));
  db.update("update workspaces set status='CLOSING',version=version+1 where id=?",w);closureNotices.enqueue(w);return new ClosureView(w,"CLOSING",readable,due);
 }
 private DeletionManifest.Entry userEntry(java.sql.ResultSet r)throws java.sql.SQLException{return new DeletionManifest.Entry(r.getObject("user_id",UUID.class),r.getObject("id",UUID.class),"USER",r.getTimestamp("requested_at").toInstant(),r.getTimestamp("requested_at").toInstant(),r.getTimestamp("purge_due_at").toInstant(),r.getTimestamp("completed_at")==null?null:r.getTimestamp("completed_at").toInstant());}
 private DeletionManifest.Entry areaEntry(java.sql.ResultSet r)throws java.sql.SQLException{return new DeletionManifest.Entry(r.getObject("workspace_id",UUID.class),r.getObject("id",UUID.class),"WORKSPACE",r.getTimestamp("requested_at").toInstant(),r.getTimestamp("readable_until").toInstant(),r.getTimestamp("purge_due_at").toInstant(),r.getTimestamp("completed_at")==null?null:r.getTimestamp("completed_at").toInstant());}
 public DeletionManifest.Entry entry(String kind,UUID id){return kind.equals("USER")?db.queryForObject("select * from privacy_deletions where user_id=?",(r,n)->userEntry(r),id):db.queryForObject("select * from workspace_closures where workspace_id=?",(r,n)->areaEntry(r),id);}
 public List<DeletionManifest.Entry> pending(int limit){
  var result=new ArrayList<>(db.query("select * from privacy_deletions where state<>'COMPLETED' and next_attempt_at<=? order by next_attempt_at,user_id limit ?",(r,n)->userEntry(r),now(),limit));
  result.addAll(db.query("select * from workspace_closures where state not in ('NOTICE','COMPLETED') and next_attempt_at<=? order by next_attempt_at,workspace_id limit ?",(r,n)->areaEntry(r),now(),limit));return result;
 }
 public void suppress(DeletionManifest.Entry e){tx.executeWithoutResult(s->{
  if(e.kind().equals("USER")){
   lockUser(e.subject());lockAreas(e.subject());db.update("insert into privacy_deletions(user_id,id,requested_at,purge_due_at,next_attempt_at) values(?,?,?,?,?) on conflict(user_id) do nothing",e.subject(),e.request(),at(e.requestedAt()),at(e.purgeDueAt()),now());suppressUser(e.subject(),e.requestedAt());
  }else{
   db.queryForList("select id from workspaces where id=? for update",UUID.class,e.subject());
   db.update("insert into workspace_closures(workspace_id,id,reason,requested_at,readable_until,purge_due_at,next_attempt_at) values(?,?,'USER',?,?,?,?) on conflict(workspace_id) do update set id=excluded.id,requested_at=excluded.requested_at,readable_until=excluded.readable_until,purge_due_at=excluded.purge_due_at",e.subject(),e.request(),at(e.requestedAt()),at(e.readableUntil()),at(e.purgeDueAt()),at(e.readableUntil()));
   db.update("update workspaces set status=case when ?<=? then 'CLOSED' else 'CLOSING' end where id=?",at(e.readableUntil()),now(),e.subject());
  }
 });}
 private boolean eraseFiles(String predicate,UUID id,int batch){
  var files=db.queryForList("select id,owner_id,purpose from private_objects where "+predicate+" order by id limit ?",id,batch);
  for(var file:files)try{objects.getObject().delete((UUID)file.get("owner_id"),PrivateObjectStore.Purpose.valueOf((String)file.get("purpose")),(UUID)file.get("id"));}catch(PlatformException ex){if(ex.status()!=404)throw ex;}
  return files.size()<batch;
 }
 public boolean purge(DeletionManifest.Entry e,int batch){
  if(batch<1||batch>100)throw new IllegalArgumentException("Batch must be 1..100");
  if(e.kind().equals("WORKSPACE")){
   if(e.readableUntil().isAfter(clock.instant()))return false;
   // Separate queries avoid transaction-local settings during provider I/O.
   var files=db.queryForList("select o.id,o.owner_id,o.purpose from private_objects o where o.id in(select object_id from imports where workspace_id=? union select object_id from exports where workspace_id=? or scopes @> ?::jsonb) order by o.id limit ?",e.subject(),e.subject(),"[{\"workspaceId\":\""+e.subject()+"\"}]",batch);
   for(var f:files)try{objects.getObject().delete((UUID)f.get("owner_id"),PrivateObjectStore.Purpose.valueOf((String)f.get("purpose")),(UUID)f.get("id"));}catch(PlatformException ex){if(ex.status()!=404)throw ex;}
   if(files.size()==batch)return false;
   return Boolean.TRUE.equals(tx.execute(s->{db.queryForList("select id from workspaces where id=? for update",UUID.class,e.subject());db.queryForObject("select set_config('app.privacy.area',?,true)",String.class,e.subject().toString());
    db.update("update workspace_closures set state='PURGING' where workspace_id=? and state<>'COMPLETED'",e.subject());db.update("update workspaces set status='CLOSED' where id=?",e.subject());
    if(db.queryForObject("select count(*) from workspaces where id=?",Integer.class,e.subject())>0&&!areaErasure.step(e.subject(),batch))return false;
    // Account-wide exports may also contain this area's names and records.
    if(db.update("delete from exports where id in(select id from exports where workspace_id=? or scopes @> ?::jsonb limit ?)",e.subject(),"[{\"workspaceId\":\""+e.subject()+"\"}]",batch)>0)return false;
    if(cleanOrphans(batch)>0)return false;
    db.update("update workspace_closures set state='PURGED' where workspace_id=? and state<>'COMPLETED'",e.subject());return true;
   }));
  }
  for(var contributor:contributors)if(!contributor.purgePrivateData(e.subject(),batch))return false;
  if(!eraseFiles("owner_id=?",e.subject(),batch))return false;
  var owned=db.queryForList("select id from workspaces where owner_user_id=? order by id limit 1",UUID.class,e.subject());
  if(!owned.isEmpty()){var w=entry("WORKSPACE",owned.getFirst());purge(w,batch);return false;}
  return Boolean.TRUE.equals(tx.execute(s->{lockUser(e.subject());lockAreas(e.subject());
   if(!shared.step(e.subject(),batch))return false;
   for(String table:List.of("identity_mail","identity_tokens","session_metadata","policy_acceptances","command_receipts")){
    String key=table.equals("command_receipts")?"actor_user_id":"user_id";
    if(db.update("delete from "+table+" where ctid in(select ctid from "+table+" where "+key+"=? limit ?)",e.subject(),batch)>0)return false;
   }
   if(db.update("delete from platform_audit where id in(select id from platform_audit where actor_id=? or resource_id=? limit ?)",e.subject(),e.subject(),batch)>0)return false;
   var email=db.queryForList("select normalized_email from identity_users where id=?",String.class,e.subject());
   String emailHash=email.isEmpty()?null:invitations.emailDigest(email.getFirst());
   var invites=db.queryForList("select id from invitations where invited_by=? or accepted_by=? or email_digest=? limit ?",UUID.class,e.subject(),e.subject(),emailHash,batch);
   for(UUID invite:invites){db.update("delete from invitation_mail where id=?",invite);db.update("delete from invitations where id=?",invite);db.update("delete from jobs where payload_reference=?",invite);}if(!invites.isEmpty())return false;
   db.update("delete from privacy_closure_notices where user_id=?",e.subject());
   db.update("delete from identity_users where id=? and status='DELETING'",e.subject());if(cleanOrphans(batch)>0)return false;db.update("update privacy_deletions set state='PURGED' where user_id=? and state<>'COMPLETED'",e.subject());return true;
  }));
 }
 public void completed(DeletionManifest.Entry e){db.update("update "+(e.kind().equals("USER")?"privacy_deletions":"workspace_closures")+" set state='COMPLETED',completed_at=coalesce(completed_at,?),last_error_code=null where "+(e.kind().equals("USER")?"user_id":"workspace_id")+"=?",at(e.completedAt()),e.subject());}
 public void failed(DeletionManifest.Entry e){db.update("update "+(e.kind().equals("USER")?"privacy_deletions":"workspace_closures")+" set attempts=least(attempts+1,1000000),last_error_code='PURGE_RETRY_REQUIRED',next_attempt_at=? where "+(e.kind().equals("USER")?"user_id":"workspace_id")+"=? and state<>'COMPLETED'",at(clock.instant().plusSeconds(60)),e.subject());}
 public double overdueSeconds(){return db.queryForObject("select greatest(0,coalesce(extract(epoch from ?::timestamptz-min(purge_due_at)),0)) from (select purge_due_at from privacy_deletions where state<>'COMPLETED' union all select purge_due_at from workspace_closures where state not in ('NOTICE','COMPLETED')) pending",Double.class,now());}
 public double deadlinesApproaching(){return db.queryForObject("select count(*) from (select purge_due_at from privacy_deletions where state<>'COMPLETED' union all select purge_due_at from workspace_closures where state not in ('NOTICE','COMPLETED')) pending where purge_due_at<=?",Double.class,at(clock.instant().plus(Duration.ofDays(1))));}
 public void lifecycle(){tx.executeWithoutResult(s->{
  // Membership reads/writes carrying genuine browser activity postpone inactivity closure; job polling does not.
  db.update("delete from workspace_closures c using workspaces w where c.workspace_id=w.id and c.state='NOTICE' and w.last_member_activity_at>c.requested_at");
  var inactive=db.queryForList("select id from workspaces w where kind='HOUSEHOLD' and status='ACTIVE' and last_member_activity_at<=? and not exists(select 1 from workspace_closures c where c.workspace_id=w.id) order by id limit 20 for update skip locked",UUID.class,at(PrivacyDates.inactiveSince(clock.instant())));
  for(UUID w:inactive){Instant close=clock.instant().plus(Duration.ofDays(30));db.update("insert into workspace_closures(workspace_id,id,reason,requested_at,readable_until,purge_due_at,next_attempt_at,state) values(?,?,'INACTIVE',?,?,?,?, 'NOTICE')",w,UUID.randomUUID(),now(),at(close),at(close.plus(Duration.ofDays(30))),at(close));}
  closureNotices.refresh();
  db.update("update workspace_closures set state='REQUESTED' where state='NOTICE' and notice_confirmed_at is not null and readable_until<=?",now());
  db.update("update workspaces w set status='CLOSED',version=version+1 from workspace_closures c where w.id=c.workspace_id and c.readable_until<=? and c.state in ('REQUESTED','PURGING') and w.status<>'CLOSED'",now());
  var unverified=db.queryForList("select id from identity_users where status='PENDING_VERIFICATION' and created_at<=? order by id limit 20 for update skip locked",UUID.class,at(clock.instant().minus(Duration.ofDays(7))));
  for(UUID user:unverified){db.update("insert into privacy_deletions(user_id,id,requested_at,purge_due_at,next_attempt_at) values(?,?,?,?,?) on conflict(user_id) do nothing",user,UUID.randomUUID(),now(),at(PrivacyDates.purgeDue(clock.instant())),now());suppressUser(user,clock.instant());}
 });}
 private int cleanOrphans(int batch){
  int count=0;
  for(String table:List.of("jobs","outbox_events","platform_audit","command_receipts")){
   String field=Set.of("jobs","outbox_events").contains(table)?"payload_reference":"resource_id";
   count+=db.update("delete from "+table+" where ctid in(select t.ctid from "+table+" t where not exists(select 1 from privacy_retained_resource_ids r where r.id=t."+field+") limit ?)",batch);
  }
  return count;
 }
 public void securityCleanup(int batch){
  tx.executeWithoutResult(s->{
   db.update("update identity_mail set envelope=null,token_id=null where token_id in(select id from identity_tokens where expires_at<=? or consumed_at is not null)",now());
   db.update("delete from identity_tokens where id in(select id from identity_tokens where expires_at<=? or consumed_at is not null order by expires_at limit ?)",now(),batch);
   db.update("delete from identity_mail where id in(select id from identity_mail where created_at<=? order by created_at limit ?)",at(clock.instant().minus(Duration.ofDays(30))),batch);
   db.update("update invitations set state='EXPIRED',email_cipher=null where state='PENDING' and expires_at<=?",now());
   db.update("update invitation_mail m set envelope=null from invitations i where i.id=m.id and (i.state<>'PENDING' or i.expires_at<=?)",now());
   db.update("update invitations set email_cipher=null,email_digest=null,token_digest=null where ctid in(select ctid from invitations where state<>'PENDING' and (email_cipher is not null or email_digest is not null or token_digest is not null) limit ?)",batch);
   db.update("delete from invitation_mail where id in(select i.id from invitations i where i.state<>'PENDING' and coalesce(sent_at,i.created_at)<=? limit ?)",at(clock.instant().minus(Duration.ofDays(30))),batch);
   cleanOrphans(batch);
   db.update("delete from rate_limit_windows where ctid in(select ctid from rate_limit_windows where expires_at<=? limit ?)",now(),batch);
   db.update("delete from platform_audit where id in(select id from platform_audit where created_at<=? limit ?)",at(clock.instant().minus(Duration.ofDays(30))),batch);
   db.update("delete from privacy_deletions where state='COMPLETED' and completed_at<=?",at(clock.instant().minus(Duration.ofDays(42))));
   db.update("delete from workspace_closures where state='COMPLETED' and completed_at<=?",at(clock.instant().minus(Duration.ofDays(42))));
  });
 }
 // A normal restart conflicts with the live row. After restore, the first
 // starter inserts a fresh epoch and invalidates restored access atomically.
 // Concurrent starters wait for this transaction; a rollback leaves no marker.
 public void reconcileAccessEpoch(){tx.executeWithoutResult(s->{
  if(db.update("insert into access_epoch default values on conflict (singleton) do nothing")==0)return;
  db.update("delete from spring_session");db.update("delete from session_metadata");db.update("update identity_users set security_version=security_version+1");
  db.update("update identity_tokens set consumed_at=coalesce(consumed_at,?)",now());db.update("update identity_mail set envelope=null");
  db.update("update invitations set state='REVOKED',email_cipher=null,version=version+1 where state='PENDING'");db.update("update invitation_mail set envelope=null");
  db.update("update notification_digests set state='SUPPRESSED' where state in ('QUEUED','RETRY')");
  db.update("delete from jobs where type not in ('IMPORT_VALIDATE','IMPORT_COMMIT','IMPORT_UNDO','EXPORT_GENERATE')");
  db.update("update outbox_events set dispatched_at=coalesce(dispatched_at,?)",now());
 });}
}
