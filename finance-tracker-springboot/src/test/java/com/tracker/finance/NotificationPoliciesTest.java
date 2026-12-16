package com.tracker.finance;

import com.tracker.finance.modules.notification.domain.*;
import com.tracker.finance.modules.support.domain.SupportAcknowledgment;
import com.tracker.finance.modules.support.infrastructure.SupportOperator;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class NotificationPoliciesTest {
    @Test void digestHasOneSlotDuringDstGapAndOverlapAndRequires24Hours(){
        var gap=new NotificationSettings(true,true,"02:30","America/New_York");
        assertThat(DigestSchedule.slot(LocalDate.of(2026,3,8),gap)).isEqualTo(Instant.parse("2026-03-08T07:30:00Z"));
        var overlap=new NotificationSettings(true,true,"01:30","America/New_York");
        assertThat(DigestSchedule.slot(LocalDate.of(2026,11,1),overlap)).isEqualTo(Instant.parse("2026-11-01T05:30:00Z"));
        Instant last=Instant.parse("2026-03-07T07:30:00Z");
        assertThat(DigestSchedule.eligible(last,null)).isTrue();assertThat(DigestSchedule.eligible(last.plusSeconds(86399),last)).isFalse();
        assertThat(DigestSchedule.eligible(last.plusSeconds(86400),last)).isTrue();assertThat(DigestSchedule.eligible(last.minusSeconds(1),last)).isFalse();
    }
    @Test void acknowledgmentSkipsWeekendsInPublishedTimezone(){
        assertThat(SupportAcknowledgment.target(Instant.parse("2026-12-04T10:00:00Z"))).isEqualTo(Instant.parse("2026-12-08T10:00:00Z"));
        assertThat(SupportAcknowledgment.target(Instant.parse("2026-12-05T10:00:00Z"))).isEqualTo(Instant.parse("2026-12-08T10:00:00Z"));
        assertThat(SupportAcknowledgment.target(Instant.parse("2026-12-02T20:00:00Z"))).isEqualTo(Instant.parse("2026-12-06T20:00:00Z"));
    }
    @Test void operatorRejectsUrlCredentialsAndRequiresVerifiedTlsExceptExplicitLoopback(){
        String safe="jdbc:postgresql://db.example.invalid/finance?sslmode=verify-full";
        assertThat(SupportOperator.databaseUrl(Map.of("SUPPORT_DATABASE_URL",safe))).isEqualTo(safe);
        String loopback="jdbc:postgresql://127.0.0.1:5432/test";
        assertThat(SupportOperator.databaseUrl(Map.of("SUPPORT_DATABASE_URL",loopback,"SUPPORT_ALLOW_LOCAL","1"))).isEqualTo(loopback);
        for(String bad:List.of(loopback,"jdbc:postgresql://db.example.invalid/test?sslmode=require","jdbc:postgresql://user:secret@db.invalid/test?sslmode=verify-full",safe+"&password=secret",safe+"&USER=secret","postgresql://db.invalid/test",safe+"#fragment"))
            assertThatThrownBy(()->SupportOperator.databaseUrl(Map.of("SUPPORT_DATABASE_URL",bad))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->SupportOperator.databaseUrl(Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
