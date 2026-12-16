-- Durable privacy state is independent of identity/area foreign keys so completion receipts survive purge.
CREATE TABLE privacy_deletions (
 user_id uuid PRIMARY KEY, id uuid NOT NULL UNIQUE, receipt_digest char(64) UNIQUE,
 requested_at timestamptz NOT NULL, purge_due_at timestamptz NOT NULL,
 state varchar(16) NOT NULL DEFAULT 'REQUESTED' CHECK(state IN ('REQUESTED','PURGING','PURGED','COMPLETED')),
 completed_at timestamptz, attempts integer NOT NULL DEFAULT 0, next_attempt_at timestamptz NOT NULL,
 last_error_code varchar(48), CHECK((state='COMPLETED')=(completed_at IS NOT NULL))
);
CREATE TABLE workspace_closures (
 workspace_id uuid PRIMARY KEY, id uuid NOT NULL UNIQUE,
 reason varchar(16) NOT NULL CHECK(reason IN ('USER','INACTIVE','DELETION')),
 requested_at timestamptz NOT NULL, readable_until timestamptz NOT NULL, purge_due_at timestamptz NOT NULL,
 state varchar(16) NOT NULL DEFAULT 'REQUESTED' CHECK(state IN ('NOTICE','REQUESTED','PURGING','PURGED','COMPLETED')),
 completed_at timestamptz, attempts integer NOT NULL DEFAULT 0, next_attempt_at timestamptz NOT NULL,
 last_error_code varchar(48), CHECK((state='COMPLETED')=(completed_at IS NOT NULL))
);
ALTER TABLE workspace_closures ADD COLUMN notice_confirmed_at timestamptz;
ALTER TABLE identity_mail ADD COLUMN closure_id uuid;
ALTER TABLE identity_mail ADD COLUMN created_at timestamptz NOT NULL DEFAULT current_timestamp;
ALTER TABLE invitations ALTER COLUMN token_digest DROP NOT NULL;
ALTER TABLE invitations ALTER COLUMN email_digest DROP NOT NULL;
ALTER TABLE invitations ADD CONSTRAINT live_invitation_secrets CHECK(state<>'PENDING' OR (token_digest IS NOT NULL AND email_digest IS NOT NULL));
CREATE TABLE privacy_closure_notices (
 closure_id uuid NOT NULL REFERENCES workspace_closures(id) ON DELETE CASCADE,
 user_id uuid NOT NULL, mail_id uuid REFERENCES identity_mail(id) ON DELETE SET NULL,
 attempted_at timestamptz NOT NULL, accepted_at timestamptz,
 PRIMARY KEY(closure_id,user_id)
);
CREATE INDEX privacy_pending ON privacy_deletions(next_attempt_at) WHERE state<>'COMPLETED';
CREATE INDEX closure_pending ON workspace_closures(next_attempt_at) WHERE state<>'COMPLETED';
ALTER TABLE participants ADD COLUMN anonymized boolean NOT NULL DEFAULT false;
-- Replace only the shape constraint, preserving adult/dependent and self-responsibility rules.
DO $$ DECLARE c record; BEGIN
 FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='participants'::regclass AND contype='c' AND pg_get_constraintdef(oid) LIKE '%alias IS NULL%'
 LOOP EXECUTE format('ALTER TABLE participants DROP CONSTRAINT %I',c.conname); END LOOP;
END $$;
ALTER TABLE participants ADD CONSTRAINT participant_privacy_shape CHECK(
 (kind='ADULT' AND responsible_participant_id IS NULL AND alias IS NULL AND ((user_id IS NOT NULL AND NOT anonymized) OR (user_id IS NULL AND anonymized AND NOT active)))
 OR (kind='DEPENDENT' AND user_id IS NULL AND responsible_participant_id IS NOT NULL AND alias IS NOT NULL));
