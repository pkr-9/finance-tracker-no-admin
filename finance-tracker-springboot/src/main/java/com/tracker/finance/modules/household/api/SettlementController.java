package com.tracker.finance.modules.household.api;

import static com.tracker.finance.modules.household.application.SettlementViews.*;
import com.tracker.finance.modules.household.application.*;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}")
public final class SettlementController {
    private static final String BASE="/household/settlements";
    private final SettlementService service;
    private final HouseholdHistoryService history;
    public SettlementController(SettlementService service,HouseholdHistoryService history) { this.service=service; this.history=history; }
    private ResponseEntity<Detail> detail(Detail d,int status) {
        return ResponseEntity.status(status).eTag(EntityTags.of(d.settlement().version())).body(d);
    }
    private ResponseEntity<Reversal> reversal(Reversal r,int status) {
        return ResponseEntity.status(status).eTag(EntityTags.of(r.version())).body(r);
    }
    @GetMapping(BASE) @Operation(operationId="SETTLEMENT-LIST")
    public SettlementPage list(@PathVariable UUID w,@RequestParam(required=false) State status,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor) {
        return service.list(w,status,limit,cursor);
    }
    @GetMapping(BASE+"/{id}") @Operation(operationId="SETTLEMENT-GET")
    public ResponseEntity<Detail> get(@PathVariable UUID w,@PathVariable UUID id) { return detail(service.detail(w,id),200); }
    @PostMapping(BASE) @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="SETTLEMENT-CREATE")
    public ResponseEntity<Detail> propose(@PathVariable UUID w,@Valid @RequestBody Proposal body,HttpServletRequest r) {
        return detail(service.propose(w,body,RequestCommand.from(r)),201);
    }
    @PostMapping(BASE+"/{id}/confirmation") @Operation(operationId="SETTLEMENT-CONFIRM")
    public ResponseEntity<Detail> confirm(@PathVariable UUID w,@PathVariable UUID id,HttpServletRequest r) {
        return detail(service.decide(w,id,SettlementService.Action.CONFIRM,null,RequestCommand.from(r)),200);
    }
    @PostMapping(BASE+"/{id}/dispute") @Operation(operationId="SETTLEMENT-DISPUTE")
    public ResponseEntity<Detail> dispute(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Reason body,HttpServletRequest r) {
        return detail(service.decide(w,id,SettlementService.Action.DISPUTE,body.reason(),RequestCommand.from(r)),200);
    }
    @PostMapping(BASE+"/{id}/cancellation") @Operation(operationId="SETTLEMENT-CANCEL")
    public ResponseEntity<Detail> cancel(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Reason body,HttpServletRequest r) {
        return detail(service.decide(w,id,SettlementService.Action.CANCEL,body.reason(),RequestCommand.from(r)),200);
    }
    @PostMapping(BASE+"/{id}/reversal-requests") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="SETTLEMENT-REVERSE")
    public ResponseEntity<Reversal> request(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Reason body,HttpServletRequest r) {
        return reversal(service.requestReversal(w,id,body,RequestCommand.from(r)),201);
    }
    @PostMapping("/household/settlement-reversals/{id}/decision") @Operation(operationId="SETTLEMENT-REVERSE-DECIDE")
    public ResponseEntity<Reversal> decide(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody ReversalDecision body,HttpServletRequest r) {
        return reversal(service.decideReversal(w,id,body,RequestCommand.from(r)),200);
    }
    @GetMapping("/history") @Operation(operationId="HISTORY-LIST")
    public HistoryPage history(@PathVariable UUID w,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor) {
        return history.history(w,limit,cursor);
    }
    @GetMapping("/my-departure-statement") @Operation(operationId="MEMBER-STATEMENT")
    public Statement statement(@PathVariable UUID w,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor) {
        return history.statement(w,limit,cursor);
    }
}
