package com.tracker.finance.modules.household.application;

import static com.tracker.finance.modules.household.application.SettlementViews.*;
import com.tracker.finance.modules.ledger.application.LedgerWriter.Written;
import com.tracker.finance.modules.workspace.application.FinancialExitPolicy.Blocker;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;

public interface SettlementStore {
    Settlement get(UUID w, UUID id);
    List<Settlement> page(UUID w, State state, UUID before, int count);
    Reversal reversal(UUID w, UUID id);
    Optional<Reversal> latest(UUID w, UUID settlement);
    void propose(UUID w, UUID id, UUID proposer, Proposal input, LocalDate date);
    void decide(UUID w, UUID id, State state, UUID decider, UUID event);
    void requestReversal(UUID w, UUID id, UUID settlement, UUID requester, String reason);
    void decideReversal(UUID w, UUID id, State state, UUID decider, UUID event);
    void recordObligations(Written entry, Settlement settlement, boolean reversal);
    void recordChange(UUID w, UUID actor, String action, UUID subject, String reason);
    List<Blocker> exitBlockers(UUID w, UUID person);
    void detachDepartingFunding(UUID w, UUID owner, UUID actor);
    List<HistoryEntry> history(UUID w, Instant beforeTime, UUID beforeId, int count);
    List<StatementRow> statement(UUID w, UUID person, UUID before, int count);
    long membershipVersion(UUID w, UUID user);
    Money balance(UUID w, UUID person);
    Money balanceThrough(UUID w, UUID person, LocalDate through);
    Optional<Settlement> byEvent(UUID w, UUID event);
}
