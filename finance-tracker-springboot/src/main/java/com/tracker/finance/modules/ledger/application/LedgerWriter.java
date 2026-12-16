package com.tracker.finance.modules.ledger.application;

import com.tracker.finance.shared.money.Money;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Internal commands only. Caller owns the transaction/receipt; each call reauthorizes all areas.
 * A group is the indivisible correction/void boundary. No public arbitrary-kind endpoint exists. */
public interface LedgerWriter {
    enum Kind { OPENING, INCOME, EXPENSE, TRANSFER, TRANSFER_LEG, ADJUSTMENT, REFUND,
        HOUSEHOLD_EXPENSE, HOUSEHOLD_REFUND, CONTRIBUTION, ALLOWANCE_TRANSFER, FUNDING_OUT, FUNDING_IN, SETTLEMENT, SETTLEMENT_REVERSAL, RECEIPT, WITHHOLDING_ONLY }
    record Posting(UUID accountId, Money amount) {}
    record Effect(UUID categoryId, String type, Money amount, UUID accountId) {
        public Effect(UUID categoryId,String type,Money amount){this(categoryId,type,amount,null);}
    }
    record Draft(UUID workspaceId, Kind kind, LocalDate date, String title, String notes, Money amount,
                 List<Posting> postings, List<Effect> effects) {
        public Draft { postings=List.copyOf(postings); effects=List.copyOf(effects); }
    }
    record Change(UUID workspaceId, UUID eventId, long expectedVersion, Draft replacement) {}
    record Written(UUID workspaceId, UUID eventId, UUID revisionId, long version) {}
    List<Written> post(UUID commandId, String source, List<Draft> drafts, UUID reservationId);
    List<Written> postExplained(UUID commandId, String source, List<Draft> drafts, String reason);
    List<Written> correct(List<Change> changes, String reason);
    /** Household author/owner command only; generic transaction edits cannot bypass allocation policy. */
    List<Written> correctHousehold(Change change, String reason);
    List<Written> voidHousehold(Change change, String reason);
    List<Written> voidGroup(List<Change> changes, String reason);
}
