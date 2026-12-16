CREATE TABLE settlements (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    from_participant_id uuid NOT NULL, to_participant_id uuid NOT NULL, proposer_id uuid NOT NULL,
    payment_date date NOT NULL, amount numeric(19,2) NOT NULL CHECK(amount>0), note varchar(500),
    state varchar(12) NOT NULL DEFAULT 'PROPOSED', decided_by uuid, event_id uuid UNIQUE,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(workspace_id,id),
    FOREIGN KEY(workspace_id,from_participant_id) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,to_participant_id) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id),
    CHECK(from_participant_id<>to_participant_id AND proposer_id IN (from_participant_id,to_participant_id)),
    CHECK(decided_by IS NULL OR (decided_by IN (from_participant_id,to_participant_id) AND decided_by<>proposer_id)),
    CHECK(state IN ('PROPOSED','DISPUTED','CONFIRMED','CANCELLED','REVERSED')),
    CHECK((state IN ('CONFIRMED','REVERSED'))=(event_id IS NOT NULL)),
    CHECK(state NOT IN ('CONFIRMED','REVERSED','DISPUTED') OR decided_by IS NOT NULL)
);
CREATE INDEX settlements_page ON settlements(workspace_id,created_at DESC,id DESC);
CREATE INDEX settlements_pending ON settlements(workspace_id,state) WHERE state IN ('PROPOSED','DISPUTED');
CREATE TABLE settlement_reversals (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, settlement_id uuid NOT NULL,
    requested_by uuid NOT NULL, reason varchar(500) NOT NULL, state varchar(12) NOT NULL DEFAULT 'PROPOSED',
    decided_by uuid, event_id uuid UNIQUE, version bigint NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(workspace_id,settlement_id) REFERENCES settlements(workspace_id,id),
    FOREIGN KEY(workspace_id,requested_by) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,decided_by) REFERENCES participants(workspace_id,id),
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id),
    CHECK(state IN ('PROPOSED','CONFIRMED','DISPUTED')),
    CHECK((state='PROPOSED')=(decided_by IS NULL)), CHECK(requested_by<>decided_by),
    CHECK((state='CONFIRMED')=(event_id IS NOT NULL))
);
CREATE UNIQUE INDEX settlement_one_reversal ON settlement_reversals(settlement_id) WHERE state IN ('PROPOSED','CONFIRMED');
CREATE INDEX settlement_reversal_history ON settlement_reversals(settlement_id,created_at DESC,id DESC);

CREATE FUNCTION guard_settlement_transition() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Settlement history is retained' USING ERRCODE='23514'; END IF;
    IF TG_OP='INSERT' THEN
        IF NEW.state<>'PROPOSED' OR NEW.version<>1 OR NEW.decided_by IS NOT NULL
           OR (SELECT count(*) FROM participants WHERE workspace_id=NEW.workspace_id
               AND id IN (NEW.from_participant_id,NEW.to_participant_id) AND active AND kind='ADULT')<>2
        THEN RAISE EXCEPTION 'Invalid settlement proposal' USING ERRCODE='23514'; END IF;
    ELSE
        IF (NEW.id,NEW.workspace_id,NEW.from_participant_id,NEW.to_participant_id,NEW.proposer_id,NEW.amount,NEW.payment_date,NEW.note,NEW.created_at)
            IS DISTINCT FROM (OLD.id,OLD.workspace_id,OLD.from_participant_id,OLD.to_participant_id,OLD.proposer_id,OLD.amount,OLD.payment_date,OLD.note,OLD.created_at)
           OR NEW.version<>OLD.version+1
           OR (OLD.event_id IS NOT NULL AND NEW.event_id IS DISTINCT FROM OLD.event_id)
           OR (OLD.decided_by IS NOT NULL AND NEW.decided_by IS DISTINCT FROM OLD.decided_by)
           OR NOT ((OLD.state='PROPOSED' AND NEW.state IN ('CONFIRMED','CANCELLED','DISPUTED'))
                  OR (OLD.state='DISPUTED' AND NEW.state='CANCELLED')
                  OR (OLD.state='CONFIRMED' AND NEW.state IN ('CONFIRMED','REVERSED')))
        THEN RAISE EXCEPTION 'Invalid settlement transition' USING ERRCODE='23514'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER settlement_transition BEFORE INSERT OR UPDATE OR DELETE ON settlements FOR EACH ROW EXECUTE FUNCTION guard_settlement_transition();
