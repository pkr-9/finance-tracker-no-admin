package com.tracker.finance.core.config;

import com.tracker.finance.modules.identity.application.IdentityService;
import com.tracker.finance.modules.identity.infrastructure.IdentityBoundary;
import com.tracker.finance.shared.errors.ProblemResponses;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession;
import org.springframework.session.web.http.*;
import tools.jackson.databind.json.JsonMapper;

@Configuration @EnableWebSecurity @EnableJdbcHttpSession(maxInactiveIntervalInSeconds=1800)
public class SecurityConfig {
    @Bean CookieSerializer cookieSerializer(Environment env) {
        var cookie=new DefaultCookieSerializer();
        boolean secure="prod".equals(env.getProperty("app.platform.environment"))||env.getProperty("app.session.secure-cookie",Boolean.class,false);
        cookie.setCookieName(secure?"__Host-PFT_SESSION":"PFT_LOCAL_SESSION");
        cookie.setUseSecureCookie(secure);cookie.setUseHttpOnlyCookie(true);cookie.setCookiePath("/");cookie.setSameSite("Lax");
        return cookie;
    }
    @Bean SecurityFilterChain securityFilterChain(HttpSecurity http,IdentityService identity,JsonMapper json,Environment env) throws Exception {
        http.cors(cors->{})
            .csrf(csrf->{})
            .requestCache(cache->cache.disable())
            .formLogin(form->form.disable()).httpBasic(basic->basic.disable()).logout(logout->logout.disable())
            .securityContext(context->context.requireExplicitSave(true))
            .authorizeHttpRequests(auth->auth
                .requestMatchers(org.springframework.http.HttpMethod.OPTIONS,"/**").permitAll()
                .requestMatchers(request->{
                    var managementPort=env.getProperty("management.server.port",Integer.class);
                    return managementPort!=null&&managementPort>=0
                        &&request.getLocalPort()==env.getProperty("local.management.port",Integer.class,managementPort)
                        &&request.getRequestURI().startsWith("/actuator/");
                }).permitAll()
                .requestMatchers("/api/v1/service-info","/api/v1/auth/csrf","/api/v1/auth/register","/api/v1/auth/login",
                    "/api/v1/auth/password-recovery","/api/v1/auth/password-reset","/api/v1/auth/email-verification",
                    "/api/v1/auth/email-verification/resend","/api/v1/auth/email-change/confirm","/api/v1/support-requests", "/api/v1/account-deletion-status").permitAll()
                .requestMatchers("/api/v1/auth/**","/api/v1/profile").authenticated()
                .requestMatchers("/api/v1/**").access((authentication,context)-> {
                    try {identity.requireVerified();return new org.springframework.security.authorization.AuthorizationDecision(true);}
                    catch(com.tracker.finance.shared.errors.PlatformException ex){return new org.springframework.security.authorization.AuthorizationDecision(false);}
                })
                .requestMatchers("/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").access((authentication,context)->
                    new org.springframework.security.authorization.AuthorizationDecision(!"prod".equals(env.getProperty("app.platform.environment"))))
                .anyRequest().denyAll())
            .exceptionHandling(errors->errors
                .authenticationEntryPoint((request,response,ex)->{
                    response.setStatus(401);response.setContentType("application/problem+json");
                    response.getWriter().write(json.writeValueAsString(ProblemResponses.create(401,"AUTHENTICATION_REQUIRED","Sign in to continue.",request)));
                })
                .accessDeniedHandler((request,response,ex)->{
                    response.setStatus(403);response.setContentType("application/problem+json");
                    response.getWriter().write(json.writeValueAsString(ProblemResponses.create(403,ex instanceof CsrfException?"CSRF_INVALID":"ACTION_FORBIDDEN",
                        ex instanceof CsrfException?"Refresh the security token and try again.":"This action is unavailable.",request)));
                }))
            .addFilterBefore(new IdentityBoundary(identity,json,env.getRequiredProperty("app.cors.allowed-origins")),AuthorizationFilter.class);
        return http.build();
    }
}
