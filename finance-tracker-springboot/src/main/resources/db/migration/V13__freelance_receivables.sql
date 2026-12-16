CREATE TABLE freelance_clients (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    name varchar(100) NOT NULL, email varchar(254), notes varchar(2000), archived boolean NOT NULL DEFAULT false,
    version bigint NOT NULL DEFAULT 1, UNIQUE(workspace_id,id)
);
CREATE TABLE invoices (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, client_id uuid NOT NULL,
    reference varchar(100) NOT NULL, issued_date date NOT NULL, due_date date NOT NULL,
    total numeric(19,2) NOT NULL CHECK (total>0), notes varchar(2000), draft boolean NOT NULL,
    void_date date, version bigint NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(workspace_id,client_id) REFERENCES freelance_clients(workspace_id,id),
    CHECK(due_date>=issued_date), UNIQUE(workspace_id,id)
);
CREATE UNIQUE INDEX invoice_reference ON invoices(workspace_id,client_id,lower(reference));
CREATE INDEX invoices_due ON invoices(workspace_id,due_date,id);
CREATE TABLE invoice_changes (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, invoice_id uuid NOT NULL, version bigint NOT NULL,
    action varchar(16) NOT NULL, effective_date date NOT NULL, amount numeric(19,2) NOT NULL DEFAULT 0,
    reason varchar(500), actor_id uuid NOT NULL REFERENCES identity_users(id), recorded_at timestamptz NOT NULL DEFAULT now(),
    receipt_event_id uuid, FOREIGN KEY(workspace_id,receipt_event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(workspace_id,invoice_id) REFERENCES invoices(workspace_id,id), UNIQUE(invoice_id,version)
);
CREATE TABLE freelance_receipts (
    event_id uuid PRIMARY KEY, workspace_id uuid NOT NULL, version bigint NOT NULL DEFAULT 0,
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id), UNIQUE(workspace_id,event_id)
);
CREATE TABLE receipt_revisions (
    workspace_id uuid NOT NULL, event_id uuid NOT NULL, version bigint NOT NULL,
    reason varchar(500), actor_id uuid NOT NULL REFERENCES identity_users(id), recorded_at timestamptz NOT NULL DEFAULT now(),
    claim_cash numeric(19,2) NOT NULL DEFAULT 0 CHECK(claim_cash>=0),
    PRIMARY KEY(workspace_id,event_id,version), FOREIGN KEY(workspace_id,event_id) REFERENCES freelance_receipts(workspace_id,event_id) ON DELETE CASCADE
);
ALTER TABLE freelance_receipts ADD CONSTRAINT receipt_current_revision FOREIGN KEY(workspace_id,event_id,version)
    REFERENCES receipt_revisions(workspace_id,event_id,version) DEFERRABLE INITIALLY DEFERRED;
CREATE TABLE receipt_invoice_allocations (
    workspace_id uuid NOT NULL, event_id uuid NOT NULL, version bigint NOT NULL, invoice_id uuid NOT NULL,
    cash numeric(19,2) NOT NULL CHECK(cash>=0), withholding numeric(19,2) NOT NULL CHECK(withholding>=0),
    withholding_date date, reference varchar(100),
    CHECK(cash+withholding>0), CHECK((withholding>0)=(withholding_date IS NOT NULL)),
    FOREIGN KEY(workspace_id,event_id,version) REFERENCES receipt_revisions(workspace_id,event_id,version),
    FOREIGN KEY(workspace_id,invoice_id) REFERENCES invoices(workspace_id,id),
    PRIMARY KEY(workspace_id,event_id,version,invoice_id)
);
-- A writer builds the next revision while the root points to its predecessor, then publishes it.
CREATE FUNCTION guard_receipt_append() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE current_version bigint;
BEGIN
    SELECT version INTO current_version FROM freelance_receipts
      WHERE workspace_id=NEW.workspace_id AND event_id=NEW.event_id FOR UPDATE;
    IF NEW.version IS DISTINCT FROM current_version+1 THEN
        RAISE EXCEPTION 'Receipt revision is closed' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER receipt_revision_append BEFORE INSERT ON receipt_revisions FOR EACH ROW EXECUTE FUNCTION guard_receipt_append();
