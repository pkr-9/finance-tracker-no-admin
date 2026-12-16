package com.tracker.finance.modules.household.api;
import static com.tracker.finance.modules.household.application.HouseholdViews.*;
import com.tracker.finance.modules.household.application.*;
import com.tracker.finance.modules.ledger.application.TransactionViews.Detail;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}/household")
public final class HouseholdController {
    private final HouseholdService service;private final PrivateFundingService funding;
    public HouseholdController(HouseholdService service,PrivateFundingService funding) { this.service=service;this.funding=funding; }
    private ResponseEntity<Detail> created(Detail d) { return ResponseEntity.created(URI.create("/api/v1/workspaces/"+d.workspaceId()+"/transactions/"+d.id())).eTag(EntityTags.of(d.version())).body(d); }
    @PostMapping("/split-preview") @Operation(operationId="HOUSE-SPLIT-PREVIEW")
    public Preview preview(@PathVariable UUID w,@RequestParam(required=false) UUID eventId,@Valid @RequestBody SharedExpenseInput body) { return service.preview(w,body,eventId); }
    @PostMapping("/expenses") @Operation(operationId="HOUSE-EXPENSE-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Detail> create(@PathVariable UUID w,@Valid @RequestBody SharedExpenseInput body,HttpServletRequest r) { return created(service.create(w,body,RequestCommand.from(r))); }
    @PatchMapping("/expenses/{id}") @Operation(operationId="HOUSE-EXPENSE-UPDATE")
    public ResponseEntity<Detail> update(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody SharedExpenseInput body,@RequestHeader(value="If-Match",required=false) String etag) { var d=service.update(w,id,body,etag);return ResponseEntity.ok().eTag(EntityTags.of(d.version())).body(d); }
    @GetMapping("/balances") @Operation(operationId="HOUSE-BALANCES")
    public Balances balances(@PathVariable UUID w) { return service.balances(w); }
    @GetMapping("/events/{id}/my-funding") @Operation(operationId="HOUSE-FUNDING-GET")
    public MyFunding funding(@PathVariable UUID w,@PathVariable UUID id) { return funding.get(w,id); }
    @PostMapping("/events/{id}/my-funding") @Operation(operationId="HOUSE-FUNDING-LINK") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<FundingLink> link(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody LinkFunding body,HttpServletRequest r) { var link=funding.link(w,id,body,RequestCommand.from(r));return ResponseEntity.status(201).eTag(EntityTags.of(link.version())).body(link); }
    @DeleteMapping("/events/{id}/my-funding/{linkId}") @Operation(operationId="HOUSE-FUNDING-UNLINK") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(@PathVariable UUID w,@PathVariable UUID id,@PathVariable UUID linkId,@RequestHeader(value="If-Match",required=false) String etag) { funding.unlink(w,id,linkId,etag); }
    @PostMapping("/contributions") @Operation(operationId="HOUSE-CONTRIBUTION") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Detail> contribution(@PathVariable UUID w,@Valid @RequestBody Contribution body,HttpServletRequest r) { return created(service.contribute(w,body,RequestCommand.from(r))); }
    @PostMapping("/allowances") @Operation(operationId="HOUSE-ALLOWANCE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Detail> allowance(@PathVariable UUID w,@Valid @RequestBody Allowance body,HttpServletRequest r) { return created(service.allowance(w,body,RequestCommand.from(r))); }
}
