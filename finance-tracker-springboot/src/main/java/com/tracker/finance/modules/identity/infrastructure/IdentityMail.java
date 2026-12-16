package com.tracker.finance.modules.identity.infrastructure;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Enqueue in the identity transaction. Provider I/O happens only after commit through M02 jobs. */
@Component
public final class IdentityMail implements JobHandler {
    private final JdbcTemplate jdbc;
    private final JobStore jobs;
    private final ObjectProvider<ObjectCipher> ciphers;
    private final ObjectProvider<EmailSender> senders;
    private final JsonMapper json;
    private final Clock clock;
    private final org.springframework.transaction.support.TransactionTemplate tx;
    public IdentityMail(JdbcTemplate jdbc,JobStore jobs,ObjectProvider<ObjectCipher> ciphers,ObjectProvider<EmailSender> senders,JsonMapper json,Clock clock,org.springframework.transaction.PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.jobs=jobs;this.ciphers=ciphers;this.senders=senders;this.json=json;this.clock=clock;
        tx=new org.springframework.transaction.support.TransactionTemplate(manager);
    }
    public UUID enqueue(UUID user,UUID token,String email,String subject,String body,Instant expires) {
        UUID id=UUID.randomUUID(); var cipher=ciphers.getObject(); String version=cipher.activeVersion();
        var message=new EmailSender.Message(id,email,subject,body,true);
        byte[] envelope=cipher.encrypt(version,"identity-mail:"+id,json.writeValueAsBytes(message));
        jdbc.update("insert into identity_mail(id,user_id,token_id,key_version,envelope,expires_at) values (?,?,?,?,?,?)",id,user,token,version,envelope,java.sql.Timestamp.from(expires));
        jobs.enqueue(type(),weight(),id,id);return id;
    }
    public String type() { return "IDENTITY_MAIL"; }
    public int priority() { return -100; }
    public JobStore.Weight weight() { return JobStore.Weight.LIGHT; }
    public void handle(UUID reference,JobStore.Lease lease) {
        tx.executeWithoutResult(s->jobs.requireOwned(lease));
        var rows=jdbc.queryForList("""
            select m.*, t.purpose, t.consumed_at, t.expires_at as token_expires, u.status from identity_mail m
            join identity_users u on u.id=m.user_id left join identity_tokens t on t.id=m.token_id where m.id=?
            """,reference);
        if(rows.isEmpty()) return;
        var row=rows.getFirst();
        if(row.get("envelope")==null) return;
        if(row.get("closure_id")!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from workspace_closures c join memberships m on m.workspace_id=c.workspace_id where c.id=? and c.state in ('NOTICE','REQUESTED') and m.user_id=? and m.status='ACTIVE')",Boolean.class,row.get("closure_id"),row.get("user_id")))){jdbc.update("update identity_mail set envelope=null where id=?",reference);return;}
        if(!((java.sql.Timestamp)row.get("expires_at")).toInstant().isAfter(clock.instant())
                || "DELETING".equals(row.get("status")) || row.get("consumed_at")!=null
                || row.get("token_expires")!=null&&!((java.sql.Timestamp)row.get("token_expires")).toInstant().isAfter(clock.instant())) {
            jdbc.update("update identity_mail set envelope=null where id=?",reference); return;
        }
        byte[] plain=ciphers.getObject().decrypt((String)row.get("key_version"),"identity-mail:"+reference,(byte[])row.get("envelope"));
        try {
            var message=json.readValue(plain,EmailSender.Message.class);
            tx.executeWithoutResult(s->jobs.requireOwned(lease));
            var sender=senders.getObject();
            if ("RESET".equals(row.get("purpose"))) sender.sendRecovery(message);
            else sender.send(message);
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);jdbc.update("update identity_mail set envelope=null,sent_at=? where id=?",java.sql.Timestamp.from(clock.instant()),reference);});
        } finally { Arrays.fill(plain,(byte)0); }
    }
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=60000)
    public void cleanup() {
        jdbc.update("update identity_mail set envelope=null where expires_at<=? and envelope is not null",java.sql.Timestamp.from(clock.instant()));
        jdbc.update("delete from session_metadata where absolute_expires_at<=? or last_user_activity_at<=?",java.sql.Timestamp.from(clock.instant()),java.sql.Timestamp.from(clock.instant().minusSeconds(1800)));
        jdbc.update("delete from identity_login_attempts where expires_at<=?",java.sql.Timestamp.from(clock.instant()));
        // Service delivery metadata is bounded to 30 days; token cleanup is coordinated by M18.
        jdbc.update("delete from identity_mail where created_at<?",java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(30))));
        // Expired/consumed token deletion, including mail foreign keys, is coordinated by privacy maintenance.
    }
}
