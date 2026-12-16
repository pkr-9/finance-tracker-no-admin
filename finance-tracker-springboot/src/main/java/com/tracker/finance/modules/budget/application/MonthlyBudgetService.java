package com.tracker.finance.modules.budget.application;
import static com.tracker.finance.modules.budget.application.BudgetViews.*;
import com.tracker.finance.modules.budget.domain.BudgetMath;
import com.tracker.finance.modules.ledger.application.LedgerBudgetRead;
import com.tracker.finance.modules.platform.application.*;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.modules.workspace.application.WorkspaceAccess;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.YearMonth;
import java.util.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
@Service
public final class MonthlyBudgetService {
    private final BudgetStore store;private final LedgerBudgetRead ledger;private final BudgetThresholds thresholds;private final WorkspaceAccess access;
    private final CommandExecutor commands;private final AuditWriter audit;private final OutboxWriter outbox;private final TransactionTemplate tx;
    public MonthlyBudgetService(BudgetStore store,LedgerBudgetRead ledger,BudgetThresholds thresholds,WorkspaceAccess access,CommandExecutor commands,AuditWriter audit,OutboxWriter outbox,PlatformTransactionManager manager){this.store=store;this.ledger=ledger;this.thresholds=thresholds;this.access=access;this.commands=commands;this.audit=audit;this.outbox=outbox;tx=new TransactionTemplate(manager);tx.setTimeout(30);}
    private LedgerBudgetRead.Category category(UUID w,UUID category){return ledger.categories(w).stream().filter(c->c.id().equals(category)).findFirst().orElseThrow(()->new PlatformException(404,"RESOURCE_NOT_FOUND","This category is not available."));}
    private Money spent(BudgetStore.Saved v){return ledger.consumption(v.workspaceId(),v.month()).getOrDefault(v.categoryId(),Money.parse("0"));}
    private Progress progress(BudgetStore.Saved v,LedgerBudgetRead.Category c,Money spent){var p=BudgetMath.progress(v.limit(),spent);return new Progress(v.id(),v.categoryId(),c.name(),c.archived(),v.month().toString(),v.limit(),spent,p.remaining(),p.percentUsed(),p.state(),v.alertsEnabled(),v.threshold(),v.version());}
    private void changed(UUID actor,String action,BudgetStore.Saved v){audit.append(actor,action,new ResourceReference("BUDGET",v.id()),UUID.randomUUID());outbox.append(action,v.id(),v.version(),v.id());}
    private Progress get(UUID w,UUID id){return tx.execute(s->{access.requireMember(w);var v=store.get(w,id);return progress(v,category(w,v.categoryId()),spent(v));});}
    public List<Progress> list(UUID w,String month){return tx.execute(s->{
        access.requireMember(w);YearMonth period=FinancialDates.month(month);var categories=new HashMap<UUID,LedgerBudgetRead.Category>();ledger.categories(w).forEach(c->categories.put(c.id(),c));var spending=ledger.consumption(w,period);
        return store.list(w,period).stream().map(v->progress(v,categories.get(v.categoryId()),spending.getOrDefault(v.categoryId(),Money.parse("0")))).sorted(Comparator.comparing(Progress::categoryName,String.CASE_INSENSITIVE_ORDER).thenComparing(Progress::id)).toList();
    });}
    public Progress create(UUID w,CreateBudget b,RequestCommand intent){
        UUID actor=Identifiers.uuid(SecurityContextHolder.getContext().getAuthentication().getName());
        UUID id=commands.execute(new CommandExecutor.Intent(actor,intent.key(),"BUDGET_CREATE",w,intent.digest()),()->access.requireOwner(w),()->{
            var c=category(w,b.categoryId());if(!c.expense())throw PlatformException.invalid("EXPENSE_CATEGORY_REQUIRED");if(c.archived())throw new PlatformException(409,"CATEGORY_ARCHIVED","Choose an active expense category.");
            var v=new BudgetStore.Saved(UUID.randomUUID(),w,b.categoryId(),FinancialDates.month(b.month()),b.limit().input(true,false),b.alertThresholdPercent()==null?80:b.alertThresholdPercent().value(),true,Money.parse("0"),1);
            store.insert(v,actor);thresholds.evaluate(v,false,spent(v),"BUDGET_CREATED");changed(actor,"BUDGET_CREATED",v);return new ResourceReference("BUDGET",v.id());
        }).resource().id();return get(w,id);
    }
    public Progress update(UUID w,UUID id,UpdateBudget b,String etag){return tx.execute(s->{
        UUID actor=access.requireOwner(w).actorId();var old=store.get(w,id);EntityTags.check(etag,old.version());if(b.limit()==null&&b.alertThresholdPercent()==null&&b.alertsEnabled()==null)throw PlatformException.invalid("EMPTY_UPDATE");
        Money spending=spent(old);var v=new BudgetStore.Saved(id,w,old.categoryId(),old.month(),b.limit()==null?old.limit():b.limit().input(true,false),b.alertThresholdPercent()==null?old.threshold():b.alertThresholdPercent().value(),b.alertsEnabled()==null?old.alertsEnabled():b.alertsEnabled(),spending,old.version()+1);
        store.update(v);thresholds.evaluate(v,BudgetThresholds.eligible(old,spending),spending,"BUDGET_UPDATED");changed(actor,"BUDGET_UPDATED",v);return progress(v,category(w,v.categoryId()),spending);
    });}
    public void delete(UUID w,UUID id,String etag){tx.executeWithoutResult(s->{UUID actor=access.requireOwner(w).actorId();var v=store.get(w,id);EntityTags.check(etag,v.version());store.delete(w,id);changed(actor,"BUDGET_DELETED",new BudgetStore.Saved(v.id(),w,v.categoryId(),v.month(),v.limit(),v.threshold(),false,v.lastSpent(),v.version()+1));});}
}
