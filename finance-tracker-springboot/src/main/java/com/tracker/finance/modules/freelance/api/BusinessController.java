package com.tracker.finance.modules.freelance.api;

import static com.tracker.finance.modules.freelance.application.BusinessViews.*;
import com.tracker.finance.modules.freelance.application.*;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@TargetApi
@RequestMapping("/api/v1/workspaces/{w}")
public final class BusinessController {
    private final BusinessService business;
    private final TaxService tax;
    public BusinessController(BusinessService business,TaxService tax){this.business=business;this.tax=tax;}
    private static <T> ResponseEntity<T> result(T data,long version){return ResponseEntity.ok().eTag(EntityTags.of(version)).body(data);}
    @GetMapping("/transactions/{id}/business-classification") @Operation(operationId="BUSINESS-GET")
    public ResponseEntity<Classification> classification(@PathVariable UUID w,@PathVariable UUID id){
        var c=business.classification(w,id);return result(c,c.version());
    }
    @PatchMapping("/transactions/{id}/business-classification") @Operation(operationId="BUSINESS-CLASSIFY")
    public ResponseEntity<Classification> classify(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody ClassificationInput in,
        @RequestHeader(value="If-Match",required=false) String tag){var c=business.classify(w,id,in,tag);return result(c,c.version());}
    @GetMapping("/reimbursement-claims") @Operation(operationId="CLAIM-LIST")
    public Claims claims(@PathVariable UUID w,@RequestParam(required=false) UUID clientId,@RequestParam(required=false) String status,
        @RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return business.claims(w,clientId,status,limit,cursor);}
    @PostMapping("/reimbursement-claims") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="CLAIM-CREATE")
    public Claim claim(@PathVariable UUID w,@Valid @RequestBody ClaimInput in,HttpServletRequest req){return business.createClaim(w,in,RequestCommand.from(req));}
    @PatchMapping("/reimbursement-claims/{id}") @Operation(operationId="CLAIM-UPDATE")
    public ResponseEntity<Claim> claimEdit(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody ClaimEdit in,
        @RequestHeader(value="If-Match",required=false) String tag){var c=business.editClaim(w,id,in,tag);return result(c,c.version());}
    @GetMapping("/equipment") @Operation(operationId="EQUIPMENT-LIST")
    public EquipmentPage equipment(@PathVariable UUID w,@RequestParam(defaultValue="false") boolean includeDisposed,
        @RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return business.equipment(w,includeDisposed,limit,cursor);}
    @PostMapping("/equipment") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="EQUIPMENT-CREATE")
    public Equipment createEquipment(@PathVariable UUID w,@Valid @RequestBody EquipmentInput in,HttpServletRequest req){return business.createEquipment(w,in,RequestCommand.from(req));}
    @PatchMapping("/equipment/{id}") @Operation(operationId="EQUIPMENT-UPDATE")
    public ResponseEntity<Equipment> equipmentEdit(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody EquipmentEdit in,
        @RequestHeader(value="If-Match",required=false) String tag){var e=business.editEquipment(w,id,in,tag);return result(e,e.version());}
    @GetMapping("/tax-plans/{year}") @Operation(operationId="TAX-GET")
    public ResponseEntity<TaxPlan> plan(@PathVariable UUID w,@PathVariable int year){var p=tax.get(w,year);return p.version()==null?ResponseEntity.ok(p):result(p,p.version());}
    @PutMapping("/tax-plans/{year}") @Operation(operationId="TAX-SAVE")
    public ResponseEntity<TaxPlan> save(@PathVariable UUID w,@PathVariable int year,@Valid @RequestBody TaxEstimate in,
        @RequestHeader(value="If-Match",required=false) String tag,@RequestHeader(value="If-None-Match",required=false) String none){var p=tax.save(w,year,in,tag,none);return result(p,p.version());}
    @PostMapping("/tax-plans/{year}/payments") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="TAX-PAYMENT")
    public TaxPayment payment(@PathVariable UUID w,@PathVariable int year,@Valid @RequestBody TaxPaymentInput in,HttpServletRequest req){return tax.payment(w,year,in,RequestCommand.from(req));}
    @PostMapping("/tax-plans/{year}/payments/{id}/unlink") @Operation(operationId="TAX-PAYMENT-UNLINK")
    public TaxPlan unlink(@PathVariable UUID w,@PathVariable int year,@PathVariable UUID id,@Valid @RequestBody FreelanceViews.InvoiceReason in,HttpServletRequest req){
        return tax.unlink(w,year,id,in.reason(),RequestCommand.from(req));
    }
    @PostMapping("/tax-plans/{year}/planned-payments") @ResponseStatus(HttpStatus.CREATED) @Operation(operationId="TAX-PLAN-DATE")
    public TaxDate date(@PathVariable UUID w,@PathVariable int year,@Valid @RequestBody TaxDateInput in,HttpServletRequest req){return tax.addDate(w,year,in,RequestCommand.from(req));}
    @PatchMapping("/tax-plans/{year}/planned-payments/{id}") @Operation(operationId="TAX-PLAN-UPDATE")
    public ResponseEntity<TaxDate> editDate(@PathVariable UUID w,@PathVariable int year,@PathVariable UUID id,@Valid @RequestBody TaxDateEdit in,
        @RequestHeader(value="If-Match",required=false) String tag){var d=tax.editDate(w,year,id,in,tag);return result(d,d.version());}
    @DeleteMapping("/tax-plans/{year}/planned-payments/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(operationId="TAX-PLAN-DELETE")
    public void deleteDate(@PathVariable UUID w,@PathVariable int year,@PathVariable UUID id,@RequestHeader(value="If-Match",required=false) String tag){tax.deleteDate(w,year,id,tag);}
    @GetMapping("/business-history/{id}") @Operation(operationId="BUSINESS-HISTORY")
    public BusinessHistory history(@PathVariable UUID w,@PathVariable UUID id,@RequestParam(required=false) Long beforeVersion,@RequestParam(required=false) Integer limit){
        return business.history(w,id,beforeVersion,limit);
    }
    @GetMapping("/reports/freelance") @Operation(operationId="FREELANCE-REPORT")
    public BusinessReport report(@PathVariable UUID w,@RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(required=false) UUID clientId){
        return business.report(w,from,to,clientId);
    }
}
