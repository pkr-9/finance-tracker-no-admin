package com.tracker.finance.modules.freelance.application;

import static com.tracker.finance.modules.freelance.application.BusinessViews.*;
import static com.tracker.finance.modules.freelance.application.FreelanceAccess.conflict;
import com.tracker.finance.modules.freelance.domain.BusinessMath;
import com.tracker.finance.modules.ledger.application.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.money.Money;
import com.tracker.finance.shared.time.FinancialDates;
import java.time.LocalDate;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public final class BusinessService implements ReceiptClaimAllocations,FinancialReferencePolicy {
    private final FreelanceAccess access;
    private final FreelanceStore freelance;
    private final BusinessStore store;
    private final FinancialReferences references;
    public BusinessService(FreelanceAccess access,FreelanceStore freelance,BusinessStore store,FinancialReferences references){
        this.access=access;this.freelance=freelance;this.store=store;this.references=references;
    }
    void changed(UUID w,UUID id,String action,long version,String reason,Object facts){
        store.history(w,id,action,version,reason,access.actor(),facts);
        access.changed("BUSINESS",action,id,version);
    }
    public Classification classification(UUID w,UUID event){
        return access.read(w,()->{
            var cost=store.cost(w,event);var c=store.classification(w,event);
            return new Classification(event,c.nature(),c.businessUsePercent(),c.taxReview(),c.clientId(),cost.version()+c.version());
        });
    }
    void classify(UUID w,UUID event,Nature nature,Money percent,TaxReview review,UUID client,String reason){
        BusinessMath.percent(percent);
        if(client!=null)freelance.client(w,client);
        String required=store.protectedNature(w,event);
        if(required!=null&&!required.equals(nature.name()))throw conflict("BUSINESS_LINKED","Resolve the linked claim, equipment record or tax payment first.");
        var old=store.classification(w,event);
        var value=new Classification(event,nature,percent,review,client,old.version()+1);
        store.classify(w,value);
        changed(w,event,"BUSINESS_CLASSIFIED",value.version(),reason,value);
        store.consumptionChanged(w,event);
    }
    public Classification classify(UUID w,UUID event,ClassificationInput in,String etag){
        return access.edit(w,()->{
            var cost=store.cost(w,event);EntityTags.check(etag,cost.version()+store.classification(w,event).version());
            var current=store.classification(w,event);
            if("EQUIPMENT".equals(store.protectedNature(w,event))&&!current.businessUsePercent().equals(in.businessUsePercent()))
                throw conflict("EQUIPMENT_SHARE_LINKED","Update the share through the equipment record.");
            classify(w,event,in.nature(),in.businessUsePercent(),in.taxReview(),in.clientId(),LedgerRules.reason(in.reason()));
            var c=store.classification(w,event);
            return new Classification(event,c.nature(),c.businessUsePercent(),c.taxReview(),c.clientId(),cost.version()+c.version());
        });
    }
    public Claims claims(UUID w,UUID client,String status,Integer limit,String cursor){
        return access.read(w,()->{
            if(client!=null)freelance.client(w,client);
            if(status!=null&&!Set.of("OPEN","PART_RECOVERED","RECOVERED","WAIVED").contains(status))throw PlatformException.invalid("INVALID_CLAIM_STATUS");
            int size=CursorCodec.limit(limit);String scope="claims:"+w+":"+client+":"+status;
            var rows=store.claims(w,client,status,access.after(scope,cursor),size+1);
            return new Claims(rows.stream().limit(size).toList(),rows.size()>size?access.cursor(scope,rows.get(size-1).id()):null);
        });
    }
    private void claimLimit(UUID w,UUID cost,UUID claim,Money expected,Money recovered,boolean waived){
        expected.input(true,false);
        if(expected.value().compareTo(recovered.value())<0)throw conflict("CLAIM_RECOVERED","Expected reimbursement must cover its recorded recoveries.");
        var total=store.reserved(w,cost,claim).plus(waived?recovered:expected);
        if(total.value().compareTo(store.cost(w,cost).net().value())>0)throw conflict("CLAIM_COST_LIMIT","Combined claims must fit the actual cost after refunds.");
    }
    public Claim createClaim(UUID w,ClaimInput in,RequestCommand cmd){
        UUID id=access.command(w,"CLAIM_CREATE",cmd,()->{
            if(freelance.client(w,in.clientId()).archived())throw conflict("CLIENT_ARCHIVED","Restore this client before creating a claim.");
            if(references.blockers(w,in.costEventId(),Action.CORRECT).stream().anyMatch(b->
                !b.code().equals("BUSINESS_LINKED")||!"REIMBURSABLE".equals(store.protectedNature(w,in.costEventId()))))
                throw conflict("LINKED_RECORDS_REQUIRE_REVIEW","Review this cost's existing links first.");
            UUID created=UUID.randomUUID();
            in.expectedAmount().input(false,false);
            claimLimit(w,in.costEventId(),created,in.expectedAmount(),Money.parse("0"),false);
            var old=store.classification(w,in.costEventId());
            UUID costClient=old.version()==0?in.clientId():Objects.equals(old.clientId(),in.clientId())?in.clientId():null;
            classify(w,in.costEventId(),Nature.REIMBURSABLE,Money.parse("100"),TaxReview.NEEDS_REVIEW,costClient,"Client cost claim");
            store.createClaim(w,created,in);
            changed(w,created,"CLAIM_CREATED",1,null,in);return created;
        });
        return access.read(w,()->store.claim(w,id));
    }
    public Claim editClaim(UUID w,UUID id,ClaimEdit in,String etag){
        return access.edit(w,()->{
            var c=store.claim(w,id);EntityTags.check(etag,c.version());
            Money amount=in.expectedAmount()==null?c.expectedAmount():in.expectedAmount();
            boolean waived=in.waived()==null?c.waived():in.waived();
            claimLimit(w,c.costEventId(),id,amount,c.recovered(),waived);
            if(!waived && amount.value().signum()>0 && store.classification(w,c.costEventId()).nature()!=Nature.REIMBURSABLE){
                references.requireClear(w,c.costEventId(),Action.CORRECT);
                var classification=store.classification(w,c.costEventId());
                classify(w,c.costEventId(),Nature.REIMBURSABLE,Money.parse("100"),TaxReview.NEEDS_REVIEW,
                    classification.clientId(),LedgerRules.reason(in.reason()));
            }
            store.updateClaim(w,id,amount,in.notes()==null?c.notes():in.notes(),waived);
            var saved=store.claim(w,id);changed(w,id,"CLAIM_UPDATED",saved.version(),LedgerRules.reason(in.reason()),saved);return saved;
        });
    }
    @Override public void replace(UUID w,UUID event,long version,List<FreelanceViews.ClaimAllocation> rows){
        // Called before the receipt publishes the new revision, under its workspace write lock.
        var old=store.claimRows(w,event,version-1);Map<UUID,Money> previous=new HashMap<>();
        old.forEach(a->previous.put(a.claimId(),a.cashAmount()));
        var touched=new TreeSet<>(previous.keySet());
        for(var row:rows){
            var c=store.claim(w,row.claimId());touched.add(c.id());
            if(c.waived()&&row.cashAmount().value().compareTo(previous.getOrDefault(c.id(),Money.parse("0")).value())>0)
                throw conflict("CLAIM_WAIVED","Restore this claim before allocating additional recovery.");
            Money remaining=c.expectedAmount().plus(c.recovered().negate()).plus(previous.getOrDefault(c.id(),Money.parse("0")));
            if(row.cashAmount().value().compareTo(remaining.value())>0)throw conflict("CLAIM_ALLOCATION_LIMIT","Recovery exceeds the claim's remaining amount.");
        }
        store.insertClaimRows(w,event,version,rows);
        for(UUID id:touched){
            store.touchClaim(w,id);var c=store.claim(w,id);
            changed(w,id,"CLAIM_ALLOCATED",c.version(),"Receipt allocation revision",Map.of("receiptEventId",event,"revision",version));
        }
    }
    @Override public List<FreelanceViews.ClaimAllocation> read(UUID w,UUID event,long version){return store.claimRows(w,event,version);}
    public EquipmentPage equipment(UUID w,boolean disposed,Integer limit,String cursor){
        return access.read(w,()->{
            int size=CursorCodec.limit(limit);String scope="equipment:"+w+":"+disposed;
            var rows=store.equipment(w,disposed,access.after(scope,cursor),size+1);
            return new EquipmentPage(rows.stream().limit(size).toList(),rows.size()>size?access.cursor(scope,rows.get(size-1).id()):null);
        });
    }
    public Equipment createEquipment(UUID w,EquipmentInput in,RequestCommand cmd){
        UUID id=access.command(w,"EQUIPMENT_CREATE",cmd,()->{
            var cost=store.cost(w,in.purchaseEventId());references.requireClear(w,cost.id(),Action.CORRECT);
            LocalDate day=FinancialDates.day(in.acquisitionDate());
            if(day.isAfter(access.today(w)))throw PlatformException.invalid("INVALID_ACQUISITION_DATE");
            classify(w,cost.id(),Nature.EQUIPMENT,in.businessUsePercent(),TaxReview.NEEDS_REVIEW,null,"Equipment purchase");
            UUID created=UUID.randomUUID();
            try{store.createEquipment(w,created,in);}catch(DuplicateKeyException e){throw conflict("EQUIPMENT_EXISTS","This purchase already has an equipment record.");}
            changed(w,created,"EQUIPMENT_CREATED",1,null,in);return created;
        });
        return access.read(w,()->store.equipment(w,id));
    }
    public Equipment editEquipment(UUID w,UUID id,EquipmentEdit in,String etag){
        return access.edit(w,()->{
            var e=store.equipment(w,id);EntityTags.check(etag,e.version());
            LocalDate disposal=in.changesDisposal()?(in.disposedDate()==null?null:FinancialDates.day(in.disposedDate())):e.disposedDate();
            if(disposal!=null&&(disposal.isBefore(e.acquisitionDate())||disposal.isAfter(access.today(w))))throw PlatformException.invalid("INVALID_DISPOSAL_DATE");
            var percent=in.businessUsePercent()==null?e.businessUsePercent():BusinessMath.percent(in.businessUsePercent());
            var c=store.classification(w,e.purchaseEventId());
            classify(w,e.purchaseEventId(),Nature.EQUIPMENT,percent,c.taxReview(),c.clientId(),LedgerRules.reason(in.reason()));
            store.updateEquipment(w,id,in.description()==null?e.description():LedgerRules.name(in.description()),percent,disposal);
            var saved=store.equipment(w,id);changed(w,id,"EQUIPMENT_UPDATED",saved.version(),in.reason(),saved);return saved;
        });
    }
    public BusinessHistory history(UUID w,UUID id,Long before,Integer limit){
        return access.read(w,()->{
            int size=CursorCodec.limit(limit);
            var rows=store.history(w,id,before==null?Long.MAX_VALUE:before,size+1);
            return new BusinessHistory(rows.stream().limit(size).toList(),rows.size()>size?rows.get(size-1).version():null);
        });
    }
    public BusinessReport report(UUID w,String from,String to,UUID client){
        return access.read(w,()->{
            LocalDate today=access.today(w),start=from==null?today.withDayOfMonth(1):FinancialDates.day(from),end=to==null?today:FinancialDates.day(to);
            BusinessMath.range(start,end);if(client!=null)freelance.client(w,client);
            return store.report(w,start,end,client);
        });
    }
    @Override public List<Blocker> blockers(UUID w,UUID event,Action action){
        if(!store.costLinked(w,event))return List.of();
        return List.of(new Blocker("BUSINESS_LINKED","Resolve the reimbursement, equipment or tax-payment link before correcting or refunding this cost."));
    }
}
