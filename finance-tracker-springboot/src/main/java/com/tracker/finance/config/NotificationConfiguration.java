package com.tracker.finance.config;
import com.tracker.finance.modules.notification.application.NoticeService;
import com.tracker.finance.modules.platform.application.JobHandler;
import org.springframework.context.annotation.*;
@Configuration(proxyBeanMethods=false)
public class NotificationConfiguration {
    @Bean JobHandler budgetNotice(NoticeService s){return s.handler("BUDGET_THRESHOLD_CROSSED");}
    @Bean JobHandler occurrenceNotice(NoticeService s){return s.handler("OCCURRENCE_DUE");}
    @Bean JobHandler householdNotice(NoticeService s){return s.handler("HOUSEHOLD_CHANGED");}
    @Bean JobHandler invoiceNotice(NoticeService s){return s.handler("INVOICE_DUE");}
    @Bean JobHandler taxNotice(NoticeService s){return s.handler("TAX_PAYMENT_DUE");}
    @Bean JobHandler importNotice(NoticeService s){return s.handler("IMPORT_FINISHED");}
    @Bean JobHandler exportNotice(NoticeService s){return s.handler("EXPORT_FINISHED");}
    @Bean JobHandler workspaceNotice(NoticeService s){return s.handler("WORKSPACE_UPDATED");}
    @Bean JobHandler ownerNotice(NoticeService s){return s.handler("OWNER_TRANSFERRED");}
    @Bean JobHandler dependentCreatedNotice(NoticeService s){return s.handler("DEPENDENT_CREATED");}
    @Bean JobHandler dependentUpdatedNotice(NoticeService s){return s.handler("DEPENDENT_UPDATED");}
    @Bean JobHandler dependentArchivedNotice(NoticeService s){return s.handler("DEPENDENT_ARCHIVED");}
    @Bean JobHandler joinedNotice(NoticeService s){return s.handler("INVITATION_ACCEPTED");}
}
