-- Shared history is immutable; private funding links are never projected into shared DTOs.
CREATE TABLE household_event_data (
    workspace_id uuid NOT NULL, event_id uuid NOT NULL, revision_id uuid PRIMARY KEY,
    kind varchar(24) NOT NULL, method varchar(12), original_event_id uuid,
    contributor_id uuid, dependent_id uuid,
    FOREIGN KEY(workspace_id,event_id,revision_id) REFERENCES event_revisions(workspace_id,event_id,id),
    FOREIGN KEY(workspace_id,original_event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(workspace_id,contributor_id) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,dependent_id) REFERENCES participants(workspace_id,id),
    UNIQUE(workspace_id,event_id,revision_id)
);
CREATE INDEX household_event_lookup ON household_event_data(workspace_id,event_id);
CREATE TABLE household_payers (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, event_id uuid NOT NULL, revision_id uuid NOT NULL,
    participant_id uuid, shared_account_id uuid, amount numeric(19,2) NOT NULL CHECK(amount>0), original_payer_row_id uuid,
    CHECK((participant_id IS NULL)<>(shared_account_id IS NULL)),
    FOREIGN KEY(workspace_id,event_id,revision_id) REFERENCES household_event_data(workspace_id,event_id,revision_id),
    FOREIGN KEY(workspace_id,participant_id) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,shared_account_id) REFERENCES accounts(workspace_id,id),
    UNIQUE(workspace_id,id), FOREIGN KEY(workspace_id,original_payer_row_id) REFERENCES household_payers(workspace_id,id),
    UNIQUE(revision_id,participant_id), UNIQUE(revision_id,shared_account_id)
);
CREATE INDEX household_payer_participant ON household_payers(workspace_id,participant_id,event_id);
CREATE INDEX household_payer_original ON household_payers(original_payer_row_id);
CREATE TABLE household_shares (
    workspace_id uuid NOT NULL, event_id uuid NOT NULL, revision_id uuid NOT NULL,
    participant_id uuid NOT NULL, responsible_adult_id uuid NOT NULL, amount numeric(19,2) NOT NULL CHECK(amount>=0), percent varchar(6),
    PRIMARY KEY(revision_id,participant_id),
    FOREIGN KEY(workspace_id,event_id,revision_id) REFERENCES household_event_data(workspace_id,event_id,revision_id),
    FOREIGN KEY(workspace_id,participant_id) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,responsible_adult_id) REFERENCES participants(workspace_id,id)
);
CREATE INDEX household_share_participant ON household_shares(workspace_id,participant_id,event_id);
CREATE INDEX household_share_responsible ON household_shares(workspace_id,responsible_adult_id,event_id);
CREATE TABLE obligation_entries (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, event_id uuid NOT NULL, revision_id uuid NOT NULL,
    participant_id uuid NOT NULL, signed_amount numeric(19,2) NOT NULL, reason varchar(500) NOT NULL,
    reversal_of uuid UNIQUE, created_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(workspace_id,event_id,revision_id) REFERENCES event_revisions(workspace_id,event_id,id),
    FOREIGN KEY(workspace_id,participant_id) REFERENCES participants(workspace_id,id),
    UNIQUE(workspace_id,id), FOREIGN KEY(workspace_id,reversal_of) REFERENCES obligation_entries(workspace_id,id)
);
CREATE INDEX obligation_balance ON obligation_entries(workspace_id,participant_id);
CREATE INDEX obligation_revision ON obligation_entries(revision_id);
CREATE TABLE funding_links (
    id uuid PRIMARY KEY, household_workspace_id uuid NOT NULL, household_event_id uuid NOT NULL, payer_row_id uuid,
    private_workspace_id uuid NOT NULL, private_event_id uuid NOT NULL, owner_user_id uuid NOT NULL REFERENCES identity_users(id),
    amount numeric(19,2) NOT NULL CHECK(amount>0), direction varchar(3) NOT NULL CHECK(direction IN ('OUT','IN')),
    version bigint NOT NULL DEFAULT 1, created_at timestamptz NOT NULL DEFAULT current_timestamp, detached_at timestamptz,
    FOREIGN KEY(household_workspace_id,household_event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(household_workspace_id,payer_row_id) REFERENCES household_payers(workspace_id,id),
    FOREIGN KEY(private_workspace_id,private_event_id) REFERENCES financial_events(workspace_id,id),
    CHECK(household_workspace_id<>private_workspace_id)
);
CREATE UNIQUE INDEX funding_private_event ON funding_links(private_event_id) WHERE detached_at IS NULL;
CREATE INDEX funding_owner_event ON funding_links(owner_user_id,household_workspace_id,household_event_id);
CREATE INDEX funding_payer ON funding_links(payer_row_id);
CREATE TABLE funding_link_history (
    id uuid PRIMARY KEY, link_id uuid NOT NULL REFERENCES funding_links(id), action varchar(16) NOT NULL,
    actor_user_id uuid NOT NULL REFERENCES identity_users(id), recorded_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE INDEX funding_history_link ON funding_link_history(link_id);
CREATE TRIGGER immutable_household_data BEFORE UPDATE OR DELETE ON household_event_data FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_household_payer BEFORE UPDATE OR DELETE ON household_payers FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_household_share BEFORE UPDATE OR DELETE ON household_shares FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_obligation BEFORE UPDATE OR DELETE ON obligation_entries FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_funding_history BEFORE UPDATE OR DELETE ON funding_link_history FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE FUNCTION check_household_totals() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE root record; allocation record; original record; event_key uuid; payer_total numeric; share_total numeric; obligation_total numeric;
BEGIN
    IF TG_TABLE_NAME='financial_events' THEN event_key=NEW.id; ELSE event_key=NEW.event_id; END IF;
    SELECT e.*,r.amount,r.effective_date INTO root FROM financial_events e JOIN event_revisions r ON r.id=e.current_revision_id WHERE e.id=event_key;
    IF root.kind NOT IN ('HOUSEHOLD_EXPENSE','HOUSEHOLD_REFUND','CONTRIBUTION','ALLOWANCE_TRANSFER') OR root.state='VOIDED' THEN RETURN NULL; END IF;
    SELECT * INTO allocation FROM household_event_data WHERE revision_id=root.current_revision_id;
    IF allocation.revision_id IS NULL OR allocation.kind<>root.kind THEN
        RAISE EXCEPTION 'Shared event requires allocation history' USING ERRCODE='23514'; END IF;
    IF root.kind IN ('HOUSEHOLD_EXPENSE','HOUSEHOLD_REFUND') THEN
        SELECT coalesce(sum(amount),0) INTO payer_total FROM household_payers WHERE revision_id=root.current_revision_id;
        SELECT coalesce(sum(amount),0) INTO share_total FROM household_shares WHERE revision_id=root.current_revision_id;
        IF payer_total<>root.amount OR share_total<>root.amount THEN
            RAISE EXCEPTION 'Shared payer and share totals must equal purchase' USING ERRCODE='23514'; END IF;
        IF EXISTS(
            SELECT account_id FROM (
                SELECT shared_account_id account_id, amount*(CASE WHEN root.kind='HOUSEHOLD_REFUND' THEN 1 ELSE -1 END) amount
                  FROM household_payers WHERE revision_id=root.current_revision_id AND shared_account_id IS NOT NULL
                UNION ALL SELECT account_id,-signed_amount FROM account_postings WHERE revision_id=root.current_revision_id AND reversal_of IS NULL
            ) movements GROUP BY account_id HAVING sum(amount)<>0
        ) THEN RAISE EXCEPTION 'Joint payer amounts must match account movements' USING ERRCODE='23514'; END IF;
        IF EXISTS(SELECT 1 FROM household_payers p JOIN participants a ON a.id=p.participant_id WHERE p.revision_id=root.current_revision_id AND a.kind<>'ADULT')
           OR EXISTS(SELECT 1 FROM household_shares s JOIN participants a ON a.id=s.responsible_adult_id WHERE s.revision_id=root.current_revision_id AND a.kind<>'ADULT') THEN
            RAISE EXCEPTION 'Payers and responsible participants must be adults' USING ERRCODE='23514'; END IF;
    END IF;
    IF root.kind='HOUSEHOLD_REFUND' THEN
        SELECT e.*,r.effective_date INTO original FROM financial_events e JOIN event_revisions r ON r.id=e.current_revision_id
          WHERE e.id=allocation.original_event_id AND e.workspace_id=root.workspace_id;
        IF original.id IS NULL OR original.kind<>'HOUSEHOLD_EXPENSE' OR original.state<>'POSTED' OR root.effective_date<original.effective_date
           OR NOT EXISTS(SELECT 1 FROM event_links WHERE source_event_id=root.id AND target_event_id=original.id AND link_type='REFUND_OF') THEN
            RAISE EXCEPTION 'Shared refund requires its active original purchase' USING ERRCODE='23514'; END IF;
        IF EXISTS(SELECT 1 FROM household_payers p LEFT JOIN household_payers o ON o.id=p.original_payer_row_id
          WHERE p.revision_id=root.current_revision_id AND (o.id IS NULL OR o.revision_id<>original.current_revision_id
            OR p.participant_id IS DISTINCT FROM o.participant_id OR p.shared_account_id IS DISTINCT FROM o.shared_account_id))
          OR EXISTS(SELECT 1 FROM household_shares s LEFT JOIN household_shares o ON o.revision_id=original.current_revision_id AND o.participant_id=s.participant_id
            WHERE s.revision_id=root.current_revision_id AND (o.participant_id IS NULL OR s.responsible_adult_id<>o.responsible_adult_id)) THEN
            RAISE EXCEPTION 'Refund allocations must retain their original sources and responsibility' USING ERRCODE='23514'; END IF;
        IF EXISTS(SELECT p.original_payer_row_id FROM household_payers p JOIN household_event_data d ON d.revision_id=p.revision_id
          JOIN financial_events e ON e.current_revision_id=d.revision_id AND e.state='POSTED'
          JOIN household_payers o ON o.id=p.original_payer_row_id WHERE d.original_event_id=original.id
          GROUP BY p.original_payer_row_id,o.amount HAVING sum(p.amount)>o.amount)
          OR EXISTS(SELECT s.participant_id FROM household_shares s JOIN household_event_data d ON d.revision_id=s.revision_id
            JOIN financial_events e ON e.current_revision_id=d.revision_id AND e.state='POSTED'
            JOIN household_shares o ON o.revision_id=original.current_revision_id AND o.participant_id=s.participant_id
            WHERE d.original_event_id=original.id GROUP BY s.participant_id,o.amount HAVING sum(s.amount)>o.amount) THEN
            RAISE EXCEPTION 'Shared refunds exceed original allocations' USING ERRCODE='23514'; END IF;
    END IF;
    SELECT coalesce(sum(signed_amount),0) INTO obligation_total FROM obligation_entries WHERE revision_id=root.current_revision_id;
    IF obligation_total<>0 THEN RAISE EXCEPTION 'Shared obligations must balance' USING ERRCODE='23514'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER household_totals AFTER INSERT OR UPDATE ON financial_events DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_household_totals();
CREATE CONSTRAINT TRIGGER household_data_totals AFTER INSERT ON household_event_data DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_household_totals();
CREATE CONSTRAINT TRIGGER household_payer_totals AFTER INSERT ON household_payers DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_household_totals();
CREATE CONSTRAINT TRIGGER household_share_totals AFTER INSERT ON household_shares DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_household_totals();
CREATE CONSTRAINT TRIGGER household_obligation_totals AFTER INSERT ON obligation_entries DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_household_totals();
CREATE CONSTRAINT TRIGGER household_posting_totals AFTER INSERT ON account_postings DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_household_totals();
CREATE FUNCTION check_obligation_reversal() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE original record;
BEGIN
    IF NEW.reversal_of IS NULL THEN RETURN NEW; END IF;
    SELECT * INTO original FROM obligation_entries WHERE id=NEW.reversal_of;
    IF original.id IS NULL OR original.reversal_of IS NOT NULL OR original.workspace_id<>NEW.workspace_id OR original.event_id<>NEW.event_id
       OR original.participant_id<>NEW.participant_id OR original.signed_amount<>-NEW.signed_amount THEN
        RAISE EXCEPTION 'Invalid obligation reversal' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER obligation_reversal BEFORE INSERT ON obligation_entries FOR EACH ROW EXECUTE FUNCTION check_obligation_reversal();

CREATE OR REPLACE VIEW ledger_report_contributions AS
SELECT f.workspace_id,f.event_id,f.account_id,f.category_id,f.effective_date,s.report_scope,v.measure,v.amount
FROM ledger_report_effects f CROSS JOIN (VALUES ('AREA'),('ACCOUNT')) s(report_scope)
CROSS JOIN LATERAL (VALUES
    (f.effect_type,f.amount),
    (CASE WHEN f.effect_type IN ('INCOME','CONSUMPTION') THEN 'PERIOD_SURPLUS' END,
     CASE WHEN f.effect_type='INCOME' THEN f.amount ELSE -f.amount END)
) v(measure,amount)
WHERE v.measure IS NOT NULL AND (s.report_scope='AREA' OR f.account_id IS NOT NULL)
UNION ALL
SELECT p.workspace_id,p.event_id,p.account_id,NULL::uuid,p.effective_date,s.report_scope,v.measure,v.amount
FROM ledger_report_movements p CROSS JOIN (VALUES ('AREA'),('ACCOUNT')) s(report_scope)
CROSS JOIN LATERAL (VALUES
    ('NET_CASH_CHANGE',p.amount),
    ('CASH_INFLOW',CASE WHEN p.amount>0 AND (s.report_scope='ACCOUNT' OR p.kind NOT IN ('OPENING','ADJUSTMENT','TRANSFER','TRANSFER_LEG','CONTRIBUTION','ALLOWANCE_TRANSFER','FUNDING_IN','FUNDING_OUT')) THEN p.amount ELSE 0 END),
    ('CASH_OUTFLOW',CASE WHEN p.amount<0 AND (s.report_scope='ACCOUNT' OR p.kind NOT IN ('OPENING','ADJUSTMENT','TRANSFER','TRANSFER_LEG','CONTRIBUTION','ALLOWANCE_TRANSFER','FUNDING_IN','FUNDING_OUT')) THEN -p.amount ELSE 0 END),
    ('OPENING_MOVEMENT',CASE WHEN p.kind='OPENING' THEN p.amount ELSE 0 END),
    ('ADJUSTMENT_MOVEMENT',CASE WHEN p.kind='ADJUSTMENT' THEN p.amount ELSE 0 END),
    ('TRANSFER_MOVEMENT',CASE WHEN p.kind IN ('TRANSFER','TRANSFER_LEG','CONTRIBUTION','ALLOWANCE_TRANSFER','FUNDING_IN','FUNDING_OUT') THEN p.amount ELSE 0 END)
) v(measure,amount) WHERE v.amount<>0;

-- Bounded ledger search contract; includes historical responsibility without private links.
CREATE VIEW ledger_household_participants AS
SELECT workspace_id,event_id,revision_id,participant_id FROM household_payers WHERE participant_id IS NOT NULL
UNION SELECT workspace_id,event_id,revision_id,participant_id FROM household_shares
UNION SELECT workspace_id,event_id,revision_id,responsible_adult_id FROM household_shares
UNION SELECT workspace_id,event_id,revision_id,contributor_id FROM household_event_data WHERE contributor_id IS NOT NULL
UNION SELECT workspace_id,event_id,revision_id,dependent_id FROM household_event_data WHERE dependent_id IS NOT NULL;