-- Attribute mutable labels independently of ownership so transfers do not lose deletion provenance.
ALTER TABLE workspaces ADD COLUMN label_actor_id uuid REFERENCES identity_users(id);
ALTER TABLE accounts ADD COLUMN label_actor_id uuid REFERENCES identity_users(id);
ALTER TABLE categories ADD COLUMN label_actor_id uuid REFERENCES identity_users(id);
ALTER TABLE participants ADD COLUMN label_actor_id uuid REFERENCES identity_users(id);
ALTER TABLE recurring_rules ADD COLUMN label_actor_id uuid REFERENCES identity_users(id);
ALTER TABLE recurring_revisions ADD COLUMN actor_user_id uuid REFERENCES identity_users(id);
UPDATE recurring_rules SET label_actor_id=owner_user_id;
UPDATE accounts SET label_actor_id=created_by;
-- Recover known historical provenance. Unattributed prelaunch labels require M20 migration review.
UPDATE workspaces w SET label_actor_id=a.actor_id FROM platform_audit a WHERE a.resource_id=w.id AND a.action='WORKSPACE_CREATED';
UPDATE categories c SET label_actor_id=a.actor_id FROM platform_audit a WHERE a.resource_id=c.id AND a.action='CATEGORY_CREATED';
UPDATE participants p SET label_actor_id=a.actor_id FROM platform_audit a WHERE a.resource_id=p.id AND a.action='DEPENDENT_CREATED';
-- Erasure removes identifying actor links; retained amounts/history use stable area-local participant IDs.
ALTER TABLE accounts ALTER COLUMN created_by DROP NOT NULL;
ALTER TABLE financial_events ALTER COLUMN creator_user_id DROP NOT NULL;
ALTER TABLE event_revisions ALTER COLUMN actor_user_id DROP NOT NULL;
ALTER TABLE account_reconciliations ALTER COLUMN created_by DROP NOT NULL;
ALTER TABLE monthly_budgets ALTER COLUMN created_by DROP NOT NULL;
ALTER TABLE household_changes ALTER COLUMN actor_user_id DROP NOT NULL;
ALTER TABLE recurring_rules ALTER COLUMN owner_user_id DROP NOT NULL;
ALTER TABLE recurring_rules ALTER COLUMN active_revision DROP NOT NULL;
ALTER TABLE freelance_receipts ALTER COLUMN version DROP NOT NULL;
DO $$ DECLARE c record; BEGIN
 FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='settlement_reversals'::regclass AND contype='c' AND (pg_get_constraintdef(oid) LIKE '%state%' AND pg_get_constraintdef(oid) NOT LIKE '%event_id%')
 LOOP EXECUTE format('ALTER TABLE settlement_reversals DROP CONSTRAINT %I',c.conname); END LOOP;
END $$;
ALTER TABLE settlement_reversals ADD CONSTRAINT reversal_privacy_state CHECK(state IN ('PROPOSED','CONFIRMED','DISPUTED','CANCELLED'));
ALTER TABLE settlement_reversals ADD CONSTRAINT reversal_privacy_decision CHECK((state IN ('PROPOSED','CANCELLED'))=(decided_by IS NULL));
CREATE FUNCTION privacy_area_erasing(w uuid) RETURNS boolean LANGUAGE sql STABLE AS $$
 SELECT EXISTS(SELECT 1 FROM workspace_closures c JOIN workspaces a ON a.id=c.workspace_id WHERE c.workspace_id=w AND c.state='PURGING' AND a.status='CLOSED')
