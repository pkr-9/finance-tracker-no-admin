package com.tracker.finance.modules.notification.infrastructure;
import com.tracker.finance.modules.notification.application.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
@Repository
public class JdbcDigestStore implements DigestStore {
    private final JdbcTemplate db;
    public JdbcDigestStore(JdbcTemplate db){this.db=db;}
    private Timestamp ts(Instant at){return Timestamp.from(at);}
    public List<UUID> candidates(Instant now){
        return db.queryForList("""
            select p.user_id from notification_preferences p join identity_users u on u.id=p.user_id
            left join notification_digest_clock c on c.user_id=p.user_id
            where p.email_digest and u.status='ACTIVE' and u.email_verified_at is not null and (c.next_check_at is null or c.next_check_at<=?)
            order by c.next_check_at nulls first,p.user_id limit 20
            """,UUID.class,ts(now));
    }
    public Schedule schedule(UUID user,Instant now) {
        db.update("insert into notification_digest_clock(user_id,next_check_at) values(?,?) on conflict(user_id) do nothing",user,ts(now));
        return db.queryForObject("select last_reserved_at from notification_digest_clock where user_id=? for update",(r,n)->new Schedule(r.getTimestamp(1)==null?null:r.getTimestamp(1).toInstant()),user);
    }
    public void checkAt(UUID user,Instant at){db.update("update notification_digest_clock set next_check_at=? where user_id=?",ts(at),user);}
    public List<NoticeStore.Notice> pending(UUID user,Instant now){
        return db.query("""
            select n.* from notifications n where n.recipient_id=? and n.email_eligible and n.read_at is null and n.expires_at>?
            and not exists(select 1 from notification_digest_items d where d.notification_id=n.id)
            order by n.sequence desc limit 100
            """,JdbcNoticeStore::row,user,ts(now));
    }
    public Optional<Digest> find(UUID id){
        return db.query("select id,user_id,security_version,state,expires_at from notification_digests where id=?",
            (r,n)->new Digest(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getLong(3),r.getString(4),r.getTimestamp(5).toInstant()),id).stream().findFirst();
    }
    public void suppressItem(UUID id){db.update("update notifications set email_eligible=false where id=?",id);}
    public List<NoticeStore.Notice> items(UUID id){
        return db.query("select n.* from notification_digest_items d join notifications n on n.id=d.notification_id where d.digest_id=? and n.read_at is null order by n.sequence desc",JdbcNoticeStore::row,id);
    }
    public boolean reserve(UUID id,NoticeStore.Recipient recipient,LocalDate day,String timezone,Instant now,List<UUID> notices){
        int changed=db.update("""
            insert into notification_digests(id,user_id,security_version,local_date,timezone,state,created_at,expires_at)
            values(?,?,?,?,?,'QUEUED',?,?) on conflict(user_id,local_date) do nothing
            """,id,recipient.id(),recipient.securityVersion(),day,timezone,ts(now),ts(now.plus(Duration.ofHours(24))));
        if(changed==0)return false;
        for(UUID notice:notices)db.update("insert into notification_digest_items(digest_id,notification_id) values(?,?)",id,notice);
        db.update("update notification_digest_clock set last_reserved_at=? where user_id=?",ts(now),recipient.id());return true;
    }
    public void attempt(UUID id,int attempt,Instant now){
        db.update("insert into notification_delivery_attempts(digest_id,attempt,state,attempted_at) values(?,?,'STARTED',?) on conflict(digest_id,attempt) do nothing",id,attempt,ts(now));
    }
    public void state(UUID id,String state,int attempt,Instant now,String provider){
        db.update("update notification_digests set state=?,accepted_at=case when ?='ACCEPTED' then ? else accepted_at end,provider_reference=coalesce(?,provider_reference) where id=?",
            state,state,ts(now),provider,id);
        db.update("update notification_delivery_attempts set state=?,completed_at=? where digest_id=? and attempt=?",state,ts(now),id,attempt);
    }
}
