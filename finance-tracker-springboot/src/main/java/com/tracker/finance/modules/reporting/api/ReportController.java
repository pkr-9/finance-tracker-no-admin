package com.tracker.finance.modules.reporting.api;
import com.tracker.finance.modules.reporting.application.ReportService;
import com.tracker.finance.modules.reporting.application.ReportViews.*;
import com.tracker.finance.modules.ledger.application.LedgerReportRead.Bucket;
import com.tracker.finance.shared.errors.TargetApi;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController @TargetApi @RequestMapping("/api/v1")
public final class ReportController {
    private final ReportService service;
    public ReportController(ReportService service){this.service=service;}
    @GetMapping("/workspaces/{w}/reports/summary") @Operation(operationId="REPORT-SUMMARY")
    public SummaryReport summary(@PathVariable UUID w,@RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(required=false) UUID accountId){return service.summary(w,from,to,accountId);}
    @GetMapping("/workspaces/{w}/reports/categories") @Operation(operationId="REPORT-CATEGORIES")
    public CategoryReport categories(@PathVariable UUID w,@RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(required=false) UUID accountId){return service.categories(w,from,to,accountId);}
    @GetMapping("/workspaces/{w}/reports/trends") @Operation(operationId="REPORT-TRENDS")
    public TrendReport trends(@PathVariable UUID w,@RequestParam(required=false) String from,@RequestParam(required=false) String to,@RequestParam(required=false) UUID accountId,@RequestParam(defaultValue="MONTH") Bucket bucket){return service.trends(w,from,to,accountId,bucket);}
    @GetMapping("/reports/overview") @Operation(operationId="REPORT-OVERVIEW")
    public OverviewReport overview(@RequestParam(required=false) String from,@RequestParam(required=false) String to){return service.overview(from,to);}
}
