package com.tracker.finance.modules.budget.api;
import com.tracker.finance.modules.budget.application.*;
import com.tracker.finance.modules.budget.application.BudgetViews.*;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}/budgets")
public final class MonthlyBudgetController {
    private final MonthlyBudgetService service;public MonthlyBudgetController(MonthlyBudgetService service){this.service=service;}
    @GetMapping @Operation(operationId="BUDGET-LIST") public List<Progress> list(@PathVariable UUID w,@RequestParam String month){return service.list(w,month);}
    @PostMapping @Operation(operationId="BUDGET-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Progress> create(@PathVariable UUID w,@Valid @RequestBody CreateBudget body,HttpServletRequest request){var v=service.create(w,body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+w+"/budgets?month="+v.month())).eTag(EntityTags.of(v.version())).body(v);}
    @PatchMapping("/{id}") @Operation(operationId="BUDGET-UPDATE")
    public ResponseEntity<Progress> update(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateBudget body,@RequestHeader(value="If-Match",required=false) String etag){var v=service.update(w,id,body,etag);return ResponseEntity.ok().eTag(EntityTags.of(v.version())).body(v);}
    @DeleteMapping("/{id}") @Operation(operationId="BUDGET-DELETE")
    public ResponseEntity<Void> delete(@PathVariable UUID w,@PathVariable UUID id,@RequestHeader(value="If-Match",required=false) String etag){service.delete(w,id,etag);return ResponseEntity.noContent().build();}
}