$$;
-- Only the erasure transaction may redact immutable text/identity fields. Amount/date/allocation fields stay immutable.
CREATE FUNCTION privacy_history_change(t text,oldrow jsonb,newrow jsonb,operation text) RETURNS boolean LANGUAGE plpgsql AS $$
DECLARE w uuid; actor uuid; allowed text[];
BEGIN
 w:=NULLIF(oldrow->>'workspace_id','')::uuid;
 IF w IS NULL AND t='recurring_pauses' THEN SELECT workspace_id INTO w FROM recurring_rules WHERE id=(oldrow->>'rule_id')::uuid; END IF;
 IF w IS NULL AND t='funding_link_history' THEN
  IF EXISTS(SELECT 1 FROM funding_links f LEFT JOIN identity_users u ON u.id=f.owner_user_id WHERE f.id=(oldrow->>'link_id')::uuid AND (u.status='DELETING' OR privacy_area_erasing(f.private_workspace_id) OR privacy_area_erasing(f.household_workspace_id))) THEN RETURN operation='DELETE'; END IF;
 END IF;
 IF privacy_area_erasing(w) THEN RETURN operation IN ('DELETE','UPDATE'); END IF;
 IF operation<>'UPDATE' THEN RETURN false; END IF;
 actor:=NULLIF(current_setting('app.privacy.user',true),'')::uuid;
 IF actor IS NULL OR NOT EXISTS(SELECT 1 FROM identity_users WHERE id=actor AND status='DELETING') THEN RETURN false; END IF;
 allowed:=CASE t
  WHEN 'event_revisions' THEN ARRAY['actor_user_id','title','notes','reason']
  WHEN 'household_changes' THEN ARRAY['actor_user_id','reason']
  WHEN 'account_reconciliations' THEN ARRAY['created_by','reason']
  WHEN 'recurring_outcomes' THEN ARRAY['actor_user_id','reason']
  WHEN 'recurring_revisions' THEN ARRAY['title','reason','template','actor_user_id']
  WHEN 'obligation_entries' THEN ARRAY['reason']
  WHEN 'settlements' THEN ARRAY['note','state','version']
  WHEN 'settlement_reversals' THEN ARRAY['reason','state','version']
  ELSE NULL END;
 IF allowed IS NULL OR (oldrow-allowed) IS DISTINCT FROM (newrow-allowed) THEN RETURN false; END IF;
 -- A deleting actor cannot authorize redaction of unrelated retained history.
 RETURN CASE t
  WHEN 'event_revisions' THEN oldrow->>'actor_user_id'=actor::text OR EXISTS(SELECT 1 FROM financial_events WHERE id=(oldrow->>'event_id')::uuid AND creator_user_id=actor)
  WHEN 'household_changes' THEN oldrow->>'actor_user_id'=actor::text
  WHEN 'account_reconciliations' THEN oldrow->>'created_by'=actor::text
  WHEN 'recurring_outcomes' THEN oldrow->>'actor_user_id'=actor::text
  WHEN 'recurring_revisions' THEN (oldrow->>'actor_user_id'=actor::text OR EXISTS(SELECT 1 FROM recurring_rules WHERE id=(oldrow->>'rule_id')::uuid AND owner_user_id=actor)) AND ((oldrow->'template')-ARRAY['title','notes','reason']) IS NOT DISTINCT FROM ((newrow->'template')-ARRAY['title','notes','reason'])
  WHEN 'obligation_entries' THEN EXISTS(SELECT 1 FROM financial_events WHERE id=(oldrow->>'event_id')::uuid AND creator_user_id=actor)
  WHEN 'settlements' THEN EXISTS(SELECT 1 FROM participants WHERE user_id=actor AND id IN ((oldrow->>'from_participant_id')::uuid,(oldrow->>'to_participant_id')::uuid))
    AND newrow->>'state'=CASE WHEN oldrow->>'state' IN ('PROPOSED','DISPUTED') THEN 'CANCELLED' ELSE oldrow->>'state' END
  WHEN 'settlement_reversals' THEN EXISTS(SELECT 1 FROM settlements s JOIN participants p ON p.id IN(s.from_participant_id,s.to_participant_id) WHERE s.id=(oldrow->>'settlement_id')::uuid AND p.user_id=actor)
    AND newrow->>'state'=CASE WHEN oldrow->>'state'='PROPOSED' THEN 'CANCELLED' ELSE oldrow->>'state' END
  ELSE false END;
END $$;

CREATE OR REPLACE FUNCTION reject_ledger_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP<>'INSERT' AND privacy_history_change(TG_TABLE_NAME,to_jsonb(OLD),to_jsonb(NEW),TG_OP) THEN IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF; END IF; RAISE EXCEPTION 'Financial history is append only' USING ERRCODE='23514'; END $$;

