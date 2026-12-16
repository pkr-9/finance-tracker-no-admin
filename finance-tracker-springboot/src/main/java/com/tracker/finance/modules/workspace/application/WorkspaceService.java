package com.tracker.finance.modules.workspace.application;

import static com.tracker.finance.modules.workspace.application.WorkspaceViews.*;
import static com.tracker.finance.modules.workspace.domain.WorkspaceLimits.*;
import com.tracker.finance.modules.identity.application.ActorContext;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.infrastructure.*;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import jakarta.servlet.http.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public final class WorkspaceService implements WorkspaceAccess,ParticipantLookup {
    private final JdbcTemplate jdbc;
    private final ActorContext actors;
    private final CommandExecutor commands;
    private final AuditWriter audit;
    private final OutboxWriter outbox;
    private final InvitationSecrets secrets;
    private final InvitationMail mail;
    private final ObjectProvider<RateLimiter> rates;
    private final ObjectProvider<CursorCodec> cursors;
    private final ObjectProvider<FinancialExitPolicy> exitPolicy;
    private final Clock clock;
    private final Environment env;
    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final TransactionTemplate tx;
    public WorkspaceService(JdbcTemplate jdbc,ActorContext actors,CommandExecutor commands,AuditWriter audit,OutboxWriter outbox,
            InvitationSecrets secrets,InvitationMail mail,ObjectProvider<RateLimiter> rates,ObjectProvider<CursorCodec> cursors,
            ObjectProvider<FinancialExitPolicy> exitPolicy,Clock clock,Environment env,HttpServletRequest request,HttpServletResponse response,PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.actors=actors;this.commands=commands;this.audit=audit;this.outbox=outbox;this.secrets=secrets;this.mail=mail;
        this.exitPolicy=exitPolicy;this.rates=rates;this.cursors=cursors;this.clock=clock;this.env=env;this.request=request;this.response=response;
        tx=new TransactionTemplate(manager);tx.setTimeout(30);
    }
    private static PlatformException missing(){return new PlatformException(404,"RESOURCE_NOT_FOUND","This resource is not available.");}
    private static PlatformException invalidInvite(){return new PlatformException(400,"INVITATION_INVALID","This invitation is unavailable, expired, or intended for another verified email.");}
    private static PlatformException conflict(String code,String detail){return new PlatformException(409,code,detail);}
    private static String text(String value){String clean=value.strip();if(clean.isEmpty()||clean.codePoints().anyMatch(Character::isISOControl))throw PlatformException.invalid("INVALID_NAME");return clean;}
    private static String timezone(String value){if(!ZoneId.getAvailableZoneIds().contains(value))throw PlatformException.invalid("INVALID_TIMEZONE");return value;}
    private static java.sql.Timestamp stamp(Instant value){return java.sql.Timestamp.from(value);}
    private static long version(Map<String,Object> row){return ((Number)row.get("version")).longValue();}
    private static UUID id(Map<String,Object> row){return (UUID)row.get("id");}
    private static Instant expires(Map<String,Object> row){return ((java.sql.Timestamp)row.get("expires_at")).toInstant();}
    private UUID actorHint(){return Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());}
    private void event(UUID actor,String action,String type,UUID resource,long version) {
        audit.append(actor,action,new ResourceReference(type,resource),Identifiers.uuid(String.valueOf(request.getAttribute("requestId"))));
        outbox.append(action,resource,version,resource);
    }
    private void limit(String action,String subject,int max,Duration window) {
        var result=rates.getObject().acquire(action,subject,max,window);
        if(!result.allowed()){response.setHeader("Retry-After",Long.toString(result.retryAfterSeconds()));throw new PlatformException(429,"RATE_LIMITED","Too many requests. Try again later.");}
    }
    private Map<String,Object> workspace(UUID workspace,boolean lock) {
        // The immutable workspace ID is referenced by notifications. Serialize
        // changes while allowing concurrent FK checks (FOR KEY SHARE) during fanout.
        var rows=jdbc.queryForList("select * from workspaces where id=?"+(lock?" for no key update":""),workspace);
        if(rows.isEmpty())throw missing();return rows.getFirst();
    }
    private Grant access(UUID workspace,boolean owner,boolean write) {
        CommandExecutor.requireTransaction();UUID actor=actors.requireVerified();
        var row=workspace(workspace,true); // Same lock for resource-limit readers and commands.
        var roles=jdbc.queryForList("select role from memberships where workspace_id=? and user_id=? and status='ACTIVE'",String.class,workspace,actor);
        if(roles.isEmpty()||"CLOSED".equals(row.get("status"))||Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from workspace_closures where workspace_id=? and state<>'NOTICE' and readable_until<=?)",Boolean.class,workspace,stamp(clock.instant()))))throw missing();
        var attributes=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if("ACTIVE".equals(row.get("status"))&&attributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet&&"1".equals(servlet.getRequest().getHeader("X-User-Activity")))jdbc.update("update workspaces set last_member_activity_at=? where id=?",stamp(clock.instant()),workspace);
        if(owner&&!"OWNER".equals(roles.getFirst()))throw new PlatformException(403,"OWNER_REQUIRED","Only the area owner can do this.");
        if(write&&!"ACTIVE".equals(row.get("status")))throw conflict("WORKSPACE_READ_ONLY","This area is read-only.");
        return new Grant(actor,workspace,(String)row.get("kind"),roles.getFirst());
    }
    @Override public Grant requireMember(UUID workspace){return access(workspace,false,false);}
    @Override public Grant requireOwner(UUID workspace){return access(workspace,true,true);}
    @Override public Grant requireWritable(UUID workspace){return access(workspace,false,true);}
    private Grant household(UUID workspace,boolean owner){var grant=access(workspace,owner,owner);if(!"HOUSEHOLD".equals(grant.kind()))throw missing();return grant;}
    private Workspace view(UUID workspace,UUID actor) {
        var row=workspace(workspace,false);
        var roles=jdbc.queryForList("select role from memberships where workspace_id=? and user_id=? and status='ACTIVE'",String.class,workspace,actor);
        if(roles.isEmpty())throw missing();
        return new Workspace(workspace,Kind.valueOf((String)row.get("kind")),(String)row.get("name"),(String)row.get("currency"),(String)row.get("timezone"),roles.getFirst(),(String)row.get("status"),
            Map.of("householdsPerAdult",HOUSEHOLDS,"adultMembers",ADULTS,"dependentAliases",DEPENDENTS,"accounts",ACCOUNTS),version(row),closure(workspace));
    }
    private ClosureSchedule closure(UUID workspace){
        return jdbc.query("select reason,state,readable_until,purge_due_at,notice_confirmed_at from workspace_closures where workspace_id=?",(r,n)->new ClosureSchedule(r.getString(1),r.getString(2),r.getString(2).equals("NOTICE")&&r.getTimestamp(5)==null?null:r.getTimestamp(3).toInstant(),r.getString(2).equals("NOTICE")&&r.getTimestamp(5)==null?null:r.getTimestamp(4).toInstant()),workspace).stream().findFirst().orElse(null);
    }
    public WorkspacePage list() {
        return tx.execute(s->{UUID actor=actors.requireVerified();var ids=jdbc.queryForList("select w.id from workspaces w join memberships m on m.workspace_id=w.id where m.user_id=? and m.status='ACTIVE' and w.status<>'CLOSED' and not exists(select 1 from workspace_closures c where c.workspace_id=w.id and c.state<>'NOTICE' and c.readable_until<=?) order by w.kind,w.id",UUID.class,actor,stamp(clock.instant()));
            return new WorkspacePage(ids.stream().map(id->view(id,actor)).toList(),null);});
    }
    public Workspace get(UUID workspace){return tx.execute(s->view(workspace,requireMember(workspace).actorId()));}
    private void householdCapacity(UUID actor) {
        int count=jdbc.queryForObject("select count(*) from memberships m join workspaces w on w.id=m.workspace_id where m.user_id=? and m.status='ACTIVE' and w.kind='HOUSEHOLD' and w.status<>'CLOSED'",Integer.class,actor);
        if(count>=HOUSEHOLDS)throw conflict("HOUSEHOLD_LIMIT","You can belong to at most three households.");
    }
    private void addAdult(UUID workspace,UUID actor,String role) {
        jdbc.update("insert into memberships(workspace_id,user_id,role) values (?,?,?) on conflict(workspace_id,user_id) do update set status='ACTIVE',role=excluded.role,version=memberships.version+1,ended_at=null",workspace,actor,role);
        jdbc.update("insert into participants(id,workspace_id,user_id,kind) values (?,?,?,'ADULT') on conflict(workspace_id,user_id) do update set active=true,version=participants.version+1",UUID.randomUUID(),workspace,actor);
    }
    private UUID execute(String operation,UUID workspace,RequestCommand command,Runnable authorization,Supplier<UUID> effect,String type) {
        var result=commands.execute(new CommandExecutor.Intent(actorHint(),command.key(),operation,workspace,command.digest()),authorization,()->new ResourceReference(type,effect.get()));
        return result.resource().id();
    }
    public Workspace create(CreateWorkspace body,RequestCommand command) {
        String name=text(body.name()),zone=timezone(body.timezone());
        UUID created=execute("WS_CREATE",null,command,()->actors.requireVerified(),()->{
            UUID actor=actors.requireVerified();
            if(body.kind()==Kind.HOUSEHOLD)householdCapacity(actor);
            else if(jdbc.queryForObject("select count(*) from workspaces where owner_user_id=? and kind=? and status<>'CLOSED'",Integer.class,actor,body.kind().name())>0)
                throw conflict("AREA_EXISTS","You already have this private area.");
            UUID id=UUID.randomUUID();jdbc.update("insert into workspaces(id,kind,owner_user_id,name,timezone) values (?,?,?,?,?)",id,body.kind().name(),actor,name,zone);
            jdbc.update("update workspaces set label_actor_id=? where id=?",actor,id);addAdult(id,actor,"OWNER");event(actor,"WORKSPACE_CREATED","WORKSPACE",id,1);return id;
        },"WORKSPACE");return get(created);
    }
    public Workspace update(UUID workspace,UpdateWorkspace body,String etag) {
        if(body.name()==null&&body.timezone()==null)throw PlatformException.invalid("EMPTY_UPDATE");
        String name=body.name()==null?null:text(body.name()),zone=body.timezone()==null?null:timezone(body.timezone());
        return tx.execute(s->{UUID actor=requireOwner(workspace).actorId();var row=workspace(workspace,false);EntityTags.check(etag,version(row));
            jdbc.update("update workspaces set name=coalesce(?,name),timezone=coalesce(?,timezone),version=version+1,updated_at=?,last_member_activity_at=? where id=?",name,zone,stamp(clock.instant()),stamp(clock.instant()),workspace);
            if(name!=null&&!name.equals(row.get("name")))jdbc.update("update workspaces set label_actor_id=? where id=?",actor,workspace);event(actor,"WORKSPACE_UPDATED","WORKSPACE",workspace,version(row)+1);return view(workspace,actor);});
    }
    private Participant participant(Map<String,Object> row) {
        return new Participant(id(row),(String)row.get("kind"),(String)row.get("display_name"),(UUID)row.get("responsible_participant_id"),(Boolean)row.get("active"),version(row));
    }
    private Map<String,Object> participantRow(UUID workspace,UUID participant) {
        var rows=jdbc.queryForList("select p.*,coalesce(p.alias,u.display_name,'Former member') as display_name from participants p left join identity_users u on u.id=p.user_id where p.workspace_id=? and p.id=?",workspace,participant);
        if(rows.isEmpty())throw missing();return rows.getFirst();
    }
    @Override public Participant requireActive(UUID workspace,UUID participant) {
        requireWritable(workspace);var row=participantRow(workspace,participant);
        if(!Boolean.TRUE.equals(row.get("active")))throw conflict("PARTICIPANT_INACTIVE","Choose an active participant.");return participant(row);
    }
    public Members members(UUID workspace) {
        return tx.execute(s->{household(workspace,false);
            var adults=jdbc.query("select m.user_id,p.id,u.display_name,m.role,m.version from memberships m join participants p on p.workspace_id=m.workspace_id and p.user_id=m.user_id join identity_users u on u.id=m.user_id where m.workspace_id=? and m.status='ACTIVE' order by m.role desc,p.id",
                (rs,n)->new AdultMembership(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getLong(5)),workspace);
            var dependents=jdbc.queryForList("select p.*,p.alias as display_name from participants p where workspace_id=? and kind='DEPENDENT' and active=true order by p.id",workspace).stream().map(this::participant).toList();
            return new Members(adults,dependents,null);});
    }
    private void responsible(UUID workspace,UUID participant) {
        int count=jdbc.queryForObject("select count(*) from participants p join memberships m on m.workspace_id=p.workspace_id and m.user_id=p.user_id join identity_users u on u.id=m.user_id where p.workspace_id=? and p.id=? and p.kind='ADULT' and p.active=true and m.status='ACTIVE' and u.status='ACTIVE'",Integer.class,workspace,participant);
        if(count!=1)throw PlatformException.invalid("INVALID_RESPONSIBLE_ADULT");
    }
    public Participant createDependent(UUID workspace,CreateDependent body,RequestCommand command) {
        String alias=text(body.alias());UUID created=execute("DEPENDENT_CREATE",workspace,command,()->household(workspace,true),()->{
            if(jdbc.queryForObject("select count(*) from participants where workspace_id=? and kind='DEPENDENT' and active=true",Integer.class,workspace)>=DEPENDENTS)
                throw conflict("DEPENDENT_LIMIT","A household supports ten active dependent aliases.");
            responsible(workspace,body.responsibleAdultParticipantId());UUID id=UUID.randomUUID();
            jdbc.update("insert into participants(id,workspace_id,kind,alias,responsible_participant_id) values (?,?,'DEPENDENT',?,?)",id,workspace,alias,body.responsibleAdultParticipantId());
            jdbc.update("update participants set label_actor_id=? where id=?",actorHint(),id);event(actorHint(),"DEPENDENT_CREATED","PARTICIPANT",id,1);return id;
        },"PARTICIPANT");return tx.execute(s->{household(workspace,true);return participant(participantRow(workspace,created));});
    }
    public Participant updateDependent(UUID workspace,UUID dependent,UpdateDependent body,String etag) {
        if(body.alias()==null&&body.responsibleAdultParticipantId()==null)throw PlatformException.invalid("EMPTY_UPDATE");
        String alias=body.alias()==null?null:text(body.alias());
        return tx.execute(s->{UUID actor=household(workspace,true).actorId();var row=dependent(workspace,dependent,etag);
            if(body.responsibleAdultParticipantId()!=null)responsible(workspace,body.responsibleAdultParticipantId());
            jdbc.update("update participants set alias=coalesce(?,alias),responsible_participant_id=coalesce(?,responsible_participant_id),version=version+1,updated_at=? where id=? and workspace_id=?",alias,body.responsibleAdultParticipantId(),stamp(clock.instant()),dependent,workspace);
            if(alias!=null&&!alias.equals(row.get("alias")))jdbc.update("update participants set label_actor_id=? where id=?",actor,dependent);event(actor,"DEPENDENT_UPDATED","PARTICIPANT",dependent,version(row)+1);return participant(participantRow(workspace,dependent));});
    }
    private Map<String,Object> dependent(UUID workspace,UUID id,String etag) {
        var row=participantRow(workspace,id);if(!"DEPENDENT".equals(row.get("kind")))throw missing();EntityTags.check(etag,version(row));
        if(!Boolean.TRUE.equals(row.get("active")))throw conflict("PARTICIPANT_INACTIVE","This dependent is archived.");return row;
    }
    public void archiveDependent(UUID workspace,UUID dependent,String etag) {
        tx.executeWithoutResult(s->{UUID actor=household(workspace,true).actorId();var row=dependent(workspace,dependent,etag);
            jdbc.update("update participants set active=false,version=version+1,updated_at=? where id=? and workspace_id=?",stamp(clock.instant()),dependent,workspace);
            event(actor,"DEPENDENT_ARCHIVED","PARTICIPANT",dependent,version(row)+1);});
    }
    private void expireInvites(UUID workspace) {
        jdbc.update("update invitations set state='EXPIRED',version=version+1,updated_at=? where workspace_id=? and state='PENDING' and expires_at<=?",stamp(clock.instant()),workspace,stamp(clock.instant()));
    }
    private Invitation invitation(Map<String,Object> row) {
        String state=(String)row.get("state");if("PENDING".equals(state)&&!expires(row).isAfter(clock.instant()))state="EXPIRED";
        return new Invitation(id(row),secrets.email((String)row.get("key_version"),id(row),(byte[])row.get("email_cipher")),state,expires(row),version(row));
    }
    private Map<String,Object> invitationRow(UUID workspace,UUID invitation) {
        var rows=jdbc.queryForList("select * from invitations where workspace_id=? and id=?",workspace,invitation);if(rows.isEmpty())throw missing();return rows.getFirst();
    }
    public Invitation createInvite(UUID workspace,InviteEmail body,RequestCommand command) {
        String email=body.email().strip().toLowerCase(Locale.ROOT);
        UUID created=execute("INVITE_CREATE",workspace,command,()->household(workspace,true),()->{
            UUID actor=actorHint();expireInvites(workspace);
            if(jdbc.queryForObject("select count(*) from memberships m join identity_users u on u.id=m.user_id where m.workspace_id=? and m.status='ACTIVE' and u.normalized_email=?",Integer.class,workspace,email)>0)
                throw conflict("ALREADY_MEMBER","This adult already belongs to this household.");
            String digest=secrets.emailDigest(email);
            if(jdbc.queryForObject("select count(*) from invitations where workspace_id=? and email_digest=? and state='PENDING'",Integer.class,workspace,digest)>0)
                throw conflict("INVITATION_EXISTS","A pending invitation already exists for this email.");
            int adults=jdbc.queryForObject("select count(*) from memberships where workspace_id=? and status='ACTIVE'",Integer.class,workspace);
            int pending=jdbc.queryForObject("select count(*) from invitations where workspace_id=? and state='PENDING'",Integer.class,workspace);
            if(adults+pending>=ADULTS)throw conflict("MEMBER_LIMIT","All ten adult places are occupied or reserved by pending invitations.");
            limit("INVITE_ACTOR",actor.toString(),30,Duration.ofDays(1));limit("INVITE_ADDRESS",email,1,Duration.ofMinutes(1));
            UUID id=UUID.randomUUID();String token=secrets.token(),key=secrets.version();
            jdbc.update("insert into invitations(id,workspace_id,invited_by,email_digest,email_cipher,key_version,token_digest,expires_at) values (?,?,?,?,?,?,?,?)",
                id,workspace,actor,digest,secrets.encrypt(key,id,email),key,secrets.tokenDigest(token),stamp(clock.instant().plus(Duration.ofDays(7))));
            mail.enqueue(id,email,env.getProperty("app.frontend-origin","http://localhost:5173")+"/join-household#token="+token);
            event(actor,"INVITATION_CREATED","INVITATION",id,1);return id;
        },"INVITATION");return tx.execute(s->{household(workspace,true);return invitation(invitationRow(workspace,created));});
    }
    public InvitationPage invitations(UUID workspace,Integer requested,String cursor) {
        return tx.execute(s->{UUID actor=household(workspace,true).actorId();int limit=CursorCodec.limit(requested);String scope="invitations:"+actor+":"+workspace+":id";
            UUID after=cursor==null?new UUID(0,0):Identifiers.uuid(cursors.getObject().decode(scope,cursor));
            var rows=jdbc.queryForList("select * from invitations where workspace_id=? and id>? order by id limit ?",workspace,after,limit+1);
            String next=rows.size()>limit?cursors.getObject().encode(scope,id(rows.get(limit-1)).toString()):null;
            return new InvitationPage(rows.stream().limit(limit).map(this::invitation).toList(),next);});
    }
    public void revokeInvite(UUID workspace,UUID invitation,String etag) {
        tx.executeWithoutResult(s->{UUID actor=household(workspace,true).actorId();var row=invitationRow(workspace,invitation);EntityTags.check(etag,version(row));
            if(!"PENDING".equals(row.get("state")))throw conflict("INVITATION_FINAL","This invitation is no longer pending.");
            jdbc.update("update invitations set state='REVOKED',version=version+1,updated_at=? where id=?",stamp(clock.instant()),invitation);
            jdbc.update("update invitation_mail set envelope=null where id=?",invitation);event(actor,"INVITATION_REVOKED","INVITATION",invitation,version(row)+1);});
    }
    private Map<String,Object> tokenRow(String token,UUID actor,boolean replay) {
        var rows=jdbc.queryForList("select * from invitations where token_digest=?",secrets.tokenDigest(token));if(rows.isEmpty())throw invalidInvite();
        var first=rows.getFirst();var workspace=workspace((UUID)first.get("workspace_id"),true);
        var row=invitationRow(id(workspace),id(first));
        String email=jdbc.queryForObject("select normalized_email from identity_users where id=?",String.class,actor);
        if(!"ACTIVE".equals(workspace.get("status"))||!secrets.emailDigest(email).equals(row.get("email_digest")))throw invalidInvite();
        boolean acceptedReplay=replay&&"ACCEPTED".equals(row.get("state"))&&actor.equals(row.get("accepted_by"));
        if(!acceptedReplay&&(!"PENDING".equals(row.get("state"))||!expires(row).isAfter(clock.instant())))throw invalidInvite();
        if(acceptedReplay)requireMember(id(workspace));return row;
    }
    public InvitationPreview resolve(ResolveInvitation body) {
        return tx.execute(s->{UUID actor=actors.requireVerified();limit("INVITE_RESOLVE",actor.toString(),30,Duration.ofMinutes(1));var row=tokenRow(body.token(),actor,false);
            String inviter=jdbc.queryForObject("select display_name from identity_users where id=?",String.class,row.get("invited_by"));
            return new InvitationPreview((String)workspace((UUID)row.get("workspace_id"),false).get("name"),inviter,expires(row),
                "All active household members can see shared names, spending and splits. Personal and freelance records stay private. Previously shared history may be retained after you leave.");});
    }
    public Workspace accept(AcceptInvitation body,RequestCommand command) {
        if(!Boolean.TRUE.equals(body.acknowledgedSharedVisibility()))throw PlatformException.invalid("SHARING_ACKNOWLEDGMENT_REQUIRED");
        UUID joined=execute("INVITE_ACCEPT",null,command,()->{UUID actor=actors.requireVerified();tokenRow(body.token(),actor,true);},()->{
            UUID actor=actors.requireVerified();var row=tokenRow(body.token(),actor,false);UUID workspace=(UUID)row.get("workspace_id");householdCapacity(actor);
            if(jdbc.queryForObject("select count(*) from memberships where workspace_id=? and user_id=? and status='ACTIVE'",Integer.class,workspace,actor)>0)throw conflict("ALREADY_MEMBER","You already belong to this household.");
            if(jdbc.queryForObject("select count(*) from memberships where workspace_id=? and status='ACTIVE'",Integer.class,workspace)>=ADULTS)throw conflict("MEMBER_LIMIT","This household already has ten adults.");
            addAdult(workspace,actor,"MEMBER");jdbc.update("update invitations set state='ACCEPTED',accepted_by=?,version=version+1,updated_at=? where id=?",actor,stamp(clock.instant()),id(row));
            jdbc.update("update invitation_mail set envelope=null where id=?",id(row));
            jdbc.update("update workspaces set version=version+1,last_member_activity_at=?,updated_at=? where id=?",stamp(clock.instant()),stamp(clock.instant()),workspace);
            event(actor,"INVITATION_ACCEPTED","INVITATION",id(row),version(row)+1);return workspace;
        },"WORKSPACE");return get(joined);
    }

    public void exit(UUID w,UUID target,String reason,RequestCommand cmd) {
        boolean removal=target!=null;
        String action=removal?"MEMBER_REMOVED":"MEMBER_LEFT";
        execute(action,w,cmd,()->{
            if(removal) { household(w,true); actors.requireRecent(); }
            else { requireWritable(w); household(w,false); }
        },()->{
            UUID actor=actorHint(),user=removal?target:actor;
            var rows=jdbc.queryForList("""
                SELECT m.role,m.version,p.id FROM memberships m JOIN participants p
                ON p.workspace_id=m.workspace_id AND p.user_id=m.user_id
                WHERE m.workspace_id=? AND m.user_id=? AND m.status='ACTIVE' FOR UPDATE OF m,p
                """,w,user);
            if(rows.isEmpty())throw missing();
            var member=rows.getFirst(); UUID person=id(member);
            EntityTags.check(cmd.etag(),version(member));
            if("OWNER".equals(member.get("role")))throw conflict("TRANSFER_OWNERSHIP","Transfer household ownership before leaving.");
            if(removal && (reason==null || reason.isBlank()))throw PlatformException.invalid("REASON_REQUIRED");
            var policy=exitPolicy.getObject();
            var blockers=policy.blockers(w,person);
            if(!blockers.isEmpty())throw conflict(blockers.getFirst().code(),"Resolve the outstanding balance, settlement or dependent responsibility before ending membership.");
            policy.departing(w,user,person,actor,action,reason);
            jdbc.update("UPDATE memberships SET status=?,ended_at=?,version=version+1 WHERE workspace_id=? AND user_id=?",removal?"REMOVED":"LEFT",stamp(clock.instant()),w,user);
            jdbc.update("UPDATE participants SET active=false,version=version+1,updated_at=? WHERE workspace_id=? AND id=?",stamp(clock.instant()),w,person);
            jdbc.update("UPDATE workspaces SET version=version+1,updated_at=?,last_member_activity_at=? WHERE id=?",stamp(clock.instant()),stamp(clock.instant()),w);
            event(actor,action,"PARTICIPANT",person,version(member)+1); return person;
        },"PARTICIPANT");
    }
    public Workspace transfer(UUID workspace,TransferOwner body,RequestCommand command) {
        execute("OWNER_TRANSFER",workspace,command,()->{if(!access(workspace,true,false).kind().equals("HOUSEHOLD"))throw missing();actors.requireRecent();},()->{
            UUID actor=actorHint();var row=workspace(workspace,false);EntityTags.check(command.etag(),version(row));UUID next=body.newOwnerUserId();
            if(actor.equals(next))throw PlatformException.invalid("INVALID_NEW_OWNER");
            if(jdbc.queryForObject("select count(*) from memberships m join identity_users u on u.id=m.user_id where m.workspace_id=? and m.user_id=? and m.status='ACTIVE' and u.status='ACTIVE'",Integer.class,workspace,next)!=1)throw PlatformException.invalid("INVALID_NEW_OWNER");
            jdbc.update("update memberships set role='MEMBER',version=version+1 where workspace_id=? and user_id=?",workspace,actor);
            jdbc.update("update memberships set role='OWNER',version=version+1 where workspace_id=? and user_id=?",workspace,next);
            jdbc.update("update workspaces set owner_user_id=?,version=version+1,updated_at=?,last_member_activity_at=? where id=?",next,stamp(clock.instant()),stamp(clock.instant()),workspace);
            event(actor,"OWNER_TRANSFERRED","WORKSPACE",workspace,version(row)+1);return workspace;
        },"WORKSPACE");return get(workspace);
    }
}
