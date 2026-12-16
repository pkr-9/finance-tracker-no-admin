package com.tracker.finance;
import com.tracker.finance.modules.identity.domain.SessionPolicy;
import com.tracker.finance.shared.errors.PlatformException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class IdentityPolicyTest {
    private final Instant now=Instant.parse("2026-11-03T00:00:00Z");
    @Test void revocationAbsoluteAndIdleBoundariesEachIndependentlyDenyAccess(){
        SessionPolicy.requireLive(2,2,now.plusSeconds(1),now.minusSeconds(1799),now);
        assertThatThrownBy(()->SessionPolicy.requireLive(2,1,now.plusSeconds(1),now,now)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->SessionPolicy.requireLive(2,2,now,now,now)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->SessionPolicy.requireLive(2,2,now.plusSeconds(86400),now.minusSeconds(1800),now)).isInstanceOf(PlatformException.class);
    }
    @Test void sensitiveActionsNeedVerifiedIdentityOrFreshSessionProofAsSpecified(){
        SessionPolicy.requireVerified(true);assertThatThrownBy(()->SessionPolicy.requireVerified(false)).isInstanceOf(PlatformException.class);
        SessionPolicy.requireRecent(now.minusSeconds(299),now);
        assertThatThrownBy(()->SessionPolicy.requireRecent(null,now)).isInstanceOf(PlatformException.class);
        assertThatThrownBy(()->SessionPolicy.requireRecent(now.minusSeconds(300),now)).isInstanceOf(PlatformException.class);
    }
}
