package com.tracker.finance.modules.privacy.infrastructure;
import com.tracker.finance.modules.identity.infrastructure.IdentityMail;
import java.time.*;import java.sql.Timestamp;import java.util.*;
import org.springframework.core.env.Environment;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.stereotype.Component;
@Component public final class ClosureNotices {
 private final JdbcTemplate db;private final IdentityMail mail;private final Clock clock;private final Environment env;
 public ClosureNotices(JdbcTemplate db,IdentityMail mail,Clock clock,Environment env){this.db=db;this.mail=mail;this.clock=clock;this.env=env;}
 public void enqueue(UUID workspace){
  var rows=db.queryForList("select id,reason from workspace_closures where workspace_id=?",workspace);if(rows.isEmpty())return;var closure=rows.getFirst();
  var recipients=db.queryForList("select u.id,u.normalized_email from memberships m join identity_users u on u.id=m.user_id where m.workspace_id=? and m.status='ACTIVE' and u.status='ACTIVE' and u.email_verified_at is not null",workspace);
  for(var recipient:recipients){
   UUID user=(UUID)recipient.get("id");var prior=db.queryForList("select accepted_at,attempted_at from privacy_closure_notices where closure_id=? and user_id=?",closure.get("id"),user);
   if(!prior.isEmpty()&&(prior.getFirst().get("accepted_at")!=null||((Timestamp)prior.getFirst().get("attempted_at")).toInstant().plus(Duration.ofDays(1)).isAfter(clock.instant())))continue;
   String message=closure.get("reason").equals("INACTIVE")?"An inactive household is being considered for closure. Open the area to keep it active. At least 30 days of notice will be provided before closing.":"An area you belong to is now read-only. You have 30 days to read or export its records before access ends.";
   UUID id=mail.enqueue(user,null,(String)recipient.get("normalized_email"),"Finance Tracker: area closure notice",message+"\nReview the dates in your area settings: "+env.getRequiredProperty("app.cors.allowed-origins")+"/areas",clock.instant().plus(Duration.ofDays(1)));
   db.update("update identity_mail set closure_id=? where id=?",closure.get("id"),id);
   db.update("insert into privacy_closure_notices(closure_id,user_id,mail_id,attempted_at) values(?,?,?,?) on conflict(closure_id,user_id) do update set mail_id=excluded.mail_id,attempted_at=excluded.attempted_at",closure.get("id"),user,id,Timestamp.from(clock.instant()));
  }
 }
 public void refresh(){
  db.update("update privacy_closure_notices n set accepted_at=m.sent_at from identity_mail m where m.id=n.mail_id and m.sent_at is not null and n.accepted_at is null");
  var pending=db.queryForList("select workspace_id from workspace_closures where state='NOTICE' and notice_confirmed_at is null order by requested_at limit 20",UUID.class);
  for(UUID w:pending){enqueue(w);
   boolean accepted=Boolean.TRUE.equals(db.queryForObject("select not exists(select 1 from memberships m join identity_users u on u.id=m.user_id join workspace_closures c on c.workspace_id=m.workspace_id left join privacy_closure_notices n on n.closure_id=c.id and n.user_id=m.user_id where m.workspace_id=? and m.status='ACTIVE' and u.status='ACTIVE' and n.accepted_at is null)",Boolean.class,w));
   if(accepted)db.update("update workspace_closures set notice_confirmed_at=?,readable_until=?,purge_due_at=?,next_attempt_at=? where workspace_id=? and notice_confirmed_at is null",Timestamp.from(clock.instant()),Timestamp.from(clock.instant().plus(Duration.ofDays(30))),Timestamp.from(clock.instant().plus(Duration.ofDays(60))),Timestamp.from(clock.instant().plus(Duration.ofDays(30))),w);
  }
 }
}
