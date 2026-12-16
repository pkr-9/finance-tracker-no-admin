package com.tracker.finance.modules.household.infrastructure;

import com.tracker.finance.modules.household.application.*;
import com.tracker.finance.modules.household.application.HouseholdViews.Balance;
import com.tracker.finance.modules.ledger.application.SharedFinancialDetails.*;
import com.tracker.finance.modules.ledger.application.LedgerWriter.Written;
import com.tracker.finance.modules.ledger.application.TransactionViews.PostingView;
import com.tracker.finance.modules.platform.application.CommandExecutor;
import com.tracker.finance.shared.errors.PlatformException;
import com.tracker.finance.shared.money.Money;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public final class JdbcHouseholdStore implements HouseholdStore {
    private final JdbcTemplate jdbc;
    public JdbcHouseholdStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static PlatformException missing() { return new PlatformException(404,"RESOURCE_NOT_FOUND","This resource is not available."); }
    private static <T> T one(List<T> rows) { if (rows.isEmpty()) throw missing(); return rows.getFirst(); }
    private static Money money(BigDecimal amount) { return new Money(amount); }
    private void transaction() { CommandExecutor.requireTransaction(); }
    @Override public String timezone(UUID w) { transaction(); return jdbc.queryForObject("select timezone from workspaces where id=?",String.class,w); }
    @Override public String workspaceName(UUID w) { transaction(); return jdbc.queryForObject("select name from workspaces where id=?",String.class,w); }
    @Override public Person person(UUID w,UUID id) {
        transaction();return one(jdbc.query("""
            select p.*,coalesce(p.alias,u.display_name,'Former member') as name,
            (p.active and (p.kind='DEPENDENT' or (m.status='ACTIVE' and u.status='ACTIVE'))) as usable
            from participants p left join identity_users u on u.id=p.user_id
            left join memberships m on m.workspace_id=p.workspace_id and m.user_id=p.user_id
            where p.workspace_id=? and p.id=?
            """,(r,n)->new Person(id,r.getObject("user_id",UUID.class),r.getString("kind"),r.getString("name"),r.getObject("responsible_participant_id",UUID.class),r.getBoolean("usable")),w,id));
    }
    @Override public Person ownParticipant(UUID w,UUID actor) {
        transaction();return person(w,one(jdbc.queryForList("select id from participants where workspace_id=? and user_id=?",UUID.class,w,actor)));
    }
    @Override public Account account(UUID w,UUID id) {
        transaction();return one(jdbc.query("select * from accounts where workspace_id=? and id=?",(r,n)->new Account(id,r.getString("name"),r.getBoolean("archived"),r.getObject("opening_date",LocalDate.class)),w,id));
    }
    @Override public Category category(UUID w,UUID id) {
        transaction();return one(jdbc.query("select * from categories where workspace_id=? and id=?",(r,n)->new Category(id,r.getString("applicable_type"),r.getBoolean("archived")),w,id));
    }
    @Override public Event event(UUID w,UUID id) {
        transaction();return one(jdbc.query("""
            select e.*,r.effective_date,r.title,r.notes,r.amount,
            (select f.category_id from report_effects f where f.revision_id=r.id and f.reversal_of is null limit 1) as category_id
            from financial_events e join event_revisions r on r.id=e.current_revision_id
            where e.workspace_id=? and e.id=? for update of e
            """,(r,n)->new Event(id,w,r.getObject("current_revision_id",UUID.class),r.getObject("creator_user_id",UUID.class),r.getString("kind"),r.getString("state"),r.getLong("version"),r.getObject("effective_date",LocalDate.class),r.getString("title"),r.getString("notes"),money(r.getBigDecimal("amount")),r.getObject("category_id",UUID.class),postings(r.getObject("current_revision_id",UUID.class))),w,id));
    }
    private List<PostingView> postings(UUID revision) {
        return jdbc.query("select p.*,a.name from account_postings p join accounts a on a.id=p.account_id where p.revision_id=? and p.reversal_of is null order by p.id",(r,n)->new PostingView(r.getObject("account_id",UUID.class),r.getString("name"),money(r.getBigDecimal("signed_amount")),r.getObject("effective_date",LocalDate.class),false),revision);
    }
    private String personName(UUID w,UUID id) { return person(w,id).name(); }
    @Override public Allocation allocation(UUID w,UUID event,UUID revision) {
        transaction();var roots=jdbc.queryForList("select * from household_event_data where workspace_id=? and event_id=? and revision_id=?",w,event,revision);
        if(roots.isEmpty())return null;
        var root=roots.getFirst();
        var payers=jdbc.query("select * from household_payers where workspace_id=? and revision_id=? order by id",(r,n)->{
            UUID person=r.getObject("participant_id",UUID.class),account=r.getObject("shared_account_id",UUID.class);
            return new Payer(r.getObject("id",UUID.class),person,account,person!=null?personName(w,person):account(w,account).name(),money(r.getBigDecimal("amount")),r.getObject("original_payer_row_id",UUID.class));
        },w,revision);
        var shares=jdbc.query("select * from household_shares where workspace_id=? and revision_id=? order by participant_id",(r,n)->{
            UUID person=r.getObject("participant_id",UUID.class),adult=r.getObject("responsible_adult_id",UUID.class);
            return new Share(person,personName(w,person),adult,personName(w,adult),money(r.getBigDecimal("amount")),r.getString("percent"));
        },w,revision);
        var obligations=jdbc.query("select participant_id,sum(signed_amount) as amount from obligation_entries where workspace_id=? and revision_id=? group by participant_id order by participant_id",(r,n)->new Obligation(r.getObject("participant_id",UUID.class),personName(w,r.getObject("participant_id",UUID.class)),money(r.getBigDecimal("amount"))),w,revision);
        boolean purchase="HOUSEHOLD_EXPENSE".equals(root.get("kind"));
        return new Allocation((String)root.get("kind"),(String)root.get("method"),payers,shares,obligations,(UUID)root.get("original_event_id"),(UUID)root.get("contributor_id"),(UUID)root.get("dependent_id"),purchase?refundedPayers(w,event):Map.of(),purchase?refundedShares(w,event):Map.of());
    }
    @Override public void save(Written v,String kind,String method,UUID original,UUID contributor,UUID dependent,List<Payer> payers,List<Share> shares,Map<UUID,Money> obligations,String reason) {
        transaction();jdbc.update("insert into household_event_data(workspace_id,event_id,revision_id,kind,method,original_event_id,contributor_id,dependent_id) values(?,?,?,?,?,?,?,?)",v.workspaceId(),v.eventId(),v.revisionId(),kind,method,original,contributor,dependent);
        for(var p:payers)jdbc.update("insert into household_payers(id,workspace_id,event_id,revision_id,participant_id,shared_account_id,amount,original_payer_row_id) values(?,?,?,?,?,?,?,?)",p.id(),v.workspaceId(),v.eventId(),v.revisionId(),p.participantId(),p.sharedAccountId(),p.amount().value(),p.originalPayerRowId());
        for(var s:shares)jdbc.update("insert into household_shares(workspace_id,event_id,revision_id,participant_id,responsible_adult_id,amount,percent) values(?,?,?,?,?,?,?)",v.workspaceId(),v.eventId(),v.revisionId(),s.participantId(),s.responsibleAdultId(),s.amount().value(),s.percent());
        obligations.forEach((id,amount)->jdbc.update("insert into obligation_entries(id,workspace_id,event_id,revision_id,participant_id,signed_amount,reason) values(?,?,?,?,?,?,?)",UUID.randomUUID(),v.workspaceId(),v.eventId(),v.revisionId(),id,amount.value(),reason));
    }
    @Override public void reverseObligations(UUID w,UUID event,UUID old,UUID revision,String reason) {
        transaction();jdbc.update("insert into obligation_entries(id,workspace_id,event_id,revision_id,participant_id,signed_amount,reason,reversal_of) select gen_random_uuid(),workspace_id,event_id,?,participant_id,-signed_amount,?,id from obligation_entries where workspace_id=? and event_id=? and revision_id=? and reversal_of is null",revision,reason,w,event,old);
    }
    @Override public List<Balance> balances(UUID w) {
        transaction();return jdbc.query("select p.id,coalesce(u.display_name,'Former member') as display_name,p.active,coalesce(sum(o.signed_amount),0) as amount from participants p left join identity_users u on u.id=p.user_id left join obligation_entries o on o.workspace_id=p.workspace_id and o.participant_id=p.id where p.workspace_id=? and p.kind='ADULT' group by p.id,u.display_name order by p.id",(r,n)->new Balance(r.getObject("id",UUID.class),r.getString("display_name"),r.getBoolean("active"),money(r.getBigDecimal("amount"))),w);
    }
    @Override public Map<UUID,Money> refundedPayers(UUID w,UUID purchase) {
        transaction();var result=new HashMap<UUID,Money>();jdbc.query("select p.original_payer_row_id,sum(p.amount) as amount from household_payers p join household_event_data d on d.revision_id=p.revision_id join financial_events e on e.current_revision_id=d.revision_id where d.workspace_id=? and d.original_event_id=? and e.state='POSTED' group by p.original_payer_row_id",r->{result.put(r.getObject("original_payer_row_id",UUID.class),money(r.getBigDecimal("amount")));},w,purchase);return result;
    }
    @Override public Map<UUID,Money> refundedShares(UUID w,UUID purchase) {
        transaction();var result=new HashMap<UUID,Money>();jdbc.query("select s.participant_id,sum(s.amount) as amount from household_shares s join household_event_data d on d.revision_id=s.revision_id join financial_events e on e.current_revision_id=d.revision_id where d.workspace_id=? and d.original_event_id=? and e.state='POSTED' group by s.participant_id",r->{result.put(r.getObject("participant_id",UUID.class),money(r.getBigDecimal("amount")));},w,purchase);return result;
    }
    @Override public void refundLink(UUID w,UUID refund,UUID purchase) { transaction();jdbc.update("insert into event_links(workspace_id,source_event_id,target_event_id,link_type,operation_group_id) values(?,?,?,'REFUND_OF',?)",w,refund,purchase,UUID.randomUUID()); }
    @Override public boolean hasLaterRefund(UUID w,UUID refund) {
        transaction();return jdbc.queryForObject("select exists(select 1 from event_links base join financial_events original on original.id=base.source_event_id join event_links later on later.workspace_id=base.workspace_id and later.target_event_id=base.target_event_id and later.link_type='REFUND_OF' join financial_events e on e.id=later.source_event_id where base.workspace_id=? and base.source_event_id=? and base.link_type='REFUND_OF' and e.state='POSTED' and (e.created_at,e.id)>(original.created_at,original.id))",Boolean.class,w,refund);
    }
    @Override public UUID contributor(UUID w,UUID event) { transaction();return jdbc.queryForObject("select d.contributor_id from household_event_data d join financial_events e on e.current_revision_id=d.revision_id where d.workspace_id=? and d.event_id=?",UUID.class,w,event); }
    private Link link(java.sql.ResultSet r,int n)throws java.sql.SQLException { return new Link(r.getObject("id",UUID.class),r.getObject("household_workspace_id",UUID.class),r.getObject("household_event_id",UUID.class),r.getObject("payer_row_id",UUID.class),r.getObject("private_workspace_id",UUID.class),r.getObject("private_event_id",UUID.class),r.getObject("owner_user_id",UUID.class),money(r.getBigDecimal("amount")),r.getString("direction"),r.getLong("version"),r.getObject("detached_at")!=null); }
    @Override public List<Link> ownLinks(UUID w,UUID event,UUID actor) { transaction();return jdbc.query("select * from funding_links where household_workspace_id=? and household_event_id=? and owner_user_id=? and detached_at is null order by id",this::link,w,event,actor); }
    @Override public Link ownedLink(UUID w,UUID event,UUID actor,UUID id) { transaction();return one(jdbc.query("select * from funding_links where household_workspace_id=? and household_event_id=? and owner_user_id=? and id=? for update",this::link,w,event,actor,id)); }
    @Override public boolean linkedPrivate(UUID w,UUID event) { transaction();return jdbc.queryForObject("select exists(select 1 from funding_links where private_workspace_id=? and private_event_id=? and detached_at is null)",Boolean.class,w,event); }
    @Override public void insertLink(Link l,UUID actor) {
        transaction();jdbc.update("insert into funding_links(id,household_workspace_id,household_event_id,payer_row_id,private_workspace_id,private_event_id,owner_user_id,amount,direction) values(?,?,?,?,?,?,?,?,?)",l.id(),l.householdWorkspace(),l.householdEvent(),l.payer(),l.privateWorkspace(),l.privateEvent(),l.owner(),l.amount().value(),l.direction());
        jdbc.update("insert into funding_link_history(id,link_id,action,actor_user_id) values(?,?,'LINKED',?)",UUID.randomUUID(),l.id(),actor);
    }
    @Override public void detach(Link l,UUID actor,String action) {
        transaction();if(l.detached())return;
        jdbc.update("update funding_links set detached_at=current_timestamp,version=version+1 where id=? and detached_at is null",l.id());
        jdbc.update("insert into funding_link_history(id,link_id,action,actor_user_id) values(?,?,?,?)",UUID.randomUUID(),l.id(),action,actor);
    }
    @Override public void detachShared(UUID w,UUID event,UUID actor) {
        transaction();jdbc.query("select * from funding_links where household_workspace_id=? and household_event_id=? and detached_at is null order by id for update",this::link,w,event).forEach(l->detach(l,actor,"SHARED_CHANGED"));
    }
    @Override public List<UUID> memberHouseholds(UUID actor) { transaction();return jdbc.queryForList("select w.id from workspaces w join memberships m on m.workspace_id=w.id where m.user_id=? and m.status='ACTIVE' and w.kind='HOUSEHOLD' and w.status<>'CLOSED' order by w.id",UUID.class,actor); }
    @Override public Money ownConsumption(UUID w,UUID actor,LocalDate from,LocalDate to) {
        transaction();return money(jdbc.queryForObject("""
            select coalesce(sum(case when d.kind='HOUSEHOLD_REFUND' then -s.amount else s.amount end),0)
            from household_shares s join household_event_data d on d.revision_id=s.revision_id
            join financial_events e on e.current_revision_id=d.revision_id and e.state='POSTED'
            join event_revisions r on r.id=d.revision_id join participants p on p.workspace_id=s.workspace_id and p.id=s.responsible_adult_id
            where s.workspace_id=? and p.user_id=? and r.effective_date between ? and ?
            """,BigDecimal.class,w,actor,from,to));
    }
}
