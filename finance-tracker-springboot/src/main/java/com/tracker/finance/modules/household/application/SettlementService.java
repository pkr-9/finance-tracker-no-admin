package com.tracker.finance.modules.household.application;

import static com.tracker.finance.modules.household.application.SettlementViews.*;
import static com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.modules.ledger.domain.LedgerRules;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public final class SettlementService {
    public enum Action { CONFIRM, DISPUTE, CANCEL }
    private final HouseholdService house;
    private final SettlementStore store;
    private final ObjectProvider<CursorCodec> cursors;
    public SettlementService(HouseholdService house,SettlementStore store,ObjectProvider<CursorCodec> cursors) {
        this.house=house; this.store=store; this.cursors=cursors;
    }
    private UUID me(UUID w,boolean write) {
        var actor=house.household(w,write).actorId();
        return house.store.ownParticipant(w,actor).id();
    }
    private void activeAdult(UUID w,UUID id) {
        var person=house.store.person(w,id);
        if(!person.active() || !"ADULT".equals(person.kind())) throw HouseholdService.conflict("ACTIVE_ADULT_REQUIRED");
    }
    private static void requireParty(boolean allowed) {
        if(!allowed) throw new PlatformException(403,"SETTLEMENT_PARTY_REQUIRED","Only the specified party may take this action.");
    }
    private static void requireState(boolean valid) {
        if(!valid) throw HouseholdService.conflict("SETTLEMENT_STATE_CHANGED");
    }
    private void requireOutstanding(UUID w,UUID from,UUID to,com.tracker.finance.shared.money.Money amount) {
        if(store.balance(w,from).negate().value().compareTo(amount.value())<0 || store.balance(w,to).value().compareTo(amount.value())<0)
            throw new PlatformException(409,"INSUFFICIENT_OUTSTANDING","The payment exceeds the current amount owed or due. Review both balances.");
    }
    private void change(UUID w,String action,UUID s,long version,String reason) {
        UUID actor=house.actor();
        store.recordChange(w,actor,action,s,reason);
        house.audit.append(actor,action,new ResourceReference("SETTLEMENT",s),UUID.randomUUID());
        house.outbox.append("HOUSEHOLD_CHANGED",s,version,s);
    }
    public Detail propose(UUID w,Proposal input,RequestCommand cmd) {
        UUID id=house.execute(w,"SETTLEMENT_CREATE",cmd,()->house.household(w,true),()->{
            UUID from=input.fromParticipantId(),to=input.toParticipantId(),actor=me(w,true);
            if(from.equals(to)) throw PlatformException.invalid("DISTINCT_PARTIES_REQUIRED");
            requireParty(actor.equals(from)||actor.equals(to)); activeAdult(w,from); activeAdult(w,to);
            input.amount().input(false,false); LocalDate date=house.day(w,input.date());
            requireOutstanding(w,from,to,input.amount());
            UUID s=UUID.randomUUID(); store.propose(w,s,actor,input,date); change(w,"SETTLEMENT_PROPOSED",s,1,input.note()); return s;
        });
        return detail(w,id);
    }
    public Detail detail(UUID w,UUID id) {
        return house.tx.execute(tx->{
            UUID caller=me(w,false); Settlement s=store.get(w,id); Reversal r=store.latest(w,id).orElse(null);
            List<String> actions=new ArrayList<>();
            if(s.party(caller)) {
                boolean proposer=caller.equals(s.proposerId());
                if(proposer && (s.status()==State.PROPOSED || s.status()==State.DISPUTED)) actions.add("CANCEL");
                if(!proposer && s.status()==State.PROPOSED) actions.addAll(List.of("CONFIRM","DISPUTE"));
                if(s.status()==State.CONFIRMED) {
                    if(r!=null && r.status()==State.PROPOSED) {
                        if(!caller.equals(r.requestedBy())) actions.addAll(List.of("CONFIRM_REVERSAL","DISPUTE_REVERSAL"));
                    } else if(house.store.person(w,s.fromParticipantId()).active() && house.store.person(w,s.toParticipantId()).active()) actions.add("REQUEST_REVERSAL");
                    actions.add("PRIVATE_FUNDING");
                }
            }
            return new Detail(s,r,List.copyOf(actions));
        });
    }
    public SettlementPage list(UUID w,State status,Integer limit,String cursor) {
        return house.tx.execute(tx->{
            UUID actor=me(w,false); int size=CursorCodec.limit(limit);
            String scope="settlements:"+w+":"+actor+":"+status;
            UUID before=cursor==null?null:Identifiers.uuid(cursors.getObject().decode(scope,cursor));
            var rows=store.page(w,status,before,size+1); var items=rows.stream().limit(size).toList();
            String next=rows.size()>size?cursors.getObject().encode(scope,items.getLast().id().toString()):null;
            return new SettlementPage(items,next);
        });
    }
    private Written post(UUID w,Settlement s,RequestCommand command,boolean reversal,String reason) {
        Kind kind=reversal?Kind.SETTLEMENT_REVERSAL:Kind.SETTLEMENT;
        LocalDate date=reversal?LocalDate.now(house.clock.withZone(ZoneId.of(house.store.timezone(w)))):s.date();
        var draft=new Draft(w,kind,date,reversal?"Settlement reversal":"Household settlement",null,s.amount(),List.of(),List.of());
        var entry=house.writer.postExplained(command.key(),"MANUAL",List.of(draft),reason).getFirst();
        store.recordObligations(entry,s,reversal); return entry;
    }
    public Detail decide(UUID w,UUID id,Action action,String reason,RequestCommand cmd) {
        house.execute(w,"SETTLEMENT_"+action,cmd,()->house.household(w,true),()->{
            UUID caller=me(w,true); Settlement s=store.get(w,id);
            requireParty(s.party(caller) && (action==Action.CANCEL)==caller.equals(s.proposerId()));
            EntityTags.check(cmd.etag(),s.version());
            requireState(s.status()==State.PROPOSED || (action==Action.CANCEL && s.status()==State.DISPUTED));
            State state; UUID event=null;
            if(action==Action.CONFIRM) {
                activeAdult(w,s.fromParticipantId()); activeAdult(w,s.toParticipantId());
                requireOutstanding(w,s.fromParticipantId(),s.toParticipantId(),s.amount());
                event=post(w,s,cmd,false,"Confirmed by the other party").eventId(); state=State.CONFIRMED;
            } else {
                LedgerRules.reason(reason); state=action==Action.CANCEL?State.CANCELLED:State.DISPUTED;
            }
            store.decide(w,id,state,action==Action.CANCEL?null:caller,event); change(w,"SETTLEMENT_"+state,id,s.version()+1,reason);
            return id;
        });
        return detail(w,id);
    }
    public Reversal requestReversal(UUID w,UUID id,Reason input,RequestCommand cmd) {
        UUID rid=house.execute(w,"SETTLEMENT_REVERSE",cmd,()->house.household(w,true),()->{
            UUID caller=me(w,true); var s=store.get(w,id); requireParty(s.party(caller)); EntityTags.check(cmd.etag(),s.version());
            requireState(s.status()==State.CONFIRMED && store.latest(w,id).stream().noneMatch(r->r.status()==State.PROPOSED));
            activeAdult(w,s.fromParticipantId()); activeAdult(w,s.toParticipantId());
            String reason=LedgerRules.reason(input.reason()); UUID request=UUID.randomUUID();
            store.requestReversal(w,request,id,caller,reason); change(w,"REVERSAL_REQUESTED",id,s.version()+1,reason); return request;
        });
        return reversal(w,rid);
    }
    private Reversal reversal(UUID w,UUID id) {
        return house.tx.execute(tx->{house.household(w,false); return store.reversal(w,id);});
    }
    public Reversal decideReversal(UUID w,UUID id,ReversalDecision input,RequestCommand cmd) {
        house.execute(w,"SETTLEMENT_REVERSE_DECIDE",cmd,()->house.household(w,true),()->{
            UUID caller=me(w,true); var r=store.reversal(w,id); var s=store.get(w,r.settlementId());
            requireParty(s.party(caller) && !caller.equals(r.requestedBy())); EntityTags.check(cmd.etag(),r.version());
            requireState(r.status()==State.PROPOSED && s.status()==State.CONFIRMED);
            boolean confirm=input.decision()==Decision.CONFIRM; String reason=confirm?r.reason():LedgerRules.reason(input.reason());
            UUID event=null;
            if(confirm) {
                activeAdult(w,s.fromParticipantId()); activeAdult(w,s.toParticipantId());
                event=post(w,s,cmd,true,reason).eventId(); house.store.detachShared(w,s.eventId(),house.actor());
            }
            store.decideReversal(w,id,confirm?State.CONFIRMED:State.DISPUTED,caller,event);
            store.decide(w,s.id(),confirm?State.REVERSED:State.CONFIRMED,null,null);
            change(w,confirm?"REVERSAL_CONFIRMED":"REVERSAL_DISPUTED",s.id(),s.version()+1,reason); return id;
        });
        return reversal(w,id);
    }
}
