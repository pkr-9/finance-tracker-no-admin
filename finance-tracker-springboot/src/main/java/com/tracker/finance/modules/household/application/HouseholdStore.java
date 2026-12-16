package com.tracker.finance.modules.household.application;

import com.tracker.finance.modules.ledger.application.SharedFinancialDetails.*;
import com.tracker.finance.modules.ledger.application.LedgerWriter.Written;
import com.tracker.finance.modules.ledger.application.TransactionViews.PostingView;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;
import static com.tracker.finance.modules.household.application.HouseholdViews.*;

/** Called in an authorized transaction. Only household-owned tables are written here. */
public interface HouseholdStore {
    record Event(UUID id, UUID workspace, UUID revision, UUID creator, String kind, String state, long version,
                 LocalDate date, String title, String notes, Money amount, UUID category, List<PostingView> postings) {}
    record Person(UUID id, UUID userId, String kind, String name, UUID responsible, boolean active) {}
    record Account(UUID id, String name, boolean archived, LocalDate opening) {}
    record Category(UUID id, String type, boolean archived) {}
    record Link(UUID id, UUID householdWorkspace, UUID householdEvent, UUID payer, UUID privateWorkspace,
                UUID privateEvent, UUID owner, Money amount, String direction, long version, boolean detached) {}
    String timezone(UUID workspace);
    Person person(UUID workspace, UUID id);
    Person ownParticipant(UUID workspace, UUID actor);
    Account account(UUID workspace, UUID id);
    Category category(UUID workspace, UUID id);
    Event event(UUID workspace, UUID id);
    Allocation allocation(UUID workspace, UUID event, UUID revision);
    void save(Written written, String kind, String method, UUID original, UUID contributor, UUID dependent,
              List<Payer> payers, List<Share> shares, Map<UUID,Money> obligations, String reason);
    void reverseObligations(UUID workspace, UUID event, UUID previousRevision, UUID revision, String reason);
    List<Balance> balances(UUID workspace);
    Map<UUID,Money> refundedPayers(UUID workspace, UUID purchase);
    Map<UUID,Money> refundedShares(UUID workspace, UUID purchase);
    boolean hasLaterRefund(UUID workspace, UUID refund);
    void refundLink(UUID workspace, UUID refund, UUID purchase);
    UUID contributor(UUID workspace, UUID event);
    List<Link> ownLinks(UUID workspace, UUID event, UUID actor);
    Link ownedLink(UUID workspace, UUID event, UUID actor, UUID link);
    boolean linkedPrivate(UUID workspace, UUID event);
    void insertLink(Link link, UUID actor);
    void detach(Link link, UUID actor, String action);
    void detachShared(UUID workspace, UUID event, UUID actor);
    List<UUID> memberHouseholds(UUID actor);
    Money ownConsumption(UUID workspace, UUID actor, LocalDate from, LocalDate to);
    String workspaceName(UUID workspace);
}
