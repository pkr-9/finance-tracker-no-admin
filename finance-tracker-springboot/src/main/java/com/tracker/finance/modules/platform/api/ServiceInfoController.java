package com.tracker.finance.modules.platform.api;
import com.tracker.finance.shared.errors.TargetApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
@RestController @TargetApi @SecurityRequirements
@RequestMapping("/api/v1/service-info")
public final class ServiceInfoController {
    private final String environment,version;
    private final org.springframework.core.env.Environment settings;
    private final com.tracker.finance.modules.identity.application.IdentityService identity;
    public ServiceInfoController(@Value("${app.platform.environment}") String environment,org.springframework.beans.factory.ObjectProvider<org.springframework.boot.info.BuildProperties> build,com.tracker.finance.modules.identity.application.IdentityService identity, org.springframework.core.env.Environment settings) {
        this.settings=settings;
        this.environment=environment;
        this.identity=identity;
        this.version=build.getIfAvailable()==null?"development":build.getObject().getVersion();
    }
    public record ServiceInfo(String apiVersion,String backendVersion,String environment,List<String> supportedFrontendVersions,
            boolean registrationOpen,List<String> capabilities,Map<String,Integer> limits,String notice,String privacyVersion,String termsVersion) {}
    private Map<String,Integer> limits() {
        return Map.ofEntries(Map.entry("pageDefault",50),Map.entry("pageMaximum",100),Map.entry("jsonBytes",524288),
            Map.entry("recurringRulesPerArea",100),Map.entry("recurringBackfillDays",366),Map.entry("recurringHorizonDays",90),
            Map.entry("csvBytes",5242880),Map.entry("csvRows",2000),Map.entry("csvColumns",50),Map.entry("csvCellCharacters",2000),
            Map.entry("privatePurgeDays",30),Map.entry("backupMaximumDays",35),Map.entry("deletionManifestDays",42),Map.entry("closureReadDays",30),Map.entry("digestItems",20),Map.entry("notificationRetentionDays",90),Map.entry("supportMessageCharacters",2000),
            Map.entry("supportAcknowledgmentBusinessDays",2),Map.entry("mailDailyAttempts",settings.getProperty("app.mail.daily-cap",Integer.class,90)),
            Map.entry("optionalMailDailyAttempts",settings.getProperty("app.mail.optional-daily-cap",Integer.class,40)));
    }
    @GetMapping @Operation(operationId="SERVICE-INFO",summary="Implemented service capabilities")
    public ServiceInfo get() {
        return new ServiceInfo("v1",version,environment,List.of("0.18.0","0.17.0"),identity.registrationOpen(),List.of("SERVICE_INFO","IDENTITY","PROFILE","WORKSPACES","ACCOUNTS","CATEGORIES","TRANSACTIONS","TRANSFERS","RECONCILIATION","REPORTS","BUDGETS","RECURRING","HOUSEHOLD","SETTLEMENTS","FREELANCE_RECEIVABLES","FREELANCE_BUSINESS","IMPORTS","EXPORTS","NOTIFICATIONS","SUPPORT","PUBLIC_GUIDANCE","PRIVACY"),
                limits(),
                "Manual entry, CSV imports, exports, household sharing, freelance records, notifications, support and privacy controls are available. Review the terms and privacy notice before creating an account.",identity.privacyVersion(),identity.termsVersion());
    }
}
