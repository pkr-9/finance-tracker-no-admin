package com.tracker.finance.modules.ledger.infrastructure;
import com.tracker.finance.modules.ledger.application.FinancialReferencePolicy;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public final class LedgerReferencePolicy implements FinancialReferencePolicy {
    private final JdbcTemplate jdbc;
    public LedgerReferencePolicy(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Override public List<Blocker> blockers(UUID w,UUID event,Action action){
        var links=jdbc.queryForList("""
            select l.link_type,l.source_event_id,e.state from event_links l join financial_events e on e.id=l.source_event_id
            where l.workspace_id=? and (l.source_event_id=? or l.target_event_id=?)
            """,w,event,event);
        List<Blocker> result=new ArrayList<>();
        for(var link:links){
            if("REFUND_OF".equals(link.get("link_type"))){
                if(action==Action.REFUND||event.equals(link.get("source_event_id"))||"VOIDED".equals(link.get("state")))continue;
                result.add(new Blocker("ACTIVE_REFUNDS","Void the linked refunds before correcting or voiding the purchase."));
            }else result.add(new Blocker("SPECIALIZED_LINK","Use the linked feature to review this change first."));
        }return List.copyOf(result);
    }
}
