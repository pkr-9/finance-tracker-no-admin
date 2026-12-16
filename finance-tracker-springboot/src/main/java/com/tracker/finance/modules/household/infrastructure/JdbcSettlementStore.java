package com.tracker.finance.modules.household.infrastructure;

import static com.tracker.finance.modules.household.application.SettlementViews.*;
import com.tracker.finance.modules.household.application.SettlementStore;
import com.tracker.finance.modules.ledger.application.LedgerWriter.Written;
import com.tracker.finance.modules.workspace.application.FinancialExitPolicy.Blocker;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class JdbcSettlementStore implements SettlementStore {
    private final JdbcTemplate db;
    public JdbcSettlementStore(JdbcTemplate db) { this.db=db; }
    private static final String SELECT = """
        SELECT s.*,fu.display_name from_name,tu.display_name to_name FROM settlements s
        JOIN participants f ON f.id=s.from_participant_id JOIN identity_users fu ON fu.id=f.user_id
        JOIN participants t ON t.id=s.to_participant_id JOIN identity_users tu ON tu.id=t.user_id
        WHERE s.workspace_id=?
        """;
    private static UUID id(ResultSet r,String column) throws SQLException { return r.getObject(column,UUID.class); }
    private static <T> T required(List<T> rows) {
        return rows.stream().findFirst().orElseThrow(()->new PlatformException(404,"RESOURCE_NOT_FOUND","This record is unavailable."));
    }
    private Settlement settlement(ResultSet r,int n) throws SQLException {
        return new Settlement(id(r,"id"),id(r,"from_participant_id"),r.getString("from_name"),id(r,"to_participant_id"),
            r.getString("to_name"),id(r,"proposer_id"),r.getObject("payment_date",LocalDate.class),new Money(r.getBigDecimal("amount")),
            r.getString("note"),State.valueOf(r.getString("state")),id(r,"decided_by"),id(r,"event_id"),r.getLong("version"));
    }
    public Settlement get(UUID w, UUID s) { return required(db.query(SELECT+" AND s.id=?",this::settlement,w,s)); }
    public Optional<Settlement> byEvent(UUID w, UUID event) {
        return db.query(SELECT+" AND s.event_id=?",this::settlement,w,event).stream().findFirst();
    }
    public List<Settlement> page(UUID w,State state,UUID before,int count) {
        var args=new ArrayList<Object>(); args.add(w);
        String where="";
        if(state!=null) { where+=" AND s.state=?"; args.add(state.name()); }
        if(before!=null) {
            where+=" AND (s.created_at,s.id)<(SELECT created_at,id FROM settlements WHERE workspace_id=? AND id=?)";
            args.add(w); args.add(before);
        }
        args.add(count);
        return db.query(SELECT+where+" ORDER BY s.created_at DESC,s.id DESC LIMIT ?",this::settlement,args.toArray());
    }
    private Reversal reversal(ResultSet r,int n) throws SQLException {
        return new Reversal(id(r,"id"),id(r,"settlement_id"),id(r,"requested_by"),r.getString("reason"),
            State.valueOf(r.getString("state")),id(r,"decided_by"),r.getLong("version"));
    }
    public Reversal reversal(UUID w,UUID id) {
        return required(db.query("SELECT * FROM settlement_reversals WHERE workspace_id=? AND id=?",this::reversal,w,id));
    }
    public Optional<Reversal> latest(UUID w,UUID s) {
        return db.query("SELECT * FROM settlement_reversals WHERE workspace_id=? AND settlement_id=? ORDER BY created_at DESC,id DESC LIMIT 1",this::reversal,w,s).stream().findFirst();
    }
    public void propose(UUID w,UUID id,UUID proposer,Proposal p,LocalDate date) {
        db.update("""
            INSERT INTO settlements(id,workspace_id,from_participant_id,to_participant_id,proposer_id,payment_date,amount,note)
            VALUES(?,?,?,?,?,?,?,?)
            """,id,w,p.fromParticipantId(),p.toParticipantId(),proposer,date,p.amount().value(),p.note());
    }
    public void decide(UUID w,UUID id,State state,UUID decider,UUID event) {
        db.update("""
            UPDATE settlements SET state=?,decided_by=coalesce(decided_by,?),event_id=coalesce(event_id,?),version=version+1
            WHERE workspace_id=? AND id=?
            """,state.name(),decider,event,w,id);
    }
    public void requestReversal(UUID w,UUID id,UUID s,UUID requester,String reason) {
        db.update("INSERT INTO settlement_reversals(id,workspace_id,settlement_id,requested_by,reason) VALUES(?,?,?,?,?)",id,w,s,requester,reason);
        db.update("UPDATE settlements SET version=version+1 WHERE workspace_id=? AND id=?",w,s);
    }
    public void decideReversal(UUID w,UUID id,State state,UUID decider,UUID event) {
        db.update("UPDATE settlement_reversals SET state=?,decided_by=?,event_id=?,version=version+1 WHERE workspace_id=? AND id=?",state.name(),decider,event,w,id);
    }
    public void recordObligations(Written entry,Settlement s,boolean reversal) {
        Money from=reversal?s.amount().negate():s.amount();
        String reason=reversal?"Confirmed settlement reversal":"Confirmed settlement";
        String insert="INSERT INTO obligation_entries(id,workspace_id,event_id,revision_id,participant_id,signed_amount,reason) VALUES(gen_random_uuid(),?,?,?,?,?,?)";
        db.update(insert,entry.workspaceId(),entry.eventId(),entry.revisionId(),s.fromParticipantId(),from.value(),reason);
        db.update(insert,entry.workspaceId(),entry.eventId(),entry.revisionId(),s.toParticipantId(),from.negate().value(),reason);
    }
    public void recordChange(UUID w,UUID actor,String action,UUID subject,String reason) {
        db.update("INSERT INTO household_changes(id,workspace_id,actor_user_id,action,subject_id,reason) VALUES(gen_random_uuid(),?,?,?,?,?)",w,actor,action,subject,reason);
    }
    public Money balance(UUID w,UUID person) {
        return new Money(db.queryForObject("SELECT coalesce(sum(signed_amount),0) FROM obligation_entries WHERE workspace_id=? AND participant_id=?",java.math.BigDecimal.class,w,person));
    }
    public Money balanceThrough(UUID w,UUID person,LocalDate through) {
        return new Money(db.queryForObject("""
            SELECT coalesce(sum(o.signed_amount),0) FROM obligation_entries o JOIN event_revisions r ON r.id=o.revision_id
            LEFT JOIN obligation_entries original ON original.id=o.reversal_of
            LEFT JOIN event_revisions prior ON prior.id=original.revision_id
            WHERE o.workspace_id=? AND o.participant_id=? AND coalesce(prior.effective_date,r.effective_date)<=?
            """,java.math.BigDecimal.class,w,person,through));
    }
    public List<Blocker> exitBlockers(UUID w,UUID person) {
        var blockers=new ArrayList<Blocker>();
        if(balance(w,person).value().signum()!=0) blockers.add(new Blocker("OUTSTANDING_BALANCE",person));
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT exists(SELECT 1 FROM settlements s WHERE workspace_id=? AND ? IN (from_participant_id,to_participant_id)
              AND (state IN ('PROPOSED','DISPUTED') OR EXISTS(SELECT 1 FROM settlement_reversals r WHERE r.settlement_id=s.id AND r.state='PROPOSED')))
            """,Boolean.class,w,person))) blockers.add(new Blocker("PENDING_SETTLEMENT",person));
        if(Boolean.TRUE.equals(db.queryForObject("SELECT exists(SELECT 1 FROM participants WHERE workspace_id=? AND responsible_participant_id=? AND active)",Boolean.class,w,person)))
            blockers.add(new Blocker("DEPENDENT_RESPONSIBILITY",person));
        return List.copyOf(blockers);
    }
    public long membershipVersion(UUID w,UUID actor) {
        return db.queryForObject("SELECT version FROM memberships WHERE workspace_id=? AND user_id=? AND status='ACTIVE'",Long.class,w,actor);
    }
    public void detachDepartingFunding(UUID w,UUID owner,UUID actor) {
        db.update("""
          WITH detached AS (UPDATE funding_links SET detached_at=current_timestamp,version=version+1
            WHERE household_workspace_id=? AND owner_user_id=? AND detached_at IS NULL RETURNING id)
          INSERT INTO funding_link_history(id,link_id,action,actor_user_id) SELECT gen_random_uuid(),id,'MEMBER_EXIT',? FROM detached
          """,w,owner,actor);
    }
    public List<HistoryEntry> history(UUID w,Instant time,UUID after,int count) {
        return db.query("""
            SELECT h.*,u.display_name,coalesce(h.description,p.alias,member.display_name) shared_description
            FROM area_history h JOIN identity_users u ON u.id=h.actor_id
            LEFT JOIN participants p ON p.workspace_id=h.workspace_id AND p.id=h.subject_id
                AND h.action IN ('MEMBER_LEFT','MEMBER_REMOVED','INVITATION_ACCEPTED',
                    'DEPENDENT_CREATED','DEPENDENT_UPDATED','DEPENDENT_ARCHIVED')
            LEFT JOIN identity_users member ON member.id=p.user_id
            WHERE h.workspace_id=? AND (cast(? as timestamptz) IS NULL OR (h.recorded_at,h.id)<(?,?))
            ORDER BY h.recorded_at DESC,h.id DESC LIMIT ?
            """,(r,n)->new HistoryEntry(id(r,"id"),r.getTimestamp("recorded_at").toInstant(),r.getString("display_name"),
            r.getString("action"),id(r,"subject_id"),r.getString("shared_description"),r.getString("reason")),w,time==null?null:Timestamp.from(time),time==null?null:Timestamp.from(time),after,count);
    }
    public List<StatementRow> statement(UUID w,UUID person,UUID before,int count) {
        return db.query("""
            SELECT r.id,r.effective_date,r.kind,r.revision_no,
              (CASE WHEN r.kind='HOUSEHOLD_REFUND' THEN -1 ELSE 1 END) *
              (CASE WHEN e.state='VOIDED' AND e.current_revision_id=r.id THEN 0 ELSE coalesce(now_share.amount,0) END-coalesce(old_share.amount,0)) AS share_change,
              coalesce(ob.amount,0) AS balance_change
            FROM event_revisions r JOIN financial_events e ON e.id=r.event_id
            LEFT JOIN event_revisions prev ON prev.event_id=r.event_id AND prev.revision_no=r.revision_no-1
            LEFT JOIN LATERAL (SELECT sum(amount) amount FROM household_shares WHERE revision_id=r.id AND responsible_adult_id=?) now_share ON true
            LEFT JOIN LATERAL (SELECT sum(amount) amount FROM household_shares WHERE revision_id=prev.id AND responsible_adult_id=?) old_share ON true
            LEFT JOIN LATERAL (SELECT sum(signed_amount) amount FROM obligation_entries WHERE revision_id=r.id AND participant_id=?) ob ON true
            WHERE r.workspace_id=? AND (now_share.amount IS NOT NULL OR old_share.amount IS NOT NULL OR ob.amount IS NOT NULL)
              AND (cast(? as uuid) IS NULL OR (r.recorded_at,r.id)<(SELECT recorded_at,id FROM event_revisions WHERE workspace_id=? AND id=?))
            ORDER BY r.recorded_at DESC,r.id DESC LIMIT ?
            """,(r,n)->new StatementRow(id(r,"id"),r.getObject("effective_date",LocalDate.class),r.getString("kind"),r.getLong("revision_no"),
            new Money(r.getBigDecimal("share_change")),new Money(r.getBigDecimal("balance_change"))),person,person,person,w,before,w,before,count);
    }
}
