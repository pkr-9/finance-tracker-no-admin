-- Preserve kind at each revision when an unlinked basic movement is reclassified.
ALTER TABLE event_revisions ADD COLUMN kind varchar(24);
ALTER TABLE event_revisions DISABLE TRIGGER immutable_revision;
UPDATE event_revisions r SET kind=e.kind FROM financial_events e WHERE e.id=r.event_id;
ALTER TABLE event_revisions ENABLE TRIGGER immutable_revision;
ALTER TABLE event_revisions ALTER COLUMN kind SET NOT NULL;
CREATE TABLE transfer_groups (
    id uuid PRIMARY KEY, owner_user_id uuid NOT NULL REFERENCES identity_users(id),
    from_workspace_id uuid NOT NULL, to_workspace_id uuid NOT NULL, from_event_id uuid NOT NULL, to_event_id uuid NOT NULL,
    state varchar(6) NOT NULL DEFAULT 'POSTED' CHECK(state IN ('POSTED','VOIDED')),
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(from_workspace_id,from_event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(to_workspace_id,to_event_id) REFERENCES financial_events(workspace_id,id),
    CHECK(from_workspace_id<>to_workspace_id), UNIQUE(from_event_id), UNIQUE(to_event_id)
);
CREATE INDEX transfer_owner ON transfer_groups(owner_user_id);
CREATE INDEX transfer_from ON transfer_groups(from_workspace_id,from_event_id);
CREATE INDEX transfer_to ON transfer_groups(to_workspace_id,to_event_id);
CREATE TABLE account_reconciliations (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, account_id uuid NOT NULL,
    statement_date date NOT NULL, statement_balance numeric(19,2) NOT NULL, calculated_balance numeric(19,2) NOT NULL,
    adjustment_event_id uuid, reason varchar(500) NOT NULL, created_by uuid NOT NULL REFERENCES identity_users(id),
    created_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(workspace_id,account_id) REFERENCES accounts(workspace_id,id),
    FOREIGN KEY(workspace_id,adjustment_event_id) REFERENCES financial_events(workspace_id,id), UNIQUE(workspace_id,id)
);
CREATE INDEX reconciliation_account ON account_reconciliations(workspace_id,account_id,statement_date,id);
CREATE INDEX reconciliation_event ON account_reconciliations(workspace_id,adjustment_event_id);
CREATE INDEX reconciliation_actor ON account_reconciliations(created_by);
CREATE TRIGGER immutable_reconciliation BEFORE UPDATE OR DELETE ON account_reconciliations FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
-- Normal creation still caps at 10,000; only validated refunds use the extra 1,000 closure slots.
ALTER TABLE usage_counters DROP CONSTRAINT usage_counters_active_event_count_check;
ALTER TABLE usage_counters ADD CONSTRAINT usage_event_capacity CHECK(active_event_count BETWEEN 0 AND 11000);
CREATE FUNCTION check_refund_link() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE refund_key uuid; refund_row record; original_row record; total_refunded numeric;
BEGIN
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
CREATE UNIQUE INDEX one_refund_parent ON event_links(source_event_id) WHERE link_type='REFUND_OF';
CREATE CONSTRAINT TRIGGER refund_event_check AFTER INSERT OR UPDATE ON financial_events DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_refund_link();
CREATE CONSTRAINT TRIGGER refund_link_check AFTER INSERT ON event_links DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_refund_link();
