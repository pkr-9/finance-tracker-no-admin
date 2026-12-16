package com.tracker.finance.modules.dataexchange.api;

import com.tracker.finance.modules.dataexchange.application.*;
import static com.tracker.finance.modules.dataexchange.application.ImportViews.*;
import com.tracker.finance.modules.dataexchange.application.ImportViews.Mapping;
import com.tracker.finance.modules.dataexchange.domain.CsvMapping.Delimiter;
import com.tracker.finance.shared.errors.*;
import com.tracker.finance.shared.identifiers.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.tracker.finance.modules.platform.application.RateLimiter;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.validation.Valid;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @TargetApi @RequestMapping("/api/v1/workspaces/{w}/imports")
public final class ImportController {
    private final ImportService service;
    private final ObjectProvider<RateLimiter> rates;
    public ImportController(ImportService service,ObjectProvider<RateLimiter> rates){this.service=service;this.rates=rates;}
    private ResponseEntity<View> view(View result,boolean accepted){return ResponseEntity.status(accepted?202:200).eTag(EntityTags.of(result.version())).body(result);}
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @Operation(operationId="IMPORT-CREATE")
    public ResponseEntity<View> upload(@PathVariable UUID w,@RequestParam UUID accountId,@RequestParam(defaultValue="COMMA") Delimiter delimiter,@RequestPart MultipartFile file,@RequestHeader(value="Idempotency-Key",required=false) String command,HttpServletResponse response)throws IOException{
        UUID owner=service.uploadOwner(w,accountId);
        var rate=rates.getObject().acquire("CSV_UPLOAD",owner.toString(),5,java.time.Duration.ofHours(1));
        if(!rate.allowed()){response.setHeader("Retry-After",Long.toString(rate.retryAfterSeconds()));throw new PlatformException(429,"RATE_LIMITED","Wait before uploading another statement.");}
        if(command==null)throw PlatformException.invalid("IDEMPOTENCY_KEY_REQUIRED");
        if(file.getOriginalFilename()==null||!file.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".csv"))throw new PlatformException(415,"UNSUPPORTED_FILE_TYPE","Choose a UTF-8 .csv file.");
        if(file.getSize()>CsvReader.MAX_BYTES)throw new PlatformException(413,"UPLOAD_TOO_LARGE","Choose a CSV no larger than 5 MiB.");
        byte[] bytes;try(var input=file.getInputStream()){bytes=input.readNBytes(CsvReader.MAX_BYTES+1);}
        var result=service.upload(w,accountId,bytes,delimiter,Identifiers.uuid(command));
        return ResponseEntity.accepted().location(URI.create("/api/v1/workspaces/"+w+"/imports/"+result.id())).eTag(EntityTags.of(result.version())).body(result);
    }
    @GetMapping @Operation(operationId="IMPORT-LIST") public Page list(@PathVariable UUID w,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return service.list(w,limit,cursor);}
    @GetMapping("/{id}") @Operation(operationId="IMPORT-GET") public ResponseEntity<View> get(@PathVariable UUID w,@PathVariable UUID id){return view(service.get(w,id),false);}
    @PutMapping("/{id}/mapping") @Operation(operationId="IMPORT-MAPPING") public ResponseEntity<View> mapping(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Mapping body,@RequestHeader(value="If-Match",required=false) String etag){return view(service.mapping(w,id,body,etag),true);}
    @GetMapping("/{id}/rows") @Operation(operationId="IMPORT-ROWS") public Rows rows(@PathVariable UUID w,@PathVariable UUID id,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor,@RequestParam(required=false) String status){return service.rows(w,id,limit,cursor,status);}
    @PatchMapping("/{id}/decisions") @Operation(operationId="IMPORT-DECISIONS") public ResponseEntity<View> decisions(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Decisions body,@RequestHeader(value="If-Match",required=false) String etag){return view(service.decisions(w,id,body,etag),false);}
    @PostMapping("/{id}/commit") @Operation(operationId="IMPORT-COMMIT") public ResponseEntity<View> commit(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Commit body,HttpServletRequest request){return view(service.commit(w,id,body,RequestCommand.from(request)),true);}
    @PostMapping("/{id}/cancellation") @Operation(operationId="IMPORT-CANCEL") public ResponseEntity<View> cancel(@PathVariable UUID w,@PathVariable UUID id,HttpServletRequest request){return view(service.cancel(w,id,RequestCommand.from(request)),false);}
    @PostMapping("/{id}/undo-preview") @Operation(operationId="IMPORT-UNDO-PREVIEW") public UndoPreview preview(@PathVariable UUID w,@PathVariable UUID id,@RequestParam(required=false) Integer limit,@RequestParam(required=false) String cursor){return service.undoPreview(w,id,limit,cursor);}
    @PostMapping("/{id}/undo") @Operation(operationId="IMPORT-UNDO") public ResponseEntity<View> undo(@PathVariable UUID w,@PathVariable UUID id,@Valid @RequestBody Undo body,HttpServletRequest request){return view(service.undo(w,id,body,RequestCommand.from(request)),true);}
}
