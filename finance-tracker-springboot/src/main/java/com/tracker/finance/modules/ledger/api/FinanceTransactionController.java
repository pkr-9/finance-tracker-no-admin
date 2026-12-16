package com.tracker.finance.modules.ledger.api;
import static com.tracker.finance.modules.ledger.application.TransactionViews.*;
import com.tracker.finance.modules.ledger.application.*;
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
public final class FinanceTransactionController {
    private final FinanceTransactionService service;private final TransactionQueries queries;
    public FinanceTransactionController(FinanceTransactionService service,TransactionQueries queries){this.service=service;this.queries=queries;}
    private ResponseEntity<Detail> detail(Detail d){return ResponseEntity.ok().eTag(EntityTags.of(d.version())).body(d);}
    private ResponseEntity<Detail> created(Detail d){return ResponseEntity.created(URI.create("/api/v1/workspaces/"+d.workspaceId()+"/transactions/"+d.id())).eTag(EntityTags.of(d.version())).body(d);}
    private ResponseEntity<TransferGroup> group(TransferGroup g){return ResponseEntity.ok().eTag(EntityTags.of(g.version())).body(g);}
    @GetMapping("/workspaces/{w}/transactions") @Operation(operationId="TX-LIST")
    public TransactionPage list(@PathVariable UUID w,@RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(required=false) UUID accountId,@RequestParam(required=false) UUID categoryId,@RequestParam(required=false) String type,@RequestParam(required=false) String q,@RequestParam(required=false) String source,@RequestParam(required=false) UUID participantId,@RequestParam(required=false) UUID clientId,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor,@RequestParam(required=false) LedgerReportRead.Measure reportMeasure){return queries.list(w,new TransactionQueries.Filters(from,to,accountId,categoryId,type,q,source,participantId,clientId,limit,cursor,reportMeasure));}
    @GetMapping("/workspaces/{w}/transactions/{id}") @Operation(operationId="TX-GET")
    public ResponseEntity<Detail> get(@PathVariable UUID w,@PathVariable UUID id){return detail(service.get(w,id));}
    @PostMapping("/workspaces/{w}/transactions") @Operation(operationId="TX-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Detail> create(@PathVariable UUID w,@Valid @RequestBody CreateTransaction b,HttpServletRequest request){return created(service.create(w,b,RequestCommand.from(request)));}
    @PatchMapping("/workspaces/{w}/transactions/{id}") @Operation(operationId="TX-UPDATE")
    public ResponseEntity<Detail> update(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateTransaction b,@RequestHeader(value="If-Match",required=false) String etag){return detail(service.update(w,id,b,etag));}
    @GetMapping("/workspaces/{w}/transactions/{id}/history") @Operation(operationId="TX-HISTORY")
    public History history(@PathVariable UUID w,@PathVariable UUID id,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return queries.history(w,id,limit,cursor);}
    @PostMapping("/workspaces/{w}/transactions/{id}/void-preview") @Operation(operationId="TX-VOID-PREVIEW")
    public VoidPreview preview(@PathVariable UUID w,@PathVariable UUID id){return service.preview(w,id);}
    @PostMapping("/workspaces/{w}/transactions/{id}/void") @Operation(operationId="TX-VOID")
    public ResponseEntity<Detail> voidEvent(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Reason b,HttpServletRequest request){return detail(service.voidEvent(w,id,b,RequestCommand.from(request)));}
    @PostMapping("/workspaces/{w}/transactions/{id}/refunds") @Operation(operationId="REFUND-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Detail> refund(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Refund b,HttpServletRequest request){return created(service.refund(w,id,b,RequestCommand.from(request)));}
    @PostMapping("/workspaces/{w}/transfers") @Operation(operationId="TRANSFER-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Detail> transfer(@PathVariable UUID w,@Valid @RequestBody Transfer b,HttpServletRequest request){return created(service.transfer(w,b,RequestCommand.from(request)));}
    @PatchMapping("/workspaces/{w}/transfers/{id}") @Operation(operationId="TRANSFER-UPDATE")
    public ResponseEntity<Detail> updateTransfer(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateTransfer b,@RequestHeader(value="If-Match",required=false) String etag){return detail(service.updateTransfer(w,id,b,etag));}
    @PostMapping("/owned-area-transfers") @Operation(operationId="OWNED-TRANSFER-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<TransferGroup> owned(@Valid @RequestBody OwnedTransfer b,HttpServletRequest request){var g=service.owned(b,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/owned-area-transfers/"+g.id())).eTag(EntityTags.of(g.version())).body(g);}
    @GetMapping("/owned-area-transfers/{id}") @Operation(operationId="OWNED-TRANSFER-GET")
    public ResponseEntity<TransferGroup> ownedGet(@PathVariable UUID id){return group(service.getGroup(id));}
    @PatchMapping("/owned-area-transfers/{id}") @Operation(operationId="OWNED-TRANSFER-UPDATE")
    public ResponseEntity<TransferGroup> ownedUpdate(@PathVariable UUID id,@Valid @RequestBody UpdateOwnedTransfer b,@RequestHeader(value="If-Match",required=false) String etag){return group(service.updateOwned(id,b,etag));}
    @PostMapping("/owned-area-transfers/{id}/void") @Operation(operationId="OWNED-TRANSFER-VOID")
    public ResponseEntity<TransferGroup> ownedVoid(@PathVariable UUID id,@Valid @RequestBody Reason b,HttpServletRequest request){return group(service.voidOwned(id,b,RequestCommand.from(request)));}
    @PostMapping("/workspaces/{w}/accounts/{id}/reconciliation-preview") @Operation(operationId="RECONCILE-PREVIEW")
    public ReconciliationPreview reconciliationPreview(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Statement b){return service.reconciliationPreview(w,id,b);}
    @PostMapping("/workspaces/{w}/accounts/{id}/reconciliations") @Operation(operationId="RECONCILE-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Reconciliation> reconciliation(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Reconcile b,HttpServletRequest request){var result=service.reconcile(w,id,b,RequestCommand.from(request));return ResponseEntity.status(201).eTag(EntityTags.of(result.accountVersion())).body(result);}
}
