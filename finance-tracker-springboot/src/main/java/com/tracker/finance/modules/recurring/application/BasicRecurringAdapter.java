package com.tracker.finance.modules.recurring.application;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.application.LedgerTemplates.BasicTemplate;
import com.tracker.finance.modules.ledger.application.TransactionViews.CreateTransaction;
import java.util.UUID;
import org.springframework.stereotype.Component;
@Component
public final class BasicRecurringAdapter implements RecurringTemplateAdapter<BasicTemplate,CreateTransaction> {
    private final LedgerTemplates ledger;
    public BasicRecurringAdapter(LedgerTemplates ledger) { this.ledger=ledger; }
    public String kind() { return "BASIC"; }
    public Class<BasicTemplate> templateType() { return BasicTemplate.class; }
    public Class<CreateTransaction> actualType() { return CreateTransaction.class; }
    public Summary describe(BasicTemplate template) { return new Summary(template.type().name(),template.amount(),template.accountId(),template.categoryId(),template.title()); }
    public void validate(UUID workspace,BasicTemplate template) { ledger.validateTemplate(workspace,template); }
    public UUID post(UUID workspace,UUID command,BasicTemplate template,CreateTransaction actual) { return ledger.postTemplate(workspace,command,template,actual); }
    public void link(UUID workspace,BasicTemplate template,UUID event) { ledger.linkTemplate(workspace,template,event); }
}
