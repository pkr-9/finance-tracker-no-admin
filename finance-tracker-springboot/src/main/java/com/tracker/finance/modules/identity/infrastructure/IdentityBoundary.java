package com.tracker.finance.modules.identity.infrastructure;

import com.tracker.finance.modules.identity.application.IdentityService;
import com.tracker.finance.shared.errors.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/** Security-chain filter only (not separately registered in the servlet container). */
public final class IdentityBoundary extends OncePerRequestFilter {
    private final IdentityService identity;
    private final JsonMapper json;
    private final String origin;
    public IdentityBoundary(IdentityService identity,JsonMapper json,String origin) {this.identity=identity;this.json=json;this.origin=origin;}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        if(!request.getRequestURI().startsWith("/api/v1/")) {chain.doFilter(request,response);return;}
        if(!Set.of("GET","HEAD","OPTIONS").contains(request.getMethod())&&!origin.equals(request.getHeader("Origin"))) {
            problem(response,request,403,"ORIGIN_FORBIDDEN","This request origin is not allowed.");return;
        }
        if(request.getHeader("Authorization")!=null) {problem(response,request,401,"AUTHENTICATION_REQUIRED","Sign in using the browser session.");return;}
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth!=null&&auth.isAuthenticated()&&!"anonymousUser".equals(auth.getPrincipal())) {
            try {identity.validateSession();identity.limitAuthenticated(response);}
            catch(PlatformException ex) {
                if(ex.status()!=401) {problem(response,request,ex.status(),ex.code(),ex.getMessage());return;}
                var session=request.getSession(false);if(session!=null) session.invalidate();SecurityContextHolder.clearContext();
            } catch(org.springframework.dao.DataAccessException ex) {problem(response,request,503,"DATABASE_UNAVAILABLE","The service is temporarily unavailable.");return;}
        }
        chain.doFilter(request,response);
    }
    private void problem(HttpServletResponse response,HttpServletRequest request,int status,String code,String message) throws IOException {
        response.setStatus(status);response.setContentType("application/problem+json");response.getWriter().write(json.writeValueAsString(ProblemResponses.create(status,code,message,request)));
    }
}
