package com.tracker.finance.modules.freelance.api;

import static com.tracker.finance.modules.freelance.application.FreelanceViews.*;
import com.tracker.finance.modules.freelance.application.*;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.time.FinancialDates;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}")
public final class FreelanceController {
    private final InvoiceService invoices;
    private final ReceiptService receipts;
    public FreelanceController(InvoiceService invoices,ReceiptService receipts){this.invoices=invoices;this.receipts=receipts;}
    private static <T> ResponseEntity<T> result(T body,long version,int status){
        return ResponseEntity.status(status).eTag(EntityTags.of(version)).body(body);
    }
    @GetMapping("/clients") @Operation(operationId="CLIENT-LIST")
    public ClientPage clients(@PathVariable UUID w,@RequestParam(defaultValue="false") boolean includeArchived,@RequestParam(required=false) String q,
                              @RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){
        return invoices.clients(w,q,includeArchived,limit,cursor);
    }
    @PostMapping("/clients") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="CLIENT-CREATE")
    public ResponseEntity<Client> client(@PathVariable UUID w,@Valid @RequestBody ClientInput body,HttpServletRequest request){
        var c=invoices.createClient(w,body,RequestCommand.from(request));return result(c,c.version(),201);
    }
    @PatchMapping("/clients/{id}") @Operation(operationId="CLIENT-UPDATE")
    public ResponseEntity<Client> editClient(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody ClientEdit body,
            @RequestHeader(value="If-Match",required=false) String etag){
        var c=invoices.editClient(w,id,body,etag);return result(c,c.version(),200);
    }
    @GetMapping("/invoices") @Operation(operationId="INVOICE-LIST")
    public InvoicePage list(@PathVariable UUID w,@RequestParam(required=false) UUID clientId,@RequestParam(required=false) Status status,
            @RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(defaultValue="false") boolean overdue,
            @RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){
        return invoices.invoices(w,new FreelanceStore.InvoiceFilter(clientId,status,from==null?null:FinancialDates.day(from),
            to==null?null:FinancialDates.day(to),overdue),limit,cursor);
    }
    @PostMapping("/invoices") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="INVOICE-CREATE")
    public ResponseEntity<Invoice> create(@PathVariable UUID w,@Valid @RequestBody InvoiceInput body,HttpServletRequest request){
        var i=invoices.create(w,body,RequestCommand.from(request));return result(i,i.version(),201);
    }
    @GetMapping("/invoices/{id}") @Operation(operationId="INVOICE-GET")
    public ResponseEntity<InvoiceDetail> invoice(@PathVariable UUID w,@PathVariable UUID id,@RequestParam(required=false) Long beforeChange,
            @RequestParam(required=false) String paymentCursor,@RequestParam(required=false) Integer limit){
        var d=invoices.detail(w,id,beforeChange,paymentCursor,limit);return result(d,d.invoice().version(),200);
    }
    @PatchMapping("/invoices/{id}") @Operation(operationId="INVOICE-UPDATE")
    public ResponseEntity<Invoice> edit(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody InvoiceEdit body,
            @RequestHeader(value="If-Match",required=false) String etag){
        var i=invoices.edit(w,id,body,etag);return result(i,i.version(),200);
    }
    @PostMapping("/invoices/{id}/adjustments") @Operation(operationId="INVOICE-ADJUST")
    public ResponseEntity<Invoice> adjust(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody InvoiceAdjustment body,HttpServletRequest request){
        var i=invoices.adjust(w,id,body,RequestCommand.from(request));return result(i,i.version(),200);
    }
    @PostMapping("/invoices/{id}/void") @Operation(operationId="INVOICE-VOID")
    public ResponseEntity<Invoice> voidInvoice(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody InvoiceReason body,HttpServletRequest request){
        var i=invoices.voidInvoice(w,id,body,RequestCommand.from(request));return result(i,i.version(),200);
    }
    @GetMapping("/receipts") @Operation(operationId="RECEIPT-LIST")
    public ReceiptPage receiptList(@PathVariable UUID w,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){
        return receipts.list(w,limit,cursor);
    }
    @GetMapping("/receipts/{eventId}") @Operation(operationId="RECEIPT-GET")
    public ResponseEntity<ReceiptDetail> receipt(@PathVariable UUID w,@PathVariable UUID eventId,@RequestParam(required=false) Long beforeRevision,
                                                @RequestParam(required=false) Integer limit){
        var d=receipts.detail(w,eventId,beforeRevision,limit);return result(d,d.receipt().version(),200);
    }
    @PostMapping("/receipts") @Operation(operationId="RECEIPT-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ReceiptDetail> newReceipt(@PathVariable UUID w,@Valid @RequestBody ReceiptInput body,HttpServletRequest request){
        var d=receipts.create(w,body,RequestCommand.from(request));return result(d,d.receipt().version(),201);
    }
    @PostMapping("/receipts/{eventId}/allocations") @Operation(operationId="RECEIPT-ALLOCATE")
    public ResponseEntity<ReceiptDetail> allocate(@PathVariable UUID w,@PathVariable UUID eventId,@Valid @RequestBody AllocationEdit body,HttpServletRequest request){
        var d=receipts.replace(w,eventId,body,RequestCommand.from(request));return result(d,d.receipt().version(),200);
    }
}
