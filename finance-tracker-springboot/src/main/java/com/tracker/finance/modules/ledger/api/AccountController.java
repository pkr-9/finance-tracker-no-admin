package com.tracker.finance.modules.ledger.api;
import static com.tracker.finance.modules.ledger.application.AccountViews.*;
import com.tracker.finance.modules.ledger.application.AccountService;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}")
public final class AccountController {
    private final AccountService service;
    public AccountController(AccountService service){this.service=service;}
    private ResponseEntity<Account> account(Account value){return ResponseEntity.ok().eTag(EntityTags.of(value.version())).body(value);}
    @GetMapping("/accounts") @Operation(operationId="ACCOUNT-LIST")
    public List<Account> list(@PathVariable UUID w,@RequestParam(defaultValue="false") boolean includeArchived){return service.list(w,includeArchived);}
    @PostMapping("/accounts") @Operation(operationId="ACCOUNT-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Account> create(@PathVariable UUID w,@Valid @RequestBody CreateAccount body,HttpServletRequest request){var result=service.create(w,body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+w+"/accounts/"+result.id())).eTag(EntityTags.of(result.version())).body(result);}
    @GetMapping("/accounts/{id}") @Operation(operationId="ACCOUNT-GET")
    public ResponseEntity<Account> get(@PathVariable UUID w,@PathVariable UUID id){return account(service.get(w,id));}
    @PatchMapping("/accounts/{id}") @Operation(operationId="ACCOUNT-UPDATE")
    public ResponseEntity<Account> update(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateAccount body,@RequestHeader(value="If-Match",required=false) String etag){return account(service.update(w,id,body,etag));}
    @PostMapping("/accounts/{id}/opening-correction") @Operation(operationId="ACCOUNT-OPENING")
    public ResponseEntity<OpeningCorrection> opening(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody CorrectOpening body,HttpServletRequest request){var result=service.correct(w,id,body,RequestCommand.from(request));return ResponseEntity.ok().eTag(EntityTags.of(result.account().version())).body(result);}
    @GetMapping("/categories") @Operation(operationId="CATEGORY-LIST")
    public List<Category> categories(@PathVariable UUID w,@RequestParam(defaultValue="false") boolean includeArchived){return service.categories(w,includeArchived);}
    @PostMapping("/categories") @Operation(operationId="CATEGORY-CREATE") @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Category> category(@PathVariable UUID w,@Valid @RequestBody CreateCategory body,HttpServletRequest request){var result=service.createCategory(w,body,RequestCommand.from(request));return ResponseEntity.created(URI.create("/api/v1/workspaces/"+w+"/categories#"+result.id())).eTag(EntityTags.of(result.version())).body(result);}
    @PatchMapping("/categories/{id}") @Operation(operationId="CATEGORY-UPDATE")
    public ResponseEntity<Category> updateCategory(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody UpdateCategory body,@RequestHeader(value="If-Match",required=false) String etag){var result=service.updateCategory(w,id,body,etag);return ResponseEntity.ok().eTag(EntityTags.of(result.version())).body(result);}
}
