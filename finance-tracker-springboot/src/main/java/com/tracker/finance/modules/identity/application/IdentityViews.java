package com.tracker.finance.modules.identity.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.validation.constraints.*;

public final class IdentityViews {
    private IdentityViews() {}
    public record Register(@NotBlank @Email @Size(max=254) String email,
            @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9._-]{2,63}") @NotNull String username,
            @NotBlank @Size(max=100) String displayName, @NotNull @Size(max=256) String password,
            @AssertTrue @NotNull Boolean adultAttested, @NotBlank @Size(max=64) String acceptedTermsVersion,
            @NotBlank @Size(max=64) String acceptedPrivacyVersion) {
        @Override public String toString() { return "Register[redacted]"; }
    }
    public record Login(@NotBlank @Size(max=254) String identifier, @NotNull @Size(max=256) String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record EmailRequest(@NotBlank @Email @Size(max=254) String email) {}
    public record Password(@NotNull @Size(max=256) String password) { @Override public String toString() { return "Password[redacted]"; } }
    public record NewPassword(@NotNull @Size(max=256) String newPassword) { @Override public String toString() { return "NewPassword[redacted]"; } }
    public record Token(@NotBlank @Size(max=128) String token) { @Override public String toString() { return "Token[redacted]"; } }
    public record Reset(@NotBlank @Size(max=128) String token,@NotNull @Size(max=256) String newPassword) { @Override public String toString() { return "Reset[redacted]"; } }
    public record NewEmail(@NotBlank @Email @Size(max=254) String newEmail) {}
    public record UpdateProfile(@Size(min=1,max=100) String displayName,@Size(min=1,max=64) String timezone) {}
    public record UserView(UUID id,String displayName,boolean emailVerified) {}
    public record SessionView(UserView user,Instant authenticatedAt,Instant idleExpiresAt,Instant absoluteExpiresAt,Instant reauthenticatedUntil) {}
    public record Profile(UUID id,String email,String username,String displayName,String timezone,String currency,Instant adultAttestedAt,long version) {}
    public record SessionItem(UUID id,boolean current,Instant createdAt,Instant lastSeenAt,String deviceLabel,Instant expiresAt) {}
    public record SessionPage(List<SessionItem> items,String nextCursor) {}
    public record Acknowledgment(String message) {}
    public record CsrfView(String token,String headerName) { @Override public String toString() { return "CsrfView[redacted]"; } }
    public record Reauthentication(Instant reauthenticatedUntil) {}
    public record Revoked(int revokedCount) {}
}
