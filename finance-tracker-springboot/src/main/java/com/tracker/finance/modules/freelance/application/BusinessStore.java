package com.tracker.finance.modules.freelance.application;

import static com.tracker.finance.modules.freelance.application.BusinessViews.*;
import com.tracker.finance.modules.freelance.application.FreelanceViews.ClaimAllocation;
import com.tracker.finance.shared.money.Money;
import java.time.*;
import java.util.*;

public interface BusinessStore {
    record Cost(UUID id,Money amount,Money net,LocalDate date,long version,String title) {}
    record Plan(UUID id,Money estimate,String notes,long version) {}
    UUID expenseCategory(UUID workspace);
    Cost cost(UUID workspace,UUID event);
    Classification classification(UUID workspace,UUID event);
    void classify(UUID workspace,Classification value);
    List<BusinessChange> history(UUID workspace,UUID resource,long before,int limit);
    void history(UUID workspace,UUID resource,String action,long version,String reason,UUID actor,Object facts);
    void consumptionChanged(UUID workspace,UUID event);
    List<Claim> claims(UUID workspace,UUID client,String status,UUID after,int limit);
    Claim claim(UUID workspace,UUID id);
    Money reserved(UUID workspace,UUID cost,UUID except);
    void createClaim(UUID workspace,UUID id,ClaimInput input);
    void updateClaim(UUID workspace,UUID id,Money expected,String notes,boolean waived);
    List<ClaimAllocation> claimRows(UUID workspace,UUID event,long version);
    void insertClaimRows(UUID workspace,UUID event,long version,List<ClaimAllocation> rows);
    void touchClaim(UUID workspace,UUID claim);
    List<Equipment> equipment(UUID workspace,boolean disposed,UUID after,int limit);
    Equipment equipment(UUID workspace,UUID id);
    void createEquipment(UUID workspace,UUID id,EquipmentInput input);
    void updateEquipment(UUID workspace,UUID id,String description,Money percent,LocalDate disposed);
    Optional<Plan> plan(UUID workspace,int year);
    Plan ensurePlan(UUID workspace,int year);
    void estimate(UUID workspace,int year,TaxEstimate input);
    List<TaxPayment> payments(UUID workspace,int year);
    TaxPayment payment(UUID workspace,int year,UUID id);
    void addPayment(UUID workspace,int year,UUID id,UUID event,String reference);
    void unlinkPayment(UUID workspace,int year,UUID id);
    boolean paymentLinked(UUID workspace,UUID event);
    List<TaxDate> dates(UUID workspace,int year);
    TaxDate date(UUID workspace,int year,UUID id);
    void addDate(UUID workspace,int year,UUID id,TaxDateInput input);
    void updateDate(UUID workspace,int year,UUID id,LocalDate due,Money amount,String notes,UUID payment);
    void deleteDate(UUID workspace,int year,UUID id);
    boolean costLinked(UUID workspace,UUID event);
    String protectedNature(UUID workspace,UUID event);
    BusinessReport report(UUID workspace,LocalDate from,LocalDate to,UUID client);
}
