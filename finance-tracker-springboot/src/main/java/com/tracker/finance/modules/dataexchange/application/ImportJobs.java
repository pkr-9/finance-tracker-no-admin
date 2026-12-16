package com.tracker.finance.modules.dataexchange.application;

import com.tracker.finance.modules.platform.application.*;
import java.util.UUID;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
public class ImportJobs {
    private JobHandler handler(ImportService service,String type){return new JobHandler(){public String type(){return type;}public JobStore.Weight weight(){return JobStore.Weight.HEAVY;}public void handle(UUID id,JobStore.Lease lease){service.work(id,lease,type);}};}
    @Bean JobHandler importValidation(ImportService service){return handler(service,"IMPORT_VALIDATE");}
    @Bean JobHandler importCommit(ImportService service){return handler(service,"IMPORT_COMMIT");}
    @Bean JobHandler importUndo(ImportService service){return handler(service,"IMPORT_UNDO");}
}
