package com.tracker.finance.modules.dataexchange.api;
import com.tracker.finance.shared.errors.ProblemResponses;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;

/** Multipart parsing can fail before the controller is selected. Never echo a cell or filename. */
@RestControllerAdvice @Order(-110)
public class ImportUploadErrors {
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ProblemDetail> multipart(MultipartException failure,HttpServletRequest request){
        boolean oversized=failure instanceof MaxUploadSizeExceededException;
        return ResponseEntity.status(oversized?413:400).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(
            ProblemResponses.create(oversized?413:400,oversized?"UPLOAD_TOO_LARGE":"INVALID_UPLOAD",oversized?"Choose a CSV no larger than 5 MiB.":"The upload could not be read. Choose the file again.",request));
    }
}