CREATE FUNCTION guard_reversal_transition() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE s settlements%ROWTYPE;
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Reversal history is retained' USING ERRCODE='23514'; END IF;
    SELECT * INTO s FROM settlements WHERE workspace_id=NEW.workspace_id AND id=NEW.settlement_id;
    IF s.id IS NULL OR s.state<>'CONFIRMED' OR NEW.requested_by NOT IN (s.from_participant_id,s.to_participant_id)
      OR NEW.decided_by NOT IN (s.from_participant_id,s.to_participant_id)
    THEN RAISE EXCEPTION 'Invalid reversal parties or settlement' USING ERRCODE='23514'; END IF;
    IF TG_OP='INSERT' THEN
        IF NEW.state<>'PROPOSED' OR NEW.version<>1 THEN RAISE EXCEPTION 'Invalid reversal proposal' USING ERRCODE='23514'; END IF;
    ELSIF (NEW.id,NEW.workspace_id,NEW.settlement_id,NEW.requested_by,NEW.reason,NEW.created_at)
        IS DISTINCT FROM (OLD.id,OLD.workspace_id,OLD.settlement_id,OLD.requested_by,OLD.reason,OLD.created_at)
        OR NEW.version<>OLD.version+1 OR OLD.state<>'PROPOSED' OR NEW.state NOT IN ('CONFIRMED','DISPUTED')
    THEN RAISE EXCEPTION 'Invalid reversal decision' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_transition BEFORE INSERT OR UPDATE OR DELETE ON settlement_reversals FOR EACH ROW EXECUTE FUNCTION guard_reversal_transition();