CREATE OR REPLACE FUNCTION preserve_recurring_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP<>'INSERT' AND privacy_history_change(TG_TABLE_NAME,to_jsonb(OLD),to_jsonb(NEW),TG_OP) THEN IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF; END IF;
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Recurring revision history is immutable' USING ERRCODE='23514'; END IF;
    IF (to_jsonb(NEW)-'valid_through') IS DISTINCT FROM (to_jsonb(OLD)-'valid_through') OR OLD.valid_through IS NOT NULL
       OR NEW.valid_through IS NULL THEN
        RAISE EXCEPTION 'Recurring revision history is immutable' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION guard_freelance_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP<>'INSERT' AND privacy_history_change(TG_TABLE_NAME,to_jsonb(OLD),to_jsonb(NEW),TG_OP) THEN IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF; END IF;
    IF TG_OP='DELETE' AND EXISTS (
        SELECT 1 FROM workspaces w JOIN identity_users u ON u.id=w.owner_user_id
        WHERE w.id=OLD.workspace_id AND w.kind='FREELANCE' AND u.status='DELETING'
    ) THEN RETURN OLD; END IF;
    RAISE EXCEPTION 'Freelance history is immutable' USING ERRCODE='23514';
END $$;

CREATE OR REPLACE FUNCTION guard_settlement_transition() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP<>'INSERT' AND privacy_history_change(TG_TABLE_NAME,to_jsonb(OLD),to_jsonb(NEW),TG_OP) THEN IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF; END IF;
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

CREATE OR REPLACE FUNCTION guard_reversal_transition() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE s settlements%ROWTYPE;
BEGIN
    IF TG_OP<>'INSERT' AND privacy_history_change(TG_TABLE_NAME,to_jsonb(OLD),to_jsonb(NEW),TG_OP) THEN IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF; END IF;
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

CREATE OR REPLACE FUNCTION check_household_totals() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE root record; allocation record; original record; event_key uuid; payer_total numeric; share_total numeric; obligation_total numeric;
BEGIN
    IF privacy_area_erasing(NULLIF(to_jsonb(NEW)->>'workspace_id','')::uuid) THEN RETURN NULL; END IF;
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

CREATE OR REPLACE FUNCTION check_refund_link() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE refund_key uuid; refund_row record; original_row record; total_refunded numeric;
BEGIN
    IF privacy_area_erasing(NULLIF(to_jsonb(NEW)->>'workspace_id','')::uuid) THEN RETURN NULL; END IF;
    IF TG_TABLE_NAME='financial_events' THEN refund_key=NEW.id; ELSE refund_key=NEW.source_event_id; END IF;
    SELECT e.*,r.amount,r.effective_date INTO refund_row FROM financial_events e JOIN event_revisions r ON r.id=e.current_revision_id WHERE e.id=refund_key;
    IF refund_row.kind IS DISTINCT FROM 'REFUND' OR refund_row.state='VOIDED' THEN RETURN NULL; END IF;
    SELECT e.*,r.amount,r.effective_date INTO original_row FROM event_links l JOIN financial_events e ON e.id=l.target_event_id
      JOIN event_revisions r ON r.id=e.current_revision_id WHERE l.source_event_id=refund_key AND l.link_type='REFUND_OF';
    IF original_row.id IS NULL OR original_row.workspace_id<>refund_row.workspace_id OR original_row.kind<>'EXPENSE'
      OR original_row.state<>'POSTED' OR refund_row.effective_date<original_row.effective_date THEN
      RAISE EXCEPTION 'Refund requires an active same-area expense' USING ERRCODE='23514'; END IF;
    SELECT coalesce(sum(r.amount),0) INTO total_refunded FROM event_links l JOIN financial_events e ON e.id=l.source_event_id
      JOIN event_revisions r ON r.id=e.current_revision_id WHERE l.target_event_id=original_row.id AND l.link_type='REFUND_OF' AND e.state='POSTED';
    IF total_refunded>original_row.amount THEN RAISE EXCEPTION 'Refund exceeds expense' USING ERRCODE='23514'; END IF;
    RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION check_settlement_effect() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE event_key uuid; e record; s record; sign integer;
BEGIN
    IF privacy_area_erasing(NULLIF(to_jsonb(NEW)->>'workspace_id','')::uuid) THEN RETURN NULL; END IF;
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

