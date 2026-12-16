package com.tracker.finance;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Optional integration-test observer. Never packaged with the app. Observe the
 * caller before a change of membership/identity and the final MVC status after it.
 * No request paths, identifiers, headers, field values or response bodies are saved.
 */
@Component
@ConditionalOnProperty(name = "finance.observe-api", havingValue = "true")
final class OperationObserver implements WebMvcConfigurer, HandlerInterceptor {
    private static final String ATTRIBUTE = OperationObserver.class.getName();
    private final JdbcTemplate db;

    OperationObserver(JdbcTemplate db) { this.db = db; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/**");
    }

    private String scope(HttpServletRequest request) {
        var actor = SecurityContextHolder.getContext().getAuthentication();
        if (actor == null || actor instanceof AnonymousAuthenticationToken) return "ANONYMOUS";
        UUID user;
        try {
            user = UUID.fromString(actor.getName());
        } catch (IllegalArgumentException ex) {
            return "TEST_PRINCIPAL";
        }
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        UUID workspace = null;
        if (variables instanceof Map<?, ?> params && params.get("w") instanceof String id) {
            try {
                workspace = UUID.fromString(id);
            } catch (IllegalArgumentException ex) {
                return "INVALID_SCOPE";
            }
        }
        return db.query("""
            select case when u.status <> 'ACTIVE' or u.email_verified_at is null then 'UNVERIFIED'
                        when ?::uuid is null then 'SIGNED_IN'
                        when m.role is null then 'NONMEMBER'
                        when m.status <> 'ACTIVE' then 'FORMER'
                        else m.role end
            from identity_users u left join memberships m on m.user_id=u.id and m.workspace_id=?
            where u.id=?
            """, (rs, index) -> rs.getString(1), workspace, workspace, user)
            .stream().findFirst().orElse("MISSING_USER");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            Operation operation = method.getMethodAnnotation(Operation.class);
            if (operation != null && operation.operationId().matches("[A-Z][A-Z0-9-]+")) {
                request.setAttribute(ATTRIBUTE, operation.operationId() + "," + scope(request));
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception exception) throws IOException {
        if (request.getAttribute(ATTRIBUTE) instanceof String prefix) {
            synchronized (OperationObserver.class) {
                Files.writeString(Path.of("target", "m21-observed.csv"), prefix + "," + response.getStatus() + "\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        }
    }
}
