package com.tracker.finance.modules.household.application;
import static com.tracker.finance.modules.household.application.HouseholdViews.*;
import com.tracker.finance.modules.recurring.application.RecurringTemplateAdapter;
import com.tracker.finance.modules.ledger.application.FinancialReferencePolicy;
import com.tracker.finance.shared.errors.PlatformException;
import java.util.UUID;
import org.springframework.stereotype.Component;
@Component
public final class HouseholdRecurringAdapter implements RecurringTemplateAdapter<HouseholdTemplate,SharedExpenseInput> {
    private final HouseholdService service;
    public HouseholdRecurringAdapter(HouseholdService service) { this.service=service; }
    public String kind() { return "HOUSEHOLD"; }
    public Class<HouseholdTemplate> templateType() { return HouseholdTemplate.class; }
    public Class<SharedExpenseInput> actualType() { return SharedExpenseInput.class; }
    public Summary describe(HouseholdTemplate t) { return new Summary("EXPENSE",t.amount(),null,t.categoryId(),t.title()); }
    public void validate(UUID w,HouseholdTemplate t) {
        service.access.requireOwner(w);service.prepare(w,new SharedExpenseInput(null,t.amount(),t.title(),t.notes(),t.categoryId(),t.payers(),t.split(),null),null,true);
    }
    public UUID post(UUID w,UUID command,HouseholdTemplate t,SharedExpenseInput actual) {
        service.access.requireOwner(w);if(!t.categoryId().equals(actual.categoryId()))throw PlatformException.invalid("OCCURRENCE_EVENT_MISMATCH");
        return service.post(w,command,actual,"RECURRING");
    }
    public void link(UUID w,HouseholdTemplate t,UUID id) {
        service.access.requireOwner(w);service.household(w,true);var saved=service.store.event(w,id);service.active(saved);
        if(!saved.kind().equals("HOUSEHOLD_EXPENSE")||!t.categoryId().equals(saved.category()))throw PlatformException.invalid("OCCURRENCE_EVENT_MISMATCH");
        service.references.requireClear(w,id,FinancialReferencePolicy.Action.HOUSEHOLD_LINK);
    }
}
