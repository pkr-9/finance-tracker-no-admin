package com.tracker.finance.modules.ledger.application;
import com.tracker.finance.shared.identifiers.RequestCommand;
import java.util.UUID;
/** Specialized commands keep allocation policy out of generic ledger transport. */
public interface SharedFinancialCommands {
    TransactionViews.Detail refund(UUID workspace, UUID event, TransactionViews.Refund body, RequestCommand command);
    TransactionViews.VoidPreview previewVoid(UUID workspace, UUID event);
    TransactionViews.Detail voidEvent(UUID workspace, UUID event, TransactionViews.Reason body, RequestCommand command);
}
