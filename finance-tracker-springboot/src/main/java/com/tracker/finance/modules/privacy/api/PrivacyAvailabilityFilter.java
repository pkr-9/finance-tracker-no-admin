package com.tracker.finance.modules.privacy.api;
import com.tracker.finance.modules.privacy.application.PrivacyFence;
import jakarta.servlet.*;import jakarta.servlet.http.*;import java.io.IOException;
import org.springframework.core.annotation.Order;import org.springframework.stereotype.Component;import org.springframework.web.filter.OncePerRequestFilter;
@Component @Order(-250) public final class PrivacyAvailabilityFilter extends OncePerRequestFilter {
 private final PrivacyFence fence;public PrivacyAvailabilityFilter(PrivacyFence fence){this.fence=fence;}
 protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
  if(!fence.ready()&&request.getRequestURI().startsWith("/api/")){response.setStatus(503);response.setHeader("Retry-After","60");response.setHeader("Cache-Control","no-store");response.setContentType("application/json");response.getWriter().write("{\"code\":\"RESTORE_RECONCILIATION_REQUIRED\",\"message\":\"The service is completing privacy recovery. Try again later.\"}");return;}chain.doFilter(request,response);
 }
}
