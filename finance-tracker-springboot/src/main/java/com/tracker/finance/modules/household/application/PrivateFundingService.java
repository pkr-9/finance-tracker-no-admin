package com.tracker.finance.modules.household.application;

import static com.tracker.finance.modules.household.application.HouseholdViews.*;
import static com.tracker.finance.modules.household.domain.HouseholdMath.zero;
import static com.tracker.finance.modules.ledger.application.LedgerWriter.*;
import com.tracker.finance.modules.ledger.application.FinancialReferencePolicy;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.modules.platform.domain.ResourceReference;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.identifiers.*;
import com.tracker.finance.shared.money.Money;
import java.util.*;
import org.springframework.stereotype.Service;

/** The only public surface for private-to-shared bridges; every read is scoped to its owner. */
@Service
public final class PrivateFundingService {
    private final HouseholdService house;
    private final SettlementStore settlements;
    public PrivateFundingService(HouseholdService house,SettlementStore settlements) { this.house=house; this.settlements=settlements; }
    private void authorize(UUID w,UUID privateArea) {
        if(w.equals(privateArea))throw PlatformException.invalid("PRIVATE_FUNDING_REQUIRED");
        for(UUID area:List.of(w,privateArea).stream().sorted().toList()) {
            if(area.equals(w))house.household(w,true);
            else if("HOUSEHOLD".equals(house.access.requireOwner(area).kind()))throw PlatformException.invalid("PRIVATE_FUNDING_REQUIRED");
        }
    }
    private FundingLink view(HouseholdStore.Link l) {
        house.access.requireOwner(l.privateWorkspace());var event=house.store.event(l.privateWorkspace(),l.privateEvent());
        return new FundingLink(l.id(),l.householdEvent(),l.privateWorkspace(),l.privateEvent(),event.postings().getFirst().accountName(),l.amount(),l.version());
    }
    public MyFunding get(UUID w,UUID event) {
        return house.tx.execute(s->{house.household(w,false);house.store.event(w,event);return new MyFunding(house.store.ownLinks(w,event,house.actor()).stream().map(this::view).toList());});
    }
    private record Entitlement(Money amount,boolean incoming) {}
    private Entitlement eligible(UUID w,HouseholdStore.Event event,UUID payer) {
        house.active(event);var me=house.store.ownParticipant(w,house.actor());
        if(event.kind().equals("SETTLEMENT")) {
            var payment=settlements.byEvent(w,event.id()).orElseThrow(()->HouseholdService.conflict("SETTLEMENT_NOT_AVAILABLE"));
            if(payer!=null || payment.status()!=SettlementViews.State.CONFIRMED || !payment.party(me.id()))throw PlatformException.invalid("OWN_SETTLEMENT_REQUIRED");
            return new Entitlement(payment.amount(),payment.toParticipantId().equals(me.id()));
        }
        if(event.kind().equals("CONTRIBUTION")) {
            if(payer!=null||!me.id().equals(house.store.contributor(w,event.id())))throw PlatformException.invalid("OWN_PAYER_REQUIRED");return new Entitlement(event.amount(),false);
        }
        if(!Set.of("HOUSEHOLD_EXPENSE","HOUSEHOLD_REFUND").contains(event.kind()))throw PlatformException.invalid("FUNDING_NOT_AVAILABLE");
        var row=house.store.allocation(w,event.id(),event.revision()).payers().stream().filter(p->p.id().equals(payer)&&me.id().equals(p.participantId())).findFirst()
            .orElseThrow(()->PlatformException.invalid("OWN_PAYER_REQUIRED"));return new Entitlement(row.amount(),event.kind().equals("HOUSEHOLD_REFUND"));
    }
    public FundingLink link(UUID w,UUID eventId,LinkFunding body,RequestCommand command) {
        UUID id=house.execute(w,"HOUSE_FUNDING_LINK",command,()->authorize(w,body.privateWorkspaceId()),()->{
            if((body.existingEventId()==null)==(body.newPayment()==null))throw PlatformException.invalid("CHOOSE_ONE_PAYMENT");
            var shared=house.store.event(w,eventId);var entitlement=eligible(w,shared,body.payerRowId());Money maximum=entitlement.amount();
            var links=house.store.ownLinks(w,eventId,house.actor());if(links.size()>=20)throw HouseholdService.conflict("FUNDING_LINK_LIMIT");
            Money already=links.stream().map(HouseholdStore.Link::amount).reduce(zero(),Money::plus);
            boolean incoming=entitlement.incoming();Kind kind=incoming?Kind.FUNDING_IN:Kind.FUNDING_OUT;
            UUID privateEvent;Money amount;
            if(body.newPayment()!=null) {
                var payment=body.newPayment();amount=payment.amount().input(false,false);
                checkRemaining(amount,already,maximum);
                var draft=new Draft(body.privateWorkspaceId(),kind,house.day(body.privateWorkspaceId(),payment.date()),payment.title()==null?"Household funding":payment.title(),null,amount,
                    List.of(new Posting(payment.accountId(),incoming?amount:amount.negate())),List.of());
                privateEvent=house.writer.post(command.key(),"MANUAL",List.of(draft),null).getFirst().eventId();
            } else {
                var existing=house.store.event(body.privateWorkspaceId(),body.existingEventId());house.active(existing);
                if(!Set.of(kind.name(),incoming?"INCOME":"EXPENSE").contains(existing.kind())||existing.postings().size()!=1)
                    throw PlatformException.invalid("FUNDING_EVENT_MISMATCH");
                amount=existing.amount();checkRemaining(amount,already,maximum);
                house.references.requireClear(body.privateWorkspaceId(),existing.id(),FinancialReferencePolicy.Action.CORRECT);
                if(!existing.kind().equals(kind.name())) {
                    var posting=existing.postings().getFirst();
                    var draft=new Draft(body.privateWorkspaceId(),kind,existing.date(),existing.title(),existing.notes(),amount,List.of(new Posting(posting.accountId(),posting.signedAmount())),List.of());
                    house.writer.correct(List.of(new Change(body.privateWorkspaceId(),existing.id(),existing.version(),draft)),"Linked own household funding; cash preserved");
                }
                privateEvent=existing.id();
            }
            var link=new HouseholdStore.Link(UUID.randomUUID(),w,eventId,body.payerRowId(),body.privateWorkspaceId(),privateEvent,house.actor(),amount,incoming?"IN":"OUT",1,false);
            house.store.insertLink(link,house.actor());house.audit.append(house.actor(),"PRIVATE_FUNDING_LINKED",new ResourceReference("FUNDING_LINK",link.id()),UUID.randomUUID());return link.id();
        });
        return house.tx.execute(s->{authorize(w,body.privateWorkspaceId());var link=house.store.ownedLink(w,eventId,house.actor(),id);if(link.detached())throw HouseholdService.conflict("FUNDING_DETACHED");return view(link);});
    }
    private void checkRemaining(Money amount,Money used,Money maximum) {
        if(amount.plus(used).value().compareTo(maximum.value())>0)throw HouseholdService.conflict("FUNDING_EXCEEDS_PAYMENT");
    }
    public void unlink(UUID w,UUID event,UUID id,String etag) {
        house.tx.executeWithoutResult(s->{
            house.household(w,true);var link=house.store.ownedLink(w,event,house.actor(),id);authorize(w,link.privateWorkspace());
            EntityTags.check(etag,link.version());if(link.detached())throw HouseholdService.conflict("FUNDING_DETACHED");
            house.store.detach(link,house.actor(),"UNLINKED");
            house.audit.append(house.actor(),"PRIVATE_FUNDING_UNLINKED",new ResourceReference("FUNDING_LINK",id),UUID.randomUUID());
        });
    }
}
