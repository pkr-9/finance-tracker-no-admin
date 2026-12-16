package com.tracker.finance.modules.workspace.api;

import static com.tracker.finance.modules.workspace.application.WorkspaceViews.*;
import com.tracker.finance.modules.workspace.application.WorkspaceService;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1")
public final class WorkspaceController {
    private final WorkspaceService service;
    public WorkspaceController(WorkspaceService service){this.service=service;}
    @GetMapping("/workspaces") @Operation(operationId="WS-LIST")
    public WorkspacePage list(){return service.list();}
    @PostMapping("/workspaces") @Operation(operationId="WS-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Workspace> create(@Valid @RequestBody CreateWorkspace body,HttpServletRequest request){
        var result=service.create(body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+result.id())).eTag(EntityTags.of(result.version())).body(result);
    }
    @GetMapping("/workspaces/{w}") @Operation(operationId="WS-GET")
    public ResponseEntity<Workspace> get(@PathVariable UUID w){var result=service.get(w);return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);}
    @PatchMapping("/workspaces/{w}") @Operation(operationId="WS-UPDATE")
    public ResponseEntity<Workspace> update(@PathVariable UUID w,@Valid @RequestBody UpdateWorkspace body,@RequestHeader(value="If-Match",required=false) String etag){
        var result=service.update(w,body,etag);return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);
    }

    @PostMapping("/workspaces/{w}/members/{userId}/removal") @Operation(operationId="MEMBER-REMOVE") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID w,@PathVariable UUID userId,@Valid @RequestBody ExitMembership body,HttpServletRequest r) {
        service.exit(w,userId,body.reason(),RequestCommand.from(r));
    }
    @PostMapping("/workspaces/{w}/departure") @Operation(operationId="MEMBER-LEAVE") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable UUID w,@Valid @RequestBody(required=false) ExitMembership body,HttpServletRequest r) {
        service.exit(w,null,body==null?null:body.reason(),RequestCommand.from(r));
    }
    @GetMapping("/workspaces/{w}/members") @Operation(operationId="MEMBER-LIST")
    public Members members(@PathVariable UUID w){return service.members(w);}
    @PostMapping("/workspaces/{w}/invitations") @Operation(operationId="INVITE-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Invitation> invite(@PathVariable UUID w,@Valid @RequestBody InviteEmail body,HttpServletRequest request){
        var result=service.createInvite(w,body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+w+"/invitations/"+result.id())).eTag(EntityTags.of(result.version())).body(result);
    }
    @GetMapping("/workspaces/{w}/invitations") @Operation(operationId="INVITE-LIST")
    public InvitationPage invitations(@PathVariable UUID w,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return service.invitations(w,limit,cursor);}
    @DeleteMapping("/workspaces/{w}/invitations/{id}") @Operation(operationId="INVITE-REVOKE") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID w,@PathVariable UUID id,@RequestHeader(value="If-Match",required=false) String etag){service.revokeInvite(w,id,etag);}
    @PostMapping("/invitations/resolve") @Operation(operationId="INVITE-RESOLVE")
    public InvitationPreview resolve(@Valid @RequestBody ResolveInvitation body){return service.resolve(body);}
    @PostMapping("/invitations/acceptance") @Operation(operationId="INVITE-ACCEPT")
    public Workspace accept(@Valid @RequestBody AcceptInvitation body,HttpServletRequest request){return service.accept(body,RequestCommand.from(request));}
    @PostMapping("/workspaces/{w}/ownership-transfer") @Operation(operationId="OWNER-TRANSFER")
    public ResponseEntity<Workspace> transfer(@PathVariable UUID w,@Valid @RequestBody TransferOwner body,HttpServletRequest request){
        var result=service.transfer(w,body,RequestCommand.from(request));return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);
    }
    @PostMapping("/workspaces/{w}/dependents") @Operation(operationId="DEPENDENT-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Participant> dependent(@PathVariable UUID w,@Valid @RequestBody CreateDependent body,HttpServletRequest request){
        var result=service.createDependent(w,body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+w+"/dependents/"+result.id())).eTag(EntityTags.of(result.version())).body(result);
    }
    @PatchMapping("/workspaces/{w}/dependents/{id}") @Operation(operationId="DEPENDENT-UPDATE")
    public ResponseEntity<Participant> dependent(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateDependent body,@RequestHeader(value="If-Match",required=false) String etag){
        var result=service.updateDependent(w,id,body,etag);return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);
    }
    @DeleteMapping("/workspaces/{w}/dependents/{id}") @Operation(operationId="DEPENDENT-ARCHIVE") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable UUID w,@PathVariable UUID id,@RequestHeader(value="If-Match",required=false) String etag){service.archiveDependent(w,id,etag);}
}
