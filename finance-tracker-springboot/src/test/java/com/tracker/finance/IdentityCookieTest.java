package com.tracker.finance;
import com.tracker.finance.core.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.*;
import org.springframework.session.web.http.CookieSerializer;
import static org.assertj.core.api.Assertions.*;
class IdentityCookieTest {
    @Test void productionCookieHasHostPrefixSecureHttpOnlyAndNoDomain() {
        var method=org.springframework.util.ReflectionUtils.findMethod(SecurityConfig.class,"cookieSerializer",org.springframework.core.env.Environment.class);
        org.springframework.util.ReflectionUtils.makeAccessible(method);
        for(var environment:java.util.List.of(new MockEnvironment().withProperty("app.platform.environment","prod"),new MockEnvironment().withProperty("app.platform.environment","local").withProperty("app.session.secure-cookie","true"))){
        var serializer=(CookieSerializer)org.springframework.util.ReflectionUtils.invokeMethod(method,new SecurityConfig(),environment);
        var response=new MockHttpServletResponse();serializer.writeCookieValue(new CookieSerializer.CookieValue(new MockHttpServletRequest(),response,"synthetic-opaque-id"));
        assertThat(response.getHeader("Set-Cookie")).startsWith("__Host-PFT_SESSION=").contains("Secure","HttpOnly","SameSite=Lax","Path=/").doesNotContain("Domain=");
        }
    }
}