-- Only safe shared descriptions belong here. Private funding and invitation addresses are excluded.
CREATE TABLE household_changes (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    actor_user_id uuid NOT NULL REFERENCES identity_users(id), action varchar(48) NOT NULL,
    subject_id uuid NOT NULL, reason varchar(500), recorded_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE INDEX household_changes_page ON household_changes(workspace_id,recorded_at DESC,id DESC);
CREATE TRIGGER household_changes_immutable BEFORE UPDATE OR DELETE ON household_changes FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();

-- Check post-transaction links and exact financial effects regardless of insertion order.
CREATE FUNCTION check_settlement_effect() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE event_key uuid; e record; s record; sign integer;
BEGIN
    IF TG_TABLE_NAME='financial_events' THEN event_key=NEW.id; ELSE event_key=NEW.event_id; END IF;
    SELECT f.*,r.amount INTO e FROM financial_events f JOIN event_revisions r ON r.id=f.current_revision_id WHERE f.id=event_key;
    IF e.kind IS NULL OR e.kind NOT IN ('SETTLEMENT','SETTLEMENT_REVERSAL') THEN RETURN NULL; END IF;
    IF e.kind='SETTLEMENT' THEN SELECT * INTO s FROM settlements WHERE event_id=event_key; sign=1;
    ELSE SELECT base.* INTO s FROM settlements base JOIN settlement_reversals r ON r.settlement_id=base.id
      WHERE r.event_id=event_key AND r.state='CONFIRMED' AND base.state='REVERSED'; sign=-1; END IF;
    IF s.id IS NULL OR s.workspace_id<>e.workspace_id OR s.amount<>e.amount OR e.state<>'POSTED' OR e.version<>1
      OR (SELECT count(*) FROM obligation_entries WHERE event_id=event_key)<>2
      OR NOT EXISTS(SELECT 1 FROM obligation_entries WHERE revision_id=e.current_revision_id AND participant_id=s.from_participant_id AND signed_amount=sign*s.amount)
      OR NOT EXISTS(SELECT 1 FROM obligation_entries WHERE revision_id=e.current_revision_id AND participant_id=s.to_participant_id AND signed_amount=-sign*s.amount)
      OR EXISTS(SELECT 1 FROM account_postings WHERE event_id=event_key) OR EXISTS(SELECT 1 FROM report_effects WHERE event_id=event_key)
    THEN RAISE EXCEPTION 'Settlement must have exactly its two obligation entries' USING ERRCODE='23514'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER settlement_effect AFTER INSERT OR UPDATE ON financial_events DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_settlement_effect();
CREATE CONSTRAINT TRIGGER settlement_obligations AFTER INSERT ON obligation_entries DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_settlement_effect();
CREATE CONSTRAINT TRIGGER settlement_cash AFTER INSERT ON account_postings DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_settlement_effect();
CREATE CONSTRAINT TRIGGER settlement_consumption AFTER INSERT ON report_effects DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_settlement_effect();

-- Material membership events are projected using a closed list of shared resource types.
-- Do not expose invitation email, delivery data, funding references or global audit metadata.
CREATE VIEW area_history AS
SELECT r.workspace_id,r.id,r.recorded_at,r.actor_user_id AS actor_id,
       CASE WHEN r.revision_no=1 THEN 'ENTRY_RECORDED' WHEN e.state='VOIDED' AND r.id=e.current_revision_id
            THEN 'ENTRY_VOIDED' ELSE 'ENTRY_CORRECTED' END AS action,
       r.event_id AS subject_id,r.title::text AS description,r.reason
FROM event_revisions r JOIN financial_events e ON e.id=r.event_id
WHERE r.kind NOT IN ('SETTLEMENT','SETTLEMENT_REVERSAL')
UNION ALL SELECT c.workspace_id,c.id,c.recorded_at,c.actor_user_id,c.action,c.subject_id,NULL,c.reason FROM household_changes c
UNION ALL SELECT w.id,a.id,a.created_at,a.actor_id,a.action,w.id,NULL,NULL FROM platform_audit a
JOIN workspaces w ON a.resource_type='WORKSPACE' AND a.resource_id=w.id
WHERE a.action IN ('WORKSPACE_CREATED','WORKSPACE_UPDATED','OWNER_TRANSFERRED')
UNION ALL SELECT p.workspace_id,a.id,a.created_at,a.actor_id,a.action,p.id,NULL,NULL FROM platform_audit a
JOIN participants p ON a.resource_type='PARTICIPANT' AND a.resource_id=p.id
WHERE a.action IN ('DEPENDENT_CREATED','DEPENDENT_UPDATED','DEPENDENT_ARCHIVED')
UNION ALL SELECT i.workspace_id,a.id,a.created_at,a.actor_id,a.action,p.id,NULL,NULL FROM platform_audit a
JOIN invitations i ON a.resource_type='INVITATION' AND a.resource_id=i.id
JOIN participants p ON p.workspace_id=i.workspace_id AND p.user_id=i.accepted_by
WHERE a.action='INVITATION_ACCEPTED';

CREATE OR REPLACE VIEW ledger_household_participants AS
SELECT workspace_id,event_id,revision_id,participant_id FROM household_payers WHERE participant_id IS NOT NULL
UNION SELECT workspace_id,event_id,revision_id,participant_id FROM household_shares
UNION SELECT workspace_id,event_id,revision_id,responsible_adult_id FROM household_shares
UNION SELECT workspace_id,event_id,revision_id,contributor_id FROM household_event_data WHERE contributor_id IS NOT NULL
UNION SELECT workspace_id,event_id,revision_id,dependent_id FROM household_event_data WHERE dependent_id IS NOT NULL
UNION SELECT o.workspace_id,o.event_id,o.revision_id,o.participant_id FROM obligation_entries o
JOIN financial_events e ON e.id=o.event_id WHERE e.kind IN ('SETTLEMENT','SETTLEMENT_REVERSAL');
CREATE INDEX statement_revision_page ON event_revisions(workspace_id,recorded_at DESC,id DESC);
