package com.tracker.finance.modules.identity.api;

import static com.tracker.finance.modules.identity.application.IdentityViews.*;
import com.tracker.finance.modules.identity.application.IdentityService;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.EntityTags;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1")
public final class IdentityController {
    private final IdentityService identity;
    public IdentityController(IdentityService identity) { this.identity=identity; }
    @GetMapping("/auth/csrf") @Operation(operationId="AUTH-CSRF") @SecurityRequirements
    public CsrfView csrf(CsrfToken token) { return new CsrfView(token.getToken(),token.getHeaderName()); }
    @PostMapping("/auth/register") @Operation(operationId="AUTH-REGISTER") @SecurityRequirements
    public ResponseEntity<Acknowledgment> register(@Valid @RequestBody Register body,HttpServletResponse response) {
        identity.register(body,response);return ResponseEntity.accepted().body(identity.acknowledge());
    }
    @PostMapping("/auth/login") @Operation(operationId="AUTH-LOGIN") @SecurityRequirements
    public SessionView login(@Valid @RequestBody Login body,HttpServletResponse response) {return identity.login(body,response);}
    @GetMapping("/auth/session") @Operation(operationId="AUTH-ME") public SessionView session() {return identity.session();}
    @PostMapping("/auth/logout") @Operation(operationId="AUTH-LOGOUT") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void logout() {identity.logout();}
    @PostMapping("/auth/password-recovery") @Operation(operationId="AUTH-RECOVER") @SecurityRequirements
    public ResponseEntity<Acknowledgment> recover(@Valid @RequestBody EmailRequest body,HttpServletResponse response) {
        identity.requestToken(body,"RESET",response);return ResponseEntity.accepted().body(identity.acknowledge());
    }
    @PostMapping("/auth/email-verification/resend") @Operation(operationId="AUTH-RESEND") @SecurityRequirements
    public ResponseEntity<Acknowledgment> resend(@Valid @RequestBody EmailRequest body,HttpServletResponse response) {
        identity.requestToken(body,"VERIFY",response);return ResponseEntity.accepted().body(identity.acknowledge());
    }
    @PostMapping("/auth/password-reset") @Operation(operationId="AUTH-RESET") @SecurityRequirements @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody Reset body,HttpServletResponse response) {identity.consumeToken(body.token(),"RESET",body.newPassword(),response);}
    @PostMapping("/auth/email-verification") @Operation(operationId="AUTH-VERIFY") @SecurityRequirements @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void verify(@Valid @RequestBody Token body,HttpServletResponse response) {identity.consumeToken(body.token(),"VERIFY",null,response);}
    @PostMapping("/auth/email-change/confirm") @Operation(operationId="AUTH-EMAIL-CONFIRM") @SecurityRequirements @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void confirm(@Valid @RequestBody Token body,HttpServletResponse response) {identity.consumeToken(body.token(),"EMAIL",null,response);}
    @PostMapping("/auth/reauthentication") @Operation(operationId="AUTH-REAUTH")
    public Reauthentication reauthenticate(@Valid @RequestBody Password body,HttpServletResponse response) {return identity.reauthenticate(body,response);}
    @GetMapping("/auth/sessions") @Operation(operationId="AUTH-SESSIONS")
    public SessionPage sessions(@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor) {return identity.sessions(limit,cursor);}
    @DeleteMapping("/auth/sessions/{sessionId}") @Operation(operationId="AUTH-REVOKE") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID sessionId) {identity.revoke(sessionId);}
    @PostMapping("/auth/sessions/revoke-others") @Operation(operationId="AUTH-REVOKE-OTHERS")
    public Revoked revokeOthers() {return identity.revokeOthers();}
    @PostMapping("/auth/password-change") @Operation(operationId="AUTH-PASSWORD") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void password(@Valid @RequestBody NewPassword body) {identity.passwordChange(body);}
    @PostMapping("/auth/email-change") @Operation(operationId="AUTH-EMAIL-START")
    public ResponseEntity<Acknowledgment> email(@Valid @RequestBody NewEmail body,HttpServletResponse response) {identity.emailChange(body,response);return ResponseEntity.accepted().body(identity.acknowledge());}
    @GetMapping("/profile") @Operation(operationId="PROFILE-GET")
    public ResponseEntity<Profile> profile() {var result=identity.profile();return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);}
    @PatchMapping("/profile") @Operation(operationId="PROFILE-UPDATE")
    public ResponseEntity<Profile> profile(@Valid @RequestBody UpdateProfile body,@RequestHeader(value="If-Match",required=false) String version) {
        var result=identity.updateProfile(body,version);return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);
    }
}
