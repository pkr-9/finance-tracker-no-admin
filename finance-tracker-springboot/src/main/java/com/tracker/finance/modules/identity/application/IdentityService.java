package com.tracker.finance.modules.identity.application;

import static com.tracker.finance.modules.identity.application.IdentityViews.*;
import com.tracker.finance.modules.identity.infrastructure.*;
import com.tracker.finance.modules.identity.domain.SessionPolicy;
import com.tracker.finance.modules.platform.application.AuditWriter;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import jakarta.servlet.http.*;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Identity transactions lock user -> metadata/token. No email provider I/O inside a transaction.
 * UUID identity is distinct from the legacy users schema; M20 must explicitly migrate that schema. */
@Service
public final class IdentityService implements ActorContext {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final IdentityPasswords passwords;
    private final IdentityThrottle throttle;
    private final IdentityMail mail;
    private final AuditWriter audit;
    private final Clock clock;
    private final Environment env;
    private final HttpServletRequest request;
    private final ObjectProvider<CursorCodec> cursors;
    private final SecureRandom random=new SecureRandom();
    public IdentityService(JdbcTemplate jdbc,PlatformTransactionManager manager,IdentityPasswords passwords,
            IdentityThrottle throttle,IdentityMail mail,AuditWriter audit,Clock clock,Environment env,
            HttpServletRequest request,ObjectProvider<CursorCodec> cursors) {
        this.jdbc=jdbc;tx=new TransactionTemplate(manager);this.passwords=passwords;this.throttle=throttle;
        this.mail=mail;this.audit=audit;this.clock=clock;this.env=env;this.request=request;this.cursors=cursors;
    }
    public String termsVersion() { return env.getProperty("app.identity.terms-version","2026-12-15.1"); }
    public String privacyVersion() { return env.getProperty("app.identity.privacy-version","2026-12-15.1"); }
    public boolean registrationOpen() {
        return env.getProperty("app.registration-open",Boolean.class,false)
            && jdbc.queryForObject("select count(*) from identity_users",Integer.class)<100;
    }
    public Acknowledgment acknowledge() { return new Acknowledgment("If this request can be completed, an email will arrive shortly. Check spam and try again later if it does not arrive."); }
    private Instant now() { return clock.instant(); }
    private static java.sql.Timestamp stamp(Instant value) { return java.sql.Timestamp.from(value); }
    private static Instant instant(Map<String,Object> row,String key) { return row.get(key)==null?null:((java.sql.Timestamp)row.get(key)).toInstant(); }
    private static String normalized(String value) { return value.strip().toLowerCase(Locale.ROOT); }
    private String source() { return request.getRemoteAddr(); } // Never trust caller-supplied forwarding headers.
    private UUID requestId() {
        try { return UUID.fromString(String.valueOf(request.getAttribute("requestId"))); }
        catch(IllegalArgumentException ex) { return UUID.randomUUID(); }
    }
    private void audit(UUID user,String action) { audit.append(user,action,new ResourceReference("IDENTITY",user),requestId()); }
    private Map<String,Object> user(UUID id,boolean lock) {
        var rows=jdbc.queryForList("select * from identity_users where id=?"+(lock?" for update":""),id);
        if(rows.isEmpty()||"DELETING".equals(rows.getFirst().get("status"))) throw unauthenticated();
        return rows.getFirst();
    }
    private Optional<Map<String,Object>> byIdentifier(String identifier) {
        var rows=jdbc.queryForList("select * from identity_users where "+(identifier.contains("@")?"normalized_email":"normalized_username")+"=? and status<>'DELETING'",identifier);
        return rows.stream().findFirst();
    }
    public static PlatformException unauthenticated() { return new PlatformException(401,"AUTHENTICATION_REQUIRED","Sign in to continue."); }
    private PlatformException tokenInvalid() { return new PlatformException(400,"TOKEN_INVALID","This link is invalid or expired. Request a new link."); }
    private Map<String,Object> current(boolean lock) {
        HttpSession session=request.getSession(false);
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(session==null||auth==null||!auth.isAuthenticated()) throw unauthenticated();
        UUID actor;
        try { actor=UUID.fromString(auth.getName()); } catch(IllegalArgumentException ex) { throw unauthenticated(); }
        var account=user(actor,lock);
        var rows=jdbc.queryForList("select * from session_metadata where session_id=? and user_id=?"+(lock?" for update":""),session.getId(),actor);
        if(rows.isEmpty()) throw unauthenticated();
        var metadata=rows.getFirst();
        SessionPolicy.requireLive(((Number)account.get("security_version")).longValue(),((Number)metadata.get("security_version")).longValue(),
                instant(metadata,"absolute_expires_at"),instant(metadata,"last_user_activity_at"),now());
        return metadata;
    }
    @Override public UUID requireUser() {
        if(SecurityContextHolder.getContext().getAuthentication() instanceof BackgroundActor.Principal background) {
            com.tracker.finance.modules.platform.application.CommandExecutor.requireTransaction();
            if(org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()!=null)throw unauthenticated();
            var account=user(background.user(),true);
            if(!"ACTIVE".equals(account.get("status"))||((Number)account.get("security_version")).longValue()!=background.version())
                throw new PlatformException(403,"BACKGROUND_AUTHORIZATION_REVOKED","The confirmed job authorization is no longer valid.");
            return background.user();
        }
        return (UUID)current(true).get("user_id");
    }
    public long backgroundSecurityVersion(){return ((Number)user(requireVerified(),false).get("security_version")).longValue();}
    @Override public UUID requireVerified() {
        UUID id=requireUser(); SessionPolicy.requireVerified(user(id,false).get("email_verified_at")!=null);
        return id;
    }
    @Override public UUID requireRecent() {
        var metadata=current(true); Instant at=instant(metadata,"reauthenticated_at");
        SessionPolicy.requireRecent(at,now());
        return (UUID)metadata.get("user_id");
    }
    /** Called after CSRF and before authorization. Polling may update last_seen, never last activity. */
    public void validateSession() {
        tx.executeWithoutResult(s->{
            var metadata=current(true);
            boolean activity="1".equals(request.getHeader("X-User-Activity"));
            Instant previous=instant(metadata,"last_user_activity_at");
            jdbc.update("update session_metadata set last_seen_at=?,last_user_activity_at=? where public_id=?",
                    stamp(now()),stamp(activity&&previous.plusSeconds(30).isBefore(now())?now():previous),metadata.get("public_id"));
        });
    }
    public void register(Register input,HttpServletResponse response) {
        throttle.check("REGISTER_IP",source(),5,Duration.ofHours(1),response);
        passwords.validate(input.password());
        if(!Boolean.TRUE.equals(input.adultAttested()) || !termsVersion().equals(input.acceptedTermsVersion()) || !privacyVersion().equals(input.acceptedPrivacyVersion()))
            throw PlatformException.invalid("POLICY_ACCEPTANCE_REQUIRED");
        String email=normalized(input.email()), username=normalized(input.username()), display=displayName(input.displayName());
        String hash=passwords.encode(input.password()); // Same work for an already registered identity.
        tx.executeWithoutResult(s->{
            jdbc.queryForObject("select id from identity_registration_gate where id=1 for update",Integer.class);
            if(!registrationOpen()) throw new PlatformException(503,"REGISTRATION_CLOSED","Registration is currently closed. Please try again later.");
            if(jdbc.queryForObject("select count(*) from identity_users where normalized_email=? or normalized_username=?",Integer.class,email,username)>0) return;
            UUID id=UUID.randomUUID();
            jdbc.update("insert into identity_users(id,normalized_email,normalized_username,display_name,password_hash,adult_attested_at) values (?,?,?,?,?,?)",id,email,username,display,hash,stamp(now()));
            jdbc.update("insert into policy_acceptances values (?,?,?,?)",id,termsVersion(),privacyVersion(),stamp(now()));
            if(throttle.deliveryAllowed(email)) issue(id,"VERIFY",email,null);
            audit(id,"REGISTERED");
        });
    }
    public SessionView login(Login input,HttpServletResponse response) {
        throttle.check("LOGIN_IP",source(),30,Duration.ofMinutes(15),response);
        String identifier=normalized(input.identifier());
        var found=byIdentifier(identifier);
        String attempt=throttle.reserveLogin(found.map(r->r.get("id").toString()).orElse(identifier),response);
        String stored=found.map(r->(String)r.get("password_hash")).orElse(null);
        if(!passwords.matches(input.password(),stored)) throw new PlatformException(401,"INVALID_CREDENTIALS","The sign-in details are incorrect.");
        UUID id=(UUID)found.orElseThrow().get("id");
        // Replace pre-auth state rather than copying arbitrary attributes into the authenticated session.
        HttpSession previous=request.getSession(false); if(previous!=null) previous.invalidate();
        HttpSession session=request.getSession(true); session.setMaxInactiveInterval(1800);
        tx.executeWithoutResult(s->{
            var account=user(id,true);
            if(!Objects.equals(stored,account.get("password_hash"))) throw unauthenticated();
            if(passwords.upgradeEncoding(stored)) jdbc.update("update identity_users set password_hash=? where id=?",passwords.upgrade(input.password()),id);
            // At most 20 sessions per actor. Rotate oldest out without revealing cookie IDs.
            var old=jdbc.queryForList("select session_id from session_metadata where user_id=? order by authenticated_at desc offset 19",String.class,id);
            old.forEach(this::revokeSecret);
            jdbc.update("""
                insert into session_metadata(public_id,session_id,user_id,security_version,authenticated_at,absolute_expires_at,last_seen_at,last_user_activity_at,device_label)
                values (?,?,?,?,?,?,?,?,?)
                """,UUID.randomUUID(),session.getId(),id,account.get("security_version"),stamp(now()),stamp(now().plus(Duration.ofDays(7))),stamp(now()),stamp(now()),deviceLabel());
            audit(id,"SIGNED_IN");
        });
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(id.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context,request,response);
        new HttpSessionCsrfTokenRepository().saveToken(null,request,response);
        throttle.success(attempt);
        return session();
    }
    private String deviceLabel() {
        String agent=Optional.ofNullable(request.getHeader("User-Agent")).orElse("");
        String browser=agent.contains("Edg/")?"Edge":agent.contains("Firefox/")?"Firefox":agent.contains("Chrome/")?"Chrome":agent.contains("Safari/")?"Safari":"Browser";
        return browser+(agent.contains("Mobile")?" on mobile":"");
    }
    public SessionView session() {
        return tx.execute(s->{ var metadata=current(false); var account=user((UUID)metadata.get("user_id"),false);
            Instant recent=instant(metadata,"reauthenticated_at");
            return new SessionView(new UserView((UUID)account.get("id"),(String)account.get("display_name"),account.get("email_verified_at")!=null),
                    instant(metadata,"authenticated_at"),instant(metadata,"last_user_activity_at").plusSeconds(1800),instant(metadata,"absolute_expires_at"),recent==null?null:recent.plusSeconds(300)); });
    }
    public void logout() {
        tx.executeWithoutResult(s->{UUID id=requireUser(); revokeSecret(request.getSession(false).getId());audit(id,"SIGNED_OUT");}); clearBrowserSession();
    }
    private void clearBrowserSession() {
        HttpSession session=request.getSession(false); if(session!=null) session.invalidate(); SecurityContextHolder.clearContext();
    }
    private void revokeSecret(String secret) {
        jdbc.update("delete from session_metadata where session_id=?",secret);
        jdbc.update("delete from spring_session where session_id=?",secret);
    }
    private void revokeAll(UUID id) {
        jdbc.update("update identity_users set security_version=security_version+1,version=version+1 where id=?",id);
        jdbc.update("delete from session_metadata where user_id=?",id);
        jdbc.update("delete from spring_session where principal_name=?",id.toString());
    }
    public Reauthentication reauthenticate(Password input,HttpServletResponse response) {
        UUID id=tx.execute(s->requireUser());
        throttle.check("REAUTH_IP",source(),30,Duration.ofMinutes(15),response);
        String attempt=throttle.reserveLogin(id.toString(),response);
        return tx.execute(s->{
            requireUser(); var account=user(id,true);
            if(!passwords.matches(input.password(),(String)account.get("password_hash"))) throw new PlatformException(400,"INVALID_CREDENTIALS","The password is incorrect.");
            jdbc.update("update session_metadata set reauthenticated_at=? where session_id=?",stamp(now()),request.getSession(false).getId());
            throttle.success(attempt); audit(id,"REAUTHENTICATED"); return new Reauthentication(now().plusSeconds(300));
        });
    }
    public void passwordChange(NewPassword input) {
        passwords.validate(input.newPassword()); String hash=passwords.encode(input.newPassword());
        tx.executeWithoutResult(s->{UUID id=requireRecent();jdbc.update("update identity_users set password_hash=? where id=?",hash,id);invalidateTokens(id);revokeAll(id);audit(id,"PASSWORD_CHANGED");});
        clearBrowserSession();
    }
    public void requestToken(EmailRequest input,String purpose,HttpServletResponse response) {
        long started=System.nanoTime();
        String email=normalized(input.email()); emailLimits(email,response);
        try { tx.executeWithoutResult(s->{
            var rows=byIdentifier(email); if(rows.isEmpty()) return;
            UUID id=(UUID)rows.get().get("id"); var account=user(id,true);
            if("VERIFY".equals(purpose)&&account.get("email_verified_at")!=null) return;
            if(throttle.deliveryAllowed(email)) issue(id,purpose,email,null);
        }); } finally { padAcknowledgment(started); }
    }
    private void padAcknowledgment(long started) {
        long remaining=Duration.ofMillis(150).toNanos()-(System.nanoTime()-started);
        while(remaining>0 && !Thread.currentThread().isInterrupted()) {
            java.util.concurrent.locks.LockSupport.parkNanos(remaining);
            remaining=Duration.ofMillis(150).toNanos()-(System.nanoTime()-started);
        }
    }
    public void limitAuthenticated(HttpServletResponse response) {
        UUID id=(UUID)current(false).get("user_id");
        boolean read=Set.of("GET","HEAD","OPTIONS").contains(request.getMethod());
        throttle.check(read?"USER_READ":"USER_WRITE",id.toString(),read?120:30,Duration.ofMinutes(1),response);
    }
    private void emailLimits(String email,HttpServletResponse response) {
        throttle.check("IDENTITY_MAIL_IP",source(),20,Duration.ofHours(1),response);
        throttle.check("IDENTITY_MAIL_ADDRESS",email,3,Duration.ofHours(1),response);
    }
    public void emailChange(NewEmail input,HttpServletResponse response) {
        String email=normalized(input.newEmail()); emailLimits(email,response);
        tx.executeWithoutResult(s->{
            UUID id=requireRecent();
            if(jdbc.queryForObject("select count(*) from identity_users where normalized_email=?",Integer.class,email)>0) return;
            if(throttle.deliveryAllowed(email)) issue(id,"EMAIL",email,email);
            audit(id,"EMAIL_CHANGE_REQUESTED");
        });
    }
    private void invalidateTokens(UUID id) {
        jdbc.update("update identity_tokens set consumed_at=? where user_id=? and consumed_at is null",stamp(now()),id);
        jdbc.update("update identity_mail set envelope=null where user_id=? and token_id is not null",id);
    }
    private void issue(UUID user,String purpose,String email,String proposed) {
        jdbc.update("update identity_tokens set consumed_at=? where user_id=? and purpose=? and consumed_at is null",stamp(now()),user,purpose);
        jdbc.update("update identity_mail set envelope=null where token_id in (select id from identity_tokens where user_id=? and purpose=?)",user,purpose);
        byte[] bytes=new byte[32];random.nextBytes(bytes);
        String secret=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); Arrays.fill(bytes,(byte)0);
        UUID id=UUID.randomUUID(); Instant expires=now().plusSeconds("RESET".equals(purpose)?1800:86400);
        jdbc.update("insert into identity_tokens(id,user_id,purpose,digest,proposed_email,expires_at) values (?,?,?,?,?,?)",id,user,purpose,digest(secret),proposed,stamp(expires));
        String page=switch(purpose) {case "RESET"->"reset-password";case "EMAIL"->"confirm-email";default->"verify-email";};
        String link=env.getRequiredProperty("app.cors.allowed-origins")+"/"+page+"#token="+secret;
        mail.enqueue(user,id,email,"Personal Finance Tracker: "+switch(purpose){case "RESET"->"reset your password";case "EMAIL"->"confirm your new email";default->"verify your email";},
                "Open this link, then confirm the action on the page:\n"+link+"\n\nThis link expires in "+("RESET".equals(purpose)?"30 minutes":"24 hours")+" and works once. If you did not request this, ignore this message.",expires);
    }
    private static String digest(String value) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex) {throw new IllegalStateException(ex);}
    }
    public void consumeToken(String secret,String purpose,String newPassword,HttpServletResponse response) {
        throttle.check("TOKEN_IP",source(),10,Duration.ofMinutes(15),response);
        if(secret==null||!secret.matches("[A-Za-z0-9_-]{43}")) throw tokenInvalid();
        String hash="RESET".equals(purpose)?passwords.encode(newPassword):null;
        tx.executeWithoutResult(s->{
            var found=jdbc.queryForList("select user_id from identity_tokens where digest=? and purpose=?",digest(secret),purpose);
            if(found.isEmpty()) throw tokenInvalid();
            UUID id=(UUID)found.getFirst().get("user_id"); var account=user(id,true);
            var tokens=jdbc.queryForList("select * from identity_tokens where digest=? and purpose=? for update",digest(secret),purpose);
            if(tokens.isEmpty()) throw tokenInvalid(); var token=tokens.getFirst();
            if(token.get("consumed_at")!=null || !instant(token,"expires_at").isAfter(now())) throw tokenInvalid();
            if("RESET".equals(purpose)) jdbc.update("update identity_users set password_hash=? where id=?",hash,id);
            if("VERIFY".equals(purpose)) jdbc.update("update identity_users set email_verified_at=?,status='ACTIVE' where id=?",stamp(now()),id);
            if("EMAIL".equals(purpose)) {
                // Gate also serializes email uniqueness with registration and other confirmations.
                jdbc.queryForObject("select id from identity_registration_gate where id=1 for update",Integer.class);
                String email=(String)token.get("proposed_email");
                if(jdbc.queryForObject("select count(*) from identity_users where normalized_email=?",Integer.class,email)>0) throw tokenInvalid();
                jdbc.update("update identity_users set normalized_email=?,email_verified_at=?,status='ACTIVE' where id=?",email,stamp(now()),id);
                mail.enqueue(id,null,(String)account.get("normalized_email"),"Personal Finance Tracker: email changed",
                    "Your sign-in email has changed and all sessions have been signed out. If you did not request this change, use the service's support channel.",now().plusSeconds(86400));
            }
            invalidateTokens(id);revokeAll(id);audit(id,"TOKEN_"+purpose+"_CONSUMED");
        });
        // A public link may belong to another actor. Clear only the browser state, never act as that actor.
        clearBrowserSession();
    }
    public Profile profile() { return tx.execute(s->profileOf(user(requireUser(),false))); }
    private Profile profileOf(Map<String,Object> account) {
        return new Profile((UUID)account.get("id"),(String)account.get("normalized_email"),(String)account.get("normalized_username"),(String)account.get("display_name"),
            (String)account.get("preferred_timezone"),"INR",instant(account,"adult_attested_at"),((Number)account.get("version")).longValue());
    }
    public Profile updateProfile(UpdateProfile input,String ifMatch) {
        long expected=EntityTags.require(ifMatch);
        if(input.displayName()==null&&input.timezone()==null) throw PlatformException.invalid("INVALID_REQUEST");
        String display=input.displayName()==null?null:displayName(input.displayName());
        if(input.timezone()!=null) try { if(!ZoneId.getAvailableZoneIds().contains(input.timezone())) throw new DateTimeException("Invalid"); }
            catch(DateTimeException ex){throw PlatformException.invalid("INVALID_TIMEZONE");}
        return tx.execute(s->{UUID id=requireUser(); var account=user(id,true);
            if(((Number)account.get("version")).longValue()!=expected) throw new PlatformException(412,"STALE_VERSION","Refresh this profile before saving.");
            jdbc.update("update identity_users set display_name=coalesce(?,display_name),preferred_timezone=coalesce(?,preferred_timezone),version=version+1 where id=?",display,input.timezone(),id);
            audit(id,"PROFILE_UPDATED");return profileOf(user(id,false));});
    }
    private String displayName(String value) {
        String result=value.strip(); if(result.isBlank()||result.codePoints().anyMatch(Character::isISOControl)) throw PlatformException.invalid("INVALID_DISPLAY_NAME"); return result;
    }
    public SessionPage sessions(Integer requested,String cursor) {
        return tx.execute(s->{UUID id=requireUser(); int limit=CursorCodec.limit(requested);
            String scope="sessions:"+id; UUID after=cursor==null?new UUID(0,0):Identifiers.uuid(cursors.getObject().decode(scope,cursor));
            var rows=jdbc.queryForList("select * from session_metadata where user_id=? and public_id>? and absolute_expires_at>? and last_user_activity_at>? order by public_id limit ?",id,after,stamp(now()),stamp(now().minusSeconds(1800)),limit+1);
            String next=rows.size()>limit?cursors.getObject().encode(scope,rows.get(limit-1).get("public_id").toString()):null;
            return new SessionPage(rows.stream().limit(limit).map(row->new SessionItem((UUID)row.get("public_id"),row.get("session_id").equals(request.getSession(false).getId()),instant(row,"authenticated_at"),instant(row,"last_seen_at"),(String)row.get("device_label"),
                instant(row,"absolute_expires_at").isBefore(instant(row,"last_user_activity_at").plusSeconds(1800))?instant(row,"absolute_expires_at"):instant(row,"last_user_activity_at").plusSeconds(1800))).toList(),next);
        });
    }
    public void revoke(UUID publicId) {
        boolean current=Boolean.TRUE.equals(tx.execute(s->{UUID id=requireUser();
            var rows=jdbc.queryForList("select session_id from session_metadata where public_id=? and user_id=?",String.class,publicId,id);
            if(rows.isEmpty()) return false; String secret=rows.getFirst(); revokeSecret(secret);audit(id,"SESSION_REVOKED");return secret.equals(request.getSession(false).getId());}));
        if(current) clearBrowserSession();
    }
    public Revoked revokeOthers() {
        return tx.execute(s->{UUID id=requireRecent();var secrets=jdbc.queryForList("select session_id from session_metadata where user_id=? and session_id<>?",String.class,id,request.getSession(false).getId());
            secrets.forEach(this::revokeSecret);audit(id,"OTHER_SESSIONS_REVOKED");return new Revoked(secrets.size());});
    }
}
