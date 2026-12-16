package com.tracker.finance.modules.support.infrastructure;

import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import com.tracker.finance.config.SecretFiles;
import com.tracker.finance.modules.support.domain.SupportAcknowledgment;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

/** Explicit local operator CLI, never an HTTP endpoint. Use a dedicated restricted database login. */
public final class SupportOperator {
    private SupportOperator(){}
    public static void main(String[] args){
        try {
            var env=System.getenv();String url=databaseUrl(env);String user=required(env,"SUPPORT_DB_USER");
            String password=SecretFiles.read(required(env,"SUPPORT_DB_PASSWORD_FILE"));ObjectCipher keys=null;
            if(args.length>0&&args[0].equals("show")){
                var properties=SecretFiles.properties(required(env,"SUPPORT_KEY_FILE"));var ring=new HashMap<String,byte[]>();
                for(String key:properties.stringPropertyNames())if(!key.equals("active"))ring.put(key,Base64.getDecoder().decode(properties.getProperty(key)));
                keys=new ObjectCipher(properties.getProperty("active"),ring);
            }
            try(var db=DriverManager.getConnection(url,user,password)){execute(db,keys,args,System.out);}
        }catch(Exception ex){System.err.println("Support operation failed. Check the command, restricted login and local secret files. No secret details were logged.");System.exit(2);}
    }
    public static String databaseUrl(Map<String,String> env){
        String url=required(env,"SUPPORT_DATABASE_URL");
        if(!url.startsWith("jdbc:postgresql://")||url.matches("(?i).*([?&])(password|user)=.*"))throw new IllegalArgumentException("Invalid database URL");
        var uri=URI.create(url.substring(5));
        boolean local=Set.of("localhost","127.0.0.1","[::1]").contains(String.valueOf(uri.getHost()));
        boolean localAllowed=local&&"1".equals(env.get("SUPPORT_ALLOW_LOCAL"));
        if(uri.getQuery()!=null&&Arrays.stream(uri.getQuery().split("&")).anyMatch(p->!Set.of("sslmode","sslrootcert","connectTimeout","socketTimeout").contains(p.split("=",2)[0])))throw new IllegalArgumentException("Unsupported database option");
        if(uri.getUserInfo()!=null||uri.getFragment()!=null||uri.getHost()==null
            ||(!localAllowed&&!com.tracker.finance.config.EnvironmentSafety.verifiedDatabase(url)))
            throw new IllegalArgumentException("TLS verification or explicit loopback access required");
        return url;
    }
    private static String required(Map<String,String> env,String key){String value=env.get(key);if(value==null||value.isBlank())throw new IllegalArgumentException("Missing setting");return value;}
    public static void execute(Connection db,ObjectCipher keys,String[] args,PrintStream out)throws SQLException{
        if(args.length==1&&args[0].equals("list")){
            try(var statement=db.prepareStatement("select id,category,state,created_at from support_operator_queue where state<>'RESOLVED' order by created_at,id limit 20");var rows=statement.executeQuery()){
                while(rows.next())out.println(rows.getObject(1)+"\t"+rows.getString(2)+"\t"+rows.getString(3)+"\t"+rows.getTimestamp(4).toInstant()+"\tacknowledge by "+SupportAcknowledgment.target(rows.getTimestamp(4).toInstant()));
            }return;
        }
        if(args.length!=2||!Set.of("show","ack","resolve").contains(args[0]))throw new IllegalArgumentException("Use list, show ID, ack ID or resolve ID");
        UUID id=UUID.fromString(args[1]);db.setAutoCommit(false);
        try{
            if(args[0].equals("show")){
                if(keys==null)throw new IllegalArgumentException("Support keys required");
                byte[] plain;
                try(var statement=db.prepareStatement("select key_version,envelope from support_operator_queue where id=?")){
                    statement.setObject(1,id);try(var rows=statement.executeQuery()){if(!rows.next())throw new IllegalArgumentException("Request unavailable");plain=keys.decrypt(rows.getString(1),"support:"+id,rows.getBytes(2));}
                }
                try {
                    try(var audit=db.prepareStatement("insert into support_operator_audit(request_id,action) values(?,'VIEWED')")){audit.setObject(1,id);audit.executeUpdate();}
                    db.commit();out.println(new String(plain,StandardCharsets.UTF_8));
                }finally{Arrays.fill(plain,(byte)0);}
            }else{
                try(var statement=db.prepareStatement("update support_requests set state=? where id=? and state in ('OPEN','ACKNOWLEDGED') and expires_at>current_timestamp")){
                    statement.setString(1,args[0].equals("ack")?"ACKNOWLEDGED":"RESOLVED");statement.setObject(2,id);
                    if(statement.executeUpdate()!=1)throw new IllegalArgumentException("Request unavailable");
                }db.commit();out.println("Recorded "+args[0]+" for "+id);
            }
        }catch(RuntimeException|SQLException ex){db.rollback();throw ex;}finally{db.setAutoCommit(true);}
    }
}
