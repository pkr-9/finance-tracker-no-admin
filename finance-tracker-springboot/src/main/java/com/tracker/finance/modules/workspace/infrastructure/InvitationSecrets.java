package com.tracker.finance.modules.workspace.infrastructure;

import com.tracker.finance.config.SecretFiles;
import com.tracker.finance.modules.platform.infrastructure.ObjectCipher;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public final class InvitationSecrets {
    private final ObjectProvider<ObjectCipher> ciphers;
    private final Environment environment;
    private final SecureRandom random=new SecureRandom();
    public InvitationSecrets(ObjectProvider<ObjectCipher> ciphers,Environment environment) {this.ciphers=ciphers;this.environment=environment;}
    public String token() {byte[] bytes=new byte[32];random.nextBytes(bytes);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
    public String tokenDigest(String token) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException ex) {throw new IllegalStateException(ex);}
    }
    public String emailDigest(String email) {
        try {var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(SecretFiles.key(environment.getRequiredProperty("app.hmac-key-file")),"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("workspace-invitation\n"+email).getBytes(StandardCharsets.UTF_8)));}
        catch(GeneralSecurityException ex){throw new IllegalStateException(ex);}
    }
    public String version(){return ciphers.getObject().activeVersion();}
    public byte[] encrypt(String version,UUID id,String text) {return ciphers.getObject().encrypt(version,"invitation-contact:"+id,text.getBytes(StandardCharsets.UTF_8));}
    public String email(String version,UUID id,byte[] cipher) {
        if(cipher==null)return null;
        byte[] plain=ciphers.getObject().decrypt(version,"invitation-contact:"+id,cipher);
        try{return new String(plain,StandardCharsets.UTF_8);}finally{Arrays.fill(plain,(byte)0);}
    }
}
