package com.tracker.finance.shared.errors;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(annotations=TargetApi.class)
@Order(-100)
public class ApiExceptionHandler {
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handle(Exception ex,HttpServletRequest request) {
        int status=500; String code="INTERNAL_ERROR",detail="The request could not be completed. Use the request ID when contacting support.";
        if(ex instanceof PlatformException p) { status=p.status(); code=p.code(); detail=p.getMessage(); }
        else if(ex instanceof org.springframework.dao.DataAccessException) { status=503; code="DATABASE_UNAVAILABLE"; detail="The service is temporarily unavailable. Retry with the same command key."; }
        else if(ex instanceof org.springframework.web.bind.MethodArgumentNotValidException || ex instanceof org.springframework.http.converter.HttpMessageNotReadableException
                || ex instanceof org.springframework.web.bind.ServletRequestBindingException || ex instanceof org.springframework.web.method.annotation.MethodArgumentTypeMismatchException) {
            status=400; code="INVALID_REQUEST"; detail="Check the request fields and try again.";
        }
        ProblemDetail body=ProblemResponses.create(status,code,detail,request);
        if(ex instanceof org.springframework.web.bind.MethodArgumentNotValidException validation)
            body.setProperty("errors",validation.getBindingResult().getFieldErrors().stream().map(e->java.util.Map.of("field",e.getField(),"code","INVALID_VALUE")).toList());
        var response=ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON);
        if("AUTHENTICATION_BUSY".equals(code)) response.header("Retry-After","1");
        return response.body(body);
    }
}
