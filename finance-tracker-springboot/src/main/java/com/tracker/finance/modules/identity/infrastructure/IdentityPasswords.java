package com.tracker.finance.modules.identity.infrastructure;

import com.tracker.finance.shared.errors.PlatformException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Legacy BCrypt is read-only; all new/updated hashes use Argon2id. No silent truncation. */
public final class IdentityPasswords implements PasswordEncoder {
    private final Argon2PasswordEncoder argon = new Argon2PasswordEncoder(16,32,1,19456,2);
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final PasswordWorkBudget work=new PasswordWorkBudget();
    private final Set<String> blocked;
    private final String dummy;
    public IdentityPasswords() {
        try (var stream=new ClassPathResource("security/common-passwords.txt").getInputStream();
                var upstream=new ClassPathResource("security/seclists-10k.txt").getInputStream()) {
            blocked=Set.copyOf((new String(stream.readAllBytes(),StandardCharsets.UTF_8)+"\n"+new String(upstream.readAllBytes(),StandardCharsets.UTF_8))
                    .lines().filter(s->!s.isBlank()&&!s.startsWith("#")).map(s->s.toLowerCase(Locale.ROOT)).toList());
        } catch(java.io.IOException ex) { throw new IllegalStateException("Password blocklist missing"); }
        dummy=argon.encode(UUID.randomUUID().toString());
    }
    public void validate(String password) {
        int length=password==null?0:password.codePointCount(0,password.length());
        if(length<15 || length>128 || password.indexOf('\0')>=0 || !validUnicode(password) || blocked.contains(password.toLowerCase(Locale.ROOT)))
            throw new PlatformException(400,"PASSWORD_POLICY","Use 15–128 characters and avoid common passwords.");
    }
    private boolean validUnicode(String value) {
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(Character.isHighSurrogate(c)) {if(++i>=value.length()||!Character.isLowSurrogate(value.charAt(i)))return false;}
            else if(Character.isLowSurrogate(c))return false;
        }
        return true;
    }
    @Override public String encode(CharSequence raw) { validate(raw.toString()); return work.perform(()->"{argon2}"+argon.encode(raw)); }
    @Override public boolean matches(CharSequence raw,String encoded) {
        if(raw==null || raw.length()>256) return false;
        return work.perform(()->matchesHash(raw,encoded));
    }
    private boolean matchesHash(CharSequence raw,String encoded) {
        try {
            if(encoded!=null && encoded.matches("\\{argon2}\\$argon2id\\$v=19\\$m=[0-9]+,t=[0-9]+,p=[0-9]+\\$[A-Za-z0-9+/=]+\\$[A-Za-z0-9+/=]+")) return argon.matches(raw,encoded.substring(8));
            String old=encoded==null?"":encoded.startsWith("{bcrypt}")?encoded.substring(8):encoded;
            if(old.matches("\\$2[aby]\\$[0-9]{2}\\$.{53}") && raw.toString().getBytes(StandardCharsets.UTF_8).length<=72) return bcrypt.matches(raw,old);
        } catch(IllegalArgumentException ignored) { /* Unknown/malformed hashes fail closed. */ }
        argon.matches(raw,dummy); return false;
    }
    @Override public boolean upgradeEncoding(String encoded) { return encoded==null || !encoded.startsWith("{argon2}") || argon.upgradeEncoding(encoded.substring(8)); }
    public String upgrade(CharSequence raw) { return work.perform(()->"{argon2}"+argon.encode(raw)); }
}
