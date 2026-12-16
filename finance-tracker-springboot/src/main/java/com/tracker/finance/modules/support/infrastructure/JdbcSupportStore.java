package com.tracker.finance.modules.support.infrastructure;
import com.tracker.finance.modules.support.application.*;
import com.tracker.finance.shared.errors.PlatformException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
@Repository
public class JdbcSupportStore implements SupportStore {
    public record Payload(String message,String contactEmail) {}
    private final JdbcTemplate db;private final SupportCipher keys;private final JsonMapper json;
    public JdbcSupportStore(JdbcTemplate db,SupportCipher keys,JsonMapper json){this.db=db;this.keys=keys;this.json=json;}
    public void create(UUID id,UUID user,SupportViews.Create input,Instant now){
        // A shared advisory lock bounds the open queue across application instances.
        db.execute("select pg_advisory_xact_lock(1702001)");
        if(db.queryForObject("select count(*) from support_requests where state<>'RESOLVED'",Integer.class)>=500)
            throw PlatformException.unavailable("SUPPORT_QUEUE_FULL");
        String email=input.contactEmail();
        if(email==null||email.isBlank())email=user==null?null:db.queryForObject("select normalized_email from identity_users where id=?",String.class,user);
        else email=email.strip().toLowerCase(Locale.ROOT);
        var cipher=keys.cipher();String version=cipher.activeVersion();
        byte[] plain=json.writeValueAsBytes(new Payload(input.message().strip(),email));
        try{
            byte[] encrypted=cipher.encrypt(version,"support:"+id,plain);
            db.update("insert into support_requests(id,requester_id,category,request_id,key_version,envelope,created_at,expires_at) values(?,?,?,?,?,?,?,?)",
                id,user,input.category().name(),input.requestId(),version,encrypted,Timestamp.from(now),Timestamp.from(now.plus(Duration.ofDays(90))));
        }finally{Arrays.fill(plain,(byte)0);}
    }
    public List<Archive> archive(UUID user){
        var rows=db.queryForList("select * from support_requests where requester_id=? order by created_at,id limit 2001",user);
        if(rows.size()>2000)throw new PlatformException(413,"EXPORT_TOO_LARGE","This archive exceeds the support history limit.");
        var result=new ArrayList<Archive>();
        for(var row:rows){
            UUID id=(UUID)row.get("id");byte[] plain=keys.cipher().decrypt((String)row.get("key_version"),"support:"+id,(byte[])row.get("envelope"));
            try{var payload=json.readValue(plain,Payload.class);result.add(new Archive(id,(String)row.get("category"),payload.message(),payload.contactEmail(),
                (UUID)row.get("request_id"),(String)row.get("state"),time(row,"created_at"),time(row,"acknowledged_at"),time(row,"resolved_at")));
            }finally{Arrays.fill(plain,(byte)0);}
        }return List.copyOf(result);
    }
    private Instant time(Map<String,Object> row,String key){return row.get(key)==null?null:((Timestamp)row.get(key)).toInstant();}
}
