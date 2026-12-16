package com.tracker.finance.modules.dataexchange.application;

import static com.tracker.finance.modules.dataexchange.application.ImportViews.*;
import com.tracker.finance.modules.dataexchange.domain.CsvMapping.Delimiter;
import com.tracker.finance.modules.dataexchange.domain.CandidateIndex;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;

/** Call under identity/workspace authorization; root lock serializes all checkpoints. */
public interface ImportStore {
    record Job(UUID id,UUID workspace,UUID account,UUID owner,String digest,UUID object,State state,Delimiter delimiter,
        Mapping mapping,List<String> headers,int totalRows,Instant expiresAt,boolean purged,boolean duplicate,List<String> errors,
        long version,Long securityVersion,UUID undoCommand,String undoReason) {}
    record Receipt(int row,UUID event,long eventVersion,String outcome,String fingerprint,String error,boolean undoRequested,String undoOutcome,String undoError) {}
    record Account(LocalDate opening,boolean archived,String kind,String timezone) {}
    record Summary(int valid,int review,int toImport,int toSkip,int toLink,int skipped,int linked,int imported,int failed,int processed,int cancelled) {}
    Summary summary(UUID id,boolean expired);
    void cancelPending(Job job);
    Optional<Job> find(UUID id);
    List<Job> list(UUID workspace,UUID owner,UUID after,int limit);
    Account account(UUID workspace,UUID account);
    UUID category(UUID workspace,String type,String name,UUID fallback);
    void create(UUID id,UUID workspace,UUID account,UUID owner,String digest,int size,Delimiter delimiter,Instant now);
    void uploaded(UUID id,UUID object,List<String> headers,int total);
    void mapping(UUID id,Mapping mapping);
    void state(UUID id,State state,List<String> errors);
    void bump(UUID id);
    void confirmed(UUID id,long securityVersion);
    void validation(UUID id,List<Row> rows,List<String> headers);
    List<Row> rows(UUID id,int after,int limit);
    List<Row> filteredRows(UUID id,int after,int limit,String status);
    List<Row> pendingRows(UUID id, int after);
    void row(UUID id,Row row);
    List<CandidateIndex.Entry> candidateEntries(UUID workspace,LocalDate from,LocalDate to);
    void validateLink(UUID workspace,UUID account,Input input,UUID event,Long version);
    void result(Job job,Row row,String outcome,UUID event,long eventVersion,String error);
    List<Receipt> receipts(UUID id);
    void requestUndo(UUID id,List<UUID> events,UUID command,String reason,long securityVersion);
    void undoResult(UUID id,int row,String outcome,String error);
    void releaseReservation(Job job);
    List<String> importUndoBlockers(UUID workspace,UUID event);
}
