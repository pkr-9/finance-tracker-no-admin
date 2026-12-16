package com.tracker.finance.modules.workspace.infrastructure;

import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Durable encrypted delivery. The job contains only the invitation UUID, never its token or address. */
@Component
public final class InvitationMail implements JobHandler {
    private final JdbcTemplate jdbc;
    private final JobStore jobs;
    private final ObjectProvider<ObjectCipher> ciphers;
    private final ObjectProvider<EmailSender> senders;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;
    public InvitationMail(JdbcTemplate jdbc,JobStore jobs,ObjectProvider<ObjectCipher> ciphers,ObjectProvider<EmailSender> senders,JsonMapper json,Clock clock,PlatformTransactionManager manager) {
        this.jdbc=jdbc;this.jobs=jobs;this.ciphers=ciphers;this.senders=senders;this.json=json;this.clock=clock;tx=new TransactionTemplate(manager);
    }
    public void enqueue(UUID id,String email,String link) {
        CommandExecutor.requireTransaction();
        var cipher=ciphers.getObject();String version=cipher.activeVersion();
        var message=new EmailSender.Message(id,email,"Personal Finance Tracker: household invitation",
            "An adult invited you to share a household. Sign in with this verified email, review what will be shared, and accept only if you want to join. This link expires in seven days.\n\n"+link,true);
        jdbc.update("insert into invitation_mail(id,key_version,envelope) values (?,?,?)",id,version,cipher.encrypt(version,"invitation-mail:"+id,json.writeValueAsBytes(message)));
        jobs.enqueue(type(),weight(),id,id);
    }
    public String type(){return "INVITATION_MAIL";}
    public int priority(){return -100;}
    public JobStore.Weight weight(){return JobStore.Weight.LIGHT;}
    public void handle(UUID reference,JobStore.Lease lease) {
        tx.executeWithoutResult(s->jobs.requireOwned(lease));
        var rows=jdbc.queryForList("select m.*,i.state,i.expires_at,w.status from invitation_mail m join invitations i on i.id=m.id join workspaces w on w.id=i.workspace_id where m.id=?",reference);
        if(rows.isEmpty()||rows.getFirst().get("envelope")==null)return;
        var row=rows.getFirst();
        if(!"PENDING".equals(row.get("state"))||!"ACTIVE".equals(row.get("status"))||!((java.sql.Timestamp)row.get("expires_at")).toInstant().isAfter(clock.instant())) {
            jdbc.update("update invitation_mail set envelope=null where id=?",reference);return;
        }
        byte[] plain=ciphers.getObject().decrypt((String)row.get("key_version"),"invitation-mail:"+reference,(byte[])row.get("envelope"));
        try {
            tx.executeWithoutResult(s->jobs.requireOwned(lease));
            senders.getObject().send(json.readValue(plain,EmailSender.Message.class));
            tx.executeWithoutResult(s->{jobs.requireOwned(lease);jdbc.update("update invitation_mail set envelope=null,sent_at=? where id=?",java.sql.Timestamp.from(clock.instant()),reference);});
        }finally{Arrays.fill(plain,(byte)0);}
    }
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=60000)
    public void cleanup() {
        jdbc.update("update invitation_mail m set envelope=null from invitations i where i.id=m.id and (i.state<>'PENDING' or i.expires_at<=?)",java.sql.Timestamp.from(clock.instant()));
        jdbc.update("update invitations set email_cipher=null where expires_at<?",java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(30))));
    }
}
