package com.tracker.finance.modules.freelance.infrastructure;

import com.tracker.finance.modules.platform.application.RetentionContributor;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** M18 calls this before deleting the owner's ledger and workspace. Each batch commits
 * independently. Draft invoices are private financial records, with the same lifetime
 * as open invoices. Unsaved receipt drafts exist only in the current browser form. */
@Component
public final class FreelanceRetention implements RetentionContributor {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    public FreelanceRetention(JdbcTemplate db,PlatformTransactionManager manager){this.db=db;tx=new TransactionTemplate(manager);}
    public String module(){return "FREELANCE";}
    public int expireBefore(Instant cutoff,int batchSize){return 0;}
    public boolean purgePrivateData(UUID userId,int batchSize){
        if(batchSize<1 || batchSize>1000)throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        return Boolean.TRUE.equals(tx.execute(status->{
            var states=db.queryForList("select status from identity_users where id=? for update",String.class,userId);
            if(states.isEmpty())return true;
            if(!states.getFirst().equals("DELETING"))throw new IllegalStateException("Private purge requires a deleting identity");
            int left=batchSize;
            for(String table:new String[]{"business_changes","tax_planned_payments","tax_payments","tax_plans","equipment_records","business_classifications","receipt_claim_allocations","reimbursement_claims","receipt_invoice_allocations","invoice_changes","receipt_revisions","freelance_receipts","invoices","freelance_clients"}){
                // A receipt's current header is removed by cascade with the root within the same commit.
                String keepCurrent=table.equals("receipt_revisions") ?
                    " and not exists(select 1 from freelance_receipts r where r.event_id=t.event_id and r.version=t.version)" : "";
                String sql="delete from "+table+" where ctid in (select t.ctid from "+table+
                    " t join workspaces w on w.id=t.workspace_id where w.owner_user_id=? and w.kind='FREELANCE'"+keepCurrent+
                    " order by t.ctid limit ? for update of t)";
                left-=db.update(sql,userId,left);
                if(left==0)return false;
            }
            return true;
        }));
    }
}
