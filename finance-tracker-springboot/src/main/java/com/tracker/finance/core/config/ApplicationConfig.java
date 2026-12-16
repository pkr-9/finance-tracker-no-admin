package com.tracker.finance.core.config;
import com.tracker.finance.modules.identity.infrastructure.IdentityPasswords;
import org.springframework.context.annotation.*;
@Configuration
public class ApplicationConfig {
    @Bean public java.time.Clock clock() { return java.time.Clock.systemUTC(); }
    @Bean public IdentityPasswords passwordEncoder() { return new IdentityPasswords(); }
    // No generated development user, Basic auth, or alternative password authentication path.
    @Bean public org.springframework.security.core.userdetails.UserDetailsService disabledUserDetails() {
        return username -> { throw new org.springframework.security.core.userdetails.UsernameNotFoundException("Use identity sessions"); };
    }
}