CREATE TRIGGER receipt_allocation_append BEFORE INSERT ON receipt_invoice_allocations FOR EACH ROW EXECUTE FUNCTION guard_receipt_append();
CREATE INDEX allocations_by_invoice ON receipt_invoice_allocations(workspace_id,invoice_id,event_id,version);
-- A private deletion job can remove history only after identity access has been revoked.
CREATE FUNCTION guard_freelance_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' AND EXISTS (
        SELECT 1 FROM workspaces w JOIN identity_users u ON u.id=w.owner_user_id
        WHERE w.id=OLD.workspace_id AND w.kind='FREELANCE' AND u.status='DELETING'
    ) THEN RETURN OLD; END IF;
    RAISE EXCEPTION 'Freelance history is immutable' USING ERRCODE='23514';
END $$;
CREATE TRIGGER invoice_changes_immutable BEFORE UPDATE OR DELETE ON invoice_changes FOR EACH ROW EXECUTE FUNCTION guard_freelance_history();
CREATE TRIGGER receipt_revisions_immutable BEFORE UPDATE OR DELETE ON receipt_revisions FOR EACH ROW EXECUTE FUNCTION guard_freelance_history();
CREATE TRIGGER receipt_rows_immutable BEFORE UPDATE OR DELETE ON receipt_invoice_allocations FOR EACH ROW EXECUTE FUNCTION guard_freelance_history();
CREATE VIEW current_invoice_allocations AS
    SELECT a.*,r.effective_date AS receipt_date FROM receipt_invoice_allocations a
    JOIN freelance_receipts f USING(workspace_id,event_id,version)
    JOIN financial_events e ON e.workspace_id=f.workspace_id AND e.id=f.event_id AND e.state='POSTED'
    JOIN event_revisions r ON r.id=e.current_revision_id;
-- One row per invoice, also used by the receipt writer while holding the workspace lock.
CREATE VIEW invoice_positions AS
    SELECT i.*, c.name client_name, coalesce(j.amount,0) adjustment_total,
        coalesce(a.cash,0) cash_allocated, coalesce(a.withholding,0) withholding_allocated,
        CASE WHEN i.void_date IS NULL THEN i.total+coalesce(j.amount,0)-coalesce(a.cash,0)-coalesce(a.withholding,0) ELSE 0 END outstanding
    FROM invoices i JOIN freelance_clients c ON c.workspace_id=i.workspace_id AND c.id=i.client_id
    LEFT JOIN LATERAL (SELECT sum(amount) amount FROM invoice_changes WHERE invoice_id=i.id) j ON true
    LEFT JOIN LATERAL (SELECT sum(cash) cash,sum(withholding) withholding FROM current_invoice_allocations
        WHERE workspace_id=i.workspace_id AND invoice_id=i.id) a ON true;
CREATE VIEW freelance_receipt_positions AS
    SELECT f.workspace_id,f.event_id,(f.version+e.version-1) version,r.effective_date,r.title,e.kind,
        CASE WHEN e.state<>'POSTED' THEN 'VOIDED' WHEN e.kind NOT IN ('INCOME','RECEIPT','WITHHOLDING_ONLY') THEN 'RECLASSIFIED' ELSE 'ACTIVE' END receipt_status,
        CASE WHEN e.state='POSTED' AND e.kind IN ('INCOME','RECEIPT') THEN r.amount ELSE 0 END cash_amount,
        (coalesce(a.cash,0)+rev.claim_cash) allocated_cash,coalesce(a.withholding,0) withholding
    FROM freelance_receipts f JOIN financial_events e ON e.workspace_id=f.workspace_id AND e.id=f.event_id
    JOIN event_revisions r ON r.id=e.current_revision_id
    JOIN receipt_revisions rev ON rev.workspace_id=f.workspace_id AND rev.event_id=f.event_id AND rev.version=f.version
    LEFT JOIN LATERAL (SELECT sum(cash) cash,sum(withholding) withholding FROM receipt_invoice_allocations
        WHERE workspace_id=f.workspace_id AND event_id=f.event_id AND version=f.version) a ON true;
