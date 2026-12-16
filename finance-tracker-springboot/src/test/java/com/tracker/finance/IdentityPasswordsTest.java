package com.tracker.finance;
import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import com.tracker.finance.shared.errors.PlatformException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class IdentityPasswordsTest {
    private final IdentityPasswords passwords=new IdentityPasswords();
    @Test void unicodeSpacesLongPasswordsAndUnknownHashesAreHandledWithoutTruncation(){
        String value=" 🔐 personal phrase ".repeat(5);String hash=passwords.encode(value);
        assertThat(passwords.matches(value,hash)).isTrue();assertThat(passwords.matches(value+"!",hash)).isFalse();
        assertThat(passwords.matches(value,"unknown-hash-format")).isFalse();assertThat(passwords.matches(value,null)).isFalse();
        assertThatThrownBy(()->passwords.encode("tiny")).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->passwords.encode("x".repeat(129))).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->passwords.encode("passwordpassword")).isInstanceOf(PlatformException.class);
        assertThat(passwords.upgradeEncoding(hash)).isFalse();
    }
    @Test void unicodeValidationAndLegacyLimitsFailClosed(){
        for(String value:new String[]{"a".repeat(15)+"\u0000","a".repeat(15)+"\uD800","a".repeat(15)+"\uDC00","a".repeat(15)+"\uD800x"})
            assertThatThrownBy(()->passwords.validate(value)).isInstanceOf(PlatformException.class);
        String raw="legacy synthetic password";
        String legacy=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(raw);
        assertThat(passwords.matches(raw,"{bcrypt}"+legacy)).isTrue();
        assertThat(passwords.matches("x".repeat(73),legacy)).isFalse();
        assertThat(passwords.matches(null,legacy)).isFalse();assertThat(passwords.matches("x".repeat(257),legacy)).isFalse();
        assertThat(passwords.matches("wrong","{argon2}malformed")).isFalse();
        assertThat(passwords.upgradeEncoding(null)).isTrue();assertThat(passwords.upgradeEncoding(legacy)).isTrue();
    }
}
