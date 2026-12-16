package com.tracker.finance.modules.household.application;

import com.tracker.finance.modules.workspace.application.FinancialExitPolicy;
import com.tracker.finance.shared.identifiers.*;
import static com.tracker.finance.modules.household.application.SettlementViews.*;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public final class HouseholdHistoryService implements FinancialExitPolicy {
    private final HouseholdService house;
    private final SettlementStore store;
    private final ObjectProvider<CursorCodec> cursors;
    public HouseholdHistoryService(HouseholdService house,SettlementStore store,ObjectProvider<CursorCodec> cursors) {
        this.house=house; this.store=store; this.cursors=cursors;
    }
    public HistoryPage history(UUID w,Integer limit,String cursor) {
        return house.tx.execute(tx->{
            var grant=house.access.requireMember(w);
            int size=CursorCodec.limit(limit); String scope="area-history:"+w+":"+grant.actorId();
            String[] key=cursor==null?null:cursors.getObject().decode(scope,cursor).split("/",2);
            var rows=store.history(w,key==null?null:Instant.parse(key[0]),key==null?null:Identifiers.uuid(key[1]),size+1);
            var items=rows.stream().limit(size).toList();
            String next=rows.size()>size?cursors.getObject().encode(scope,items.getLast().recordedAt()+"/"+items.getLast().id()):null;
            return new HistoryPage(items,next);
        });
    }
    public Statement statement(UUID w,Integer limit,String cursor) {
        return house.tx.execute(tx->{
            var grant=house.household(w,false); UUID me=house.store.ownParticipant(w,grant.actorId()).id();
            int size=CursorCodec.limit(limit); String scope="my-statement:"+w+":"+me;
            UUID before=cursor==null?null:Identifiers.uuid(cursors.getObject().decode(scope,cursor));
            var rows=store.statement(w,me,before,size+1); var items=rows.stream().limit(size).toList();
            var blockers=new ArrayList<>(blockers(w,me));
            if("OWNER".equals(grant.role())) blockers.add(new Blocker("TRANSFER_OWNERSHIP",me));
            return new Statement(me,store.membershipVersion(w,grant.actorId()),store.balance(w,me),List.copyOf(blockers),items,
                rows.size()>size?cursors.getObject().encode(scope,items.getLast().id().toString()):null);
        });
    }
    @Override public List<Blocker> blockers(UUID w,UUID person) { return store.exitBlockers(w,person); }
    @Override public void departing(UUID w,UUID user,UUID person,UUID actor,String action,String reason) {
        store.detachDepartingFunding(w,user,actor);
        store.recordChange(w,actor,action,person,reason);
    }
}
