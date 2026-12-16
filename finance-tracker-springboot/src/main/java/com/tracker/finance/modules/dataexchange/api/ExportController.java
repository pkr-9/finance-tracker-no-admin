package com.tracker.finance.modules.dataexchange.api;

import com.tracker.finance.modules.dataexchange.application.ExportService;
import com.tracker.finance.modules.dataexchange.application.ExportViews.*;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.RequestCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1")
public final class ExportController {
    private final ExportService service;
    public ExportController(ExportService service){this.service=service;}
    private ResponseEntity<View> accepted(View value){return ResponseEntity.accepted().location(URI.create("/api/v1/exports/"+value.id())).body(value);}
    @PostMapping("/workspaces/{w}/exports") @Operation(operationId="EXPORT-CREATE")
    public ResponseEntity<View> create(@PathVariable UUID w,@Valid @RequestBody Create input,HttpServletRequest request){return accepted(service.create(w,input,RequestCommand.from(request)));}
    @PostMapping("/account-exports") @Operation(operationId="EXPORT-ACCOUNT")
    public ResponseEntity<View> account(@Valid @RequestBody Account input,HttpServletRequest request){return accepted(service.account(input,RequestCommand.from(request)));}
    @GetMapping("/exports/{id}") @Operation(operationId="EXPORT-GET")
    public View get(@PathVariable UUID id){return service.get(id);}
    @GetMapping("/exports/{id}/download") @Operation(operationId="EXPORT-DOWNLOAD")
    @ApiResponse(responseCode="200",description="Authorized binary attachment",content={
        @Content(mediaType="text/csv",schema=@Schema(type="string",format="binary")),
        @Content(mediaType="application/zip",schema=@Schema(type="string",format="binary"))})
    public ResponseEntity<byte[]> download(@PathVariable UUID id){var file=service.download(id);return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
        .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.filename()).build().toString())
        .header(HttpHeaders.CACHE_CONTROL,"no-store").header("X-Content-Type-Options","nosniff").contentLength(file.bytes().length).body(file.bytes());}
}
