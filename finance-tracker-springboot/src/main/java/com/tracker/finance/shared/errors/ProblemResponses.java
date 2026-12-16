package com.tracker.finance.shared.errors;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ProblemDetail;
public final class ProblemResponses {
    private ProblemResponses() {}
    public static ProblemDetail create(int status,String code,String detail,HttpServletRequest request) {
        ProblemDetail body=ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatusCode.valueOf(status),detail);
        body.setType(java.net.URI.create("urn:finance-tracker:problem:"+code.toLowerCase(java.util.Locale.ROOT).replace('_','-')));
        body.setProperty("code",code); body.setProperty("requestId",request.getAttribute("requestId"));
        // Do not include untrusted URLs, query strings, rejected values or exception messages.
        return body;
    }
}
