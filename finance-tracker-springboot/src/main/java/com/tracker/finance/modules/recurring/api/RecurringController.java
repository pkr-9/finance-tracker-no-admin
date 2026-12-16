package com.tracker.finance.modules.recurring.api;
import com.tracker.finance.modules.recurring.application.*;
import com.tracker.finance.modules.recurring.application.RecurringViews.*;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}")
public final class RecurringController {
    private final RecurringService service;public RecurringController(RecurringService service){this.service=service;}
    @GetMapping("/recurring-rules") @Operation(operationId="RULE-LIST")
    public RulePage list(@PathVariable UUID w,@RequestParam(required=false) RuleState state,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return service.list(w,state,limit,cursor);}
    @PostMapping("/recurring-rules") @Operation(operationId="RULE-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<RuleView> create(@PathVariable UUID w,@Valid @RequestBody CreateRule body,HttpServletRequest request){var v=service.create(w,body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+w+"/recurring-rules/"+v.id())).eTag(EntityTags.of(v.version())).body(v);}
    @GetMapping("/recurring-rules/{id}") @Operation(operationId="RULE-GET")
    public ResponseEntity<RuleView> get(@PathVariable UUID w,@PathVariable UUID id){var v=service.get(w,id);return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
    @PatchMapping("/recurring-rules/{id}") @Operation(operationId="RULE-UPDATE")
    public ResponseEntity<RuleView> update(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateRule body,@RequestHeader(value="If-Match",required=false) String etag){var v=service.update(w,id,body,etag);return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
    @PostMapping("/recurring-rules/{id}/state") @Operation(operationId="RULE-STATE")
    public ResponseEntity<RuleView> state(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody ChangeState body,HttpServletRequest request){var v=service.state(w,id,body,RequestCommand.from(request));return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
    @GetMapping("/occurrences") @Operation(operationId="OCCURRENCE-LIST")
    public OccurrencePage occurrences(@PathVariable UUID w,@RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(required=false) OutcomeState status,@RequestParam(required=false) UUID ruleId,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return service.occurrences(w,from,to,status,ruleId,limit,cursor);}
    @PostMapping("/occurrences/{id}/posting") @Operation(operationId="OCCURRENCE-POST")
    public ResponseEntity<OccurrenceView> post(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody PostOccurrence body,HttpServletRequest request){var v=service.post(w,id,body,RequestCommand.from(request));return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
    @PostMapping("/occurrences/{id}/skip") @Operation(operationId="OCCURRENCE-SKIP")
    public ResponseEntity<OccurrenceView> skip(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody OptionalReason body,HttpServletRequest request){var v=service.skip(w,id,body,RequestCommand.from(request));return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
    @PostMapping("/occurrences/{id}/outcome-reset") @Operation(operationId="OCCURRENCE-RESET")
    public ResponseEntity<OccurrenceView> reset(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody ResetOutcome body,HttpServletRequest request){var v=service.reset(w,id,body,RequestCommand.from(request));return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
}
