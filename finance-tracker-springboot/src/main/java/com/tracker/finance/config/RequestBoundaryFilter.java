package com.tracker.finance.config;
import com.tracker.finance.shared.identifiers.Identifiers;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component @Order(Ordered.HIGHEST_PRECEDENCE+10)
public final class RequestBoundaryFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        UUID id;
        try { id=Identifiers.uuid(request.getHeader("X-Request-ID")); }
        catch (RuntimeException ex) { id=UUID.randomUUID(); }
        request.setAttribute("requestId",id.toString()); response.setHeader("X-Request-ID",id.toString());
        if(request.getRequestURI().startsWith("/api/")) response.setHeader("Cache-Control","no-store");
        try (MDC.MDCCloseable ignored=MDC.putCloseable("requestId",id.toString())) {
            if(request.getRequestURI().startsWith("/api/v1/") && request.getContentType()!=null && request.getContentType().toLowerCase(java.util.Locale.ROOT).contains("json")) {
                byte[] body=request.getInputStream().readNBytes(524289);
                if(body.length>524288) {
                    response.setStatus(413); response.setContentType("application/problem+json");
                    response.getWriter().write("{\"type\":\"urn:finance-tracker:problem:body-too-large\",\"title\":\"Content Too Large\",\"status\":413,\"code\":\"BODY_TOO_LARGE\",\"requestId\":\""+id+"\"}"); return;
                }
                chain.doFilter(new HttpServletRequestWrapper(request) {
                    @Override public ServletInputStream getInputStream() {
                        ByteArrayInputStream bytes=new ByteArrayInputStream(body);
                        return new ServletInputStream() {
                            public int read() { return bytes.read(); }
                            public boolean isFinished() { return bytes.available()==0; }
                            public boolean isReady() { return true; }
                            public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException("Synchronous JSON requests only"); }
                        };
                    }
                    @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),java.nio.charset.StandardCharsets.UTF_8)); }
                },response);
            } else chain.doFilter(request,response);
        }
    }
}