CREATE OR REPLACE FUNCTION check_business_receipt() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE expected_cash numeric; assigned_cash numeric; invoice_cash numeric; actual_cash numeric;
BEGIN
    IF privacy_area_erasing(NULLIF(to_jsonb(NEW)->>'workspace_id','')::uuid) THEN RETURN NULL; END IF;
    SELECT r.claim_cash INTO expected_cash FROM freelance_receipts f JOIN receipt_revisions r USING(workspace_id,event_id,version)
      WHERE f.workspace_id=NEW.workspace_id AND f.event_id=NEW.event_id;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT coalesce(sum(cash),0) INTO assigned_cash FROM current_claim_allocations
      WHERE workspace_id=NEW.workspace_id AND event_id=NEW.event_id;
    SELECT coalesce(sum(cash),0) INTO invoice_cash FROM current_invoice_allocations
      WHERE workspace_id=NEW.workspace_id AND event_id=NEW.event_id;
    SELECT cash_amount INTO actual_cash FROM freelance_receipt_positions
      WHERE workspace_id=NEW.workspace_id AND event_id=NEW.event_id;
    IF assigned_cash<>expected_cash OR assigned_cash+invoice_cash>actual_cash THEN
      RAISE EXCEPTION 'Receipt cash allocation exceeds its source' USING ERRCODE='23514';
    END IF;
    IF EXISTS (SELECT 1 FROM claim_positions c WHERE c.workspace_id=NEW.workspace_id AND c.recovered>c.expected_amount
      AND c.id IN (SELECT claim_id FROM receipt_claim_allocations WHERE workspace_id=NEW.workspace_id AND event_id=NEW.event_id)) THEN
      RAISE EXCEPTION 'Claim allocation exceeds expected reimbursement' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;

-- Resource receipts and diagnostics cannot outlive the records they identify.
CREATE VIEW privacy_retained_resource_ids AS
SELECT id FROM recurring_rules
UNION ALL
SELECT id FROM recurring_occurrences
UNION ALL
SELECT id FROM recurring_pauses
UNION ALL
SELECT id FROM recurring_outcomes
UNION ALL
SELECT id FROM household_payers
UNION ALL
SELECT id FROM obligation_entries
UNION ALL
SELECT id FROM funding_links
UNION ALL
SELECT id FROM funding_link_history
UNION ALL
SELECT id FROM settlements
UNION ALL
SELECT id FROM settlement_reversals
UNION ALL
SELECT id FROM household_changes
UNION ALL
SELECT id FROM freelance_clients
UNION ALL
SELECT id FROM invoices
UNION ALL
SELECT id FROM invoice_changes
UNION ALL
SELECT id FROM reimbursement_claims
UNION ALL
SELECT id FROM equipment_records
UNION ALL
SELECT id FROM tax_plans
UNION ALL
SELECT id FROM tax_payments
UNION ALL
SELECT id FROM tax_planned_payments
UNION ALL
SELECT id FROM business_changes
UNION ALL
SELECT id FROM imports
UNION ALL
SELECT id FROM exports
UNION ALL
SELECT id FROM notifications
UNION ALL
SELECT id FROM notification_digests
UNION ALL
SELECT id FROM support_requests
UNION ALL
SELECT id FROM private_objects
UNION ALL
SELECT id FROM identity_users
UNION ALL
SELECT id FROM identity_tokens
UNION ALL
SELECT id FROM identity_mail
UNION ALL
SELECT id FROM workspaces
UNION ALL
SELECT id FROM participants
UNION ALL
SELECT id FROM invitations
UNION ALL
SELECT id FROM invitation_mail
UNION ALL
SELECT id FROM accounts
UNION ALL
SELECT id FROM categories
UNION ALL
SELECT id FROM financial_events
UNION ALL
SELECT id FROM event_revisions
UNION ALL
SELECT id FROM account_postings
UNION ALL
SELECT id FROM report_effects
UNION ALL
SELECT id FROM capacity_reservations
UNION ALL
SELECT id FROM transfer_groups
UNION ALL
SELECT id FROM account_reconciliations
UNION ALL
SELECT id FROM monthly_budgets
UNION ALL
SELECT id FROM budget_threshold_crossings;
