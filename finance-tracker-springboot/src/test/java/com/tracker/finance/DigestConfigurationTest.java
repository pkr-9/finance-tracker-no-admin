package com.tracker.finance;

import com.tracker.finance.modules.notification.application.DigestService;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DigestConfigurationTest {
    DigestService service(String origin,String environment){return new DigestService(null,null,null,null,null,null,Clock.systemUTC(),mock(PlatformTransactionManager.class),new MockEnvironment().withProperty("app.frontend-origin",origin).withProperty("app.platform.environment",environment),new SimpleMeterRegistry());}
    @Test void digestLinksRequireAnOriginAndProductionHttps(){
        for(String bad:List.of("relative","https://user:password@example.invalid","https://example.invalid?token=x","https://example.invalid#token","https://example.invalid/path","ftp://example.invalid","http://example.invalid"))
            assertThatThrownBy(()->service(bad,"prod")).isInstanceOf(IllegalArgumentException.class);
        var valid=service("https://example.invalid/","prod");assertThat(valid.priority()).isEqualTo(100);valid.tick();
        service("http://localhost:4173","test").tick();
    }
}
