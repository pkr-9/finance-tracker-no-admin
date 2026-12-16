package com.tracker.finance.modules.support.api;
import com.tracker.finance.modules.support.application.*;
import com.tracker.finance.shared.errors.TargetApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
@RestController @TargetApi @RequestMapping("/api/v1/support-requests")
public final class SupportController {
    private final SupportService support;
    public SupportController(SupportService support){this.support=support;}
    @PostMapping @SecurityRequirements @Operation(operationId="SUPPORT-CREATE")
    public ResponseEntity<SupportViews.Receipt> create(@Valid @RequestBody SupportViews.Create input,HttpServletRequest request,HttpServletResponse response){
        return ResponseEntity.accepted().body(support.create(input,request,response));
    }
}
