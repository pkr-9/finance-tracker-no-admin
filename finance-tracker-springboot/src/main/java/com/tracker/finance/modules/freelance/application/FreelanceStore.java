package com.tracker.finance.modules.freelance.application;

import static com.tracker.finance.modules.freelance.application.FreelanceViews.*;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;

public interface FreelanceStore {
    record InvoiceFilter(UUID clientId, Status status, LocalDate from, LocalDate to, boolean overdue) {}
    record Source(UUID id,String kind,String state,Money cash,LocalDate date,long version) {}
    ZoneId zone(UUID w);
    Client client(UUID w,UUID id);
    List<Client> clients(UUID w,String query,boolean archived,UUID after,int limit);
    void createClient(UUID w,UUID id,ClientInput input);
    void updateClient(UUID w,Client client);
    Invoice invoice(UUID w,UUID id,LocalDate today);
    List<Invoice> invoices(UUID w,InvoiceFilter filter,LocalDate today,UUID after,int limit);
    void createInvoice(UUID w,UUID id,InvoiceInput input,LocalDate issued,LocalDate due);
    void updateInvoice(UUID w,UUID id,String reference,LocalDate due,String notes,boolean draft,LocalDate voidDate);
    void changeInvoice(UUID w,UUID id,String action,LocalDate date,Money amount,String reason,UUID actor,UUID receipt);
    List<InvoiceChange> changes(UUID w,UUID id,long before,int limit);
    List<InvoicePayment> payments(UUID w,UUID id,UUID after,int limit);
    Source source(UUID w,UUID id);
    UUID incomeCategory(UUID w);
    boolean registered(UUID w,UUID event);
    boolean allocated(UUID w,UUID event);
    void register(UUID w,UUID event);
    void publish(UUID w,UUID event,long version);
    void saveRevision(UUID w,UUID event,long version,String reason,UUID actor,List<Allocation> rows,Money claimCash);
    Receipt receipt(UUID w,UUID event);
    List<Receipt> receipts(UUID w,UUID after,int limit);
    List<Allocation> allocations(UUID w,UUID event,long version);
    List<AllocationRevision> history(UUID w,UUID event,long before,int limit);
    long allocationVersion(UUID w,UUID event);
    Money outstandingThrough(UUID w,LocalDate through);
    Money withholding(UUID w,LocalDate from,LocalDate to);
}
