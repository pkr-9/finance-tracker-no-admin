CREATE TABLE business_classifications (
    workspace_id uuid NOT NULL, event_id uuid PRIMARY KEY,
    nature varchar(16) NOT NULL CHECK(nature IN ('OPERATING','REIMBURSABLE','EQUIPMENT','PERSONAL','TAX')),
    business_use_percent numeric(5,2) NOT NULL CHECK(business_use_percent BETWEEN 0 AND 100),
    tax_review varchar(20) NOT NULL CHECK(tax_review IN ('POTENTIAL','NOT_DEDUCTIBLE','NEEDS_REVIEW')),
    client_id uuid, version bigint NOT NULL,
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(workspace_id,client_id) REFERENCES freelance_clients(workspace_id,id)
);
CREATE TABLE reimbursement_claims (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, client_id uuid NOT NULL, cost_event_id uuid NOT NULL,
    expected_amount numeric(19,2) NOT NULL CHECK(expected_amount>=0), notes varchar(2000),
    waived boolean NOT NULL DEFAULT false, version bigint NOT NULL DEFAULT 1,
    UNIQUE(workspace_id,id),
    FOREIGN KEY(workspace_id,client_id) REFERENCES freelance_clients(workspace_id,id),
    FOREIGN KEY(workspace_id,cost_event_id) REFERENCES financial_events(workspace_id,id)
);
CREATE INDEX claims_cost ON reimbursement_claims(workspace_id,cost_event_id);
CREATE TABLE receipt_claim_allocations (
    workspace_id uuid NOT NULL,event_id uuid NOT NULL,version bigint NOT NULL,claim_id uuid NOT NULL,
    cash numeric(19,2) NOT NULL CHECK(cash>0),
    PRIMARY KEY(event_id,version,claim_id),
    FOREIGN KEY(workspace_id,event_id,version) REFERENCES receipt_revisions(workspace_id,event_id,version),
    FOREIGN KEY(workspace_id,claim_id) REFERENCES reimbursement_claims(workspace_id,id)
);
CREATE INDEX claim_receipts ON receipt_claim_allocations(workspace_id,claim_id,event_id);
CREATE TRIGGER claim_rows_immutable BEFORE UPDATE OR DELETE ON receipt_claim_allocations FOR EACH ROW EXECUTE FUNCTION guard_freelance_history();
CREATE TRIGGER claim_rows_append BEFORE INSERT ON receipt_claim_allocations FOR EACH ROW EXECUTE FUNCTION guard_receipt_append();
CREATE VIEW current_claim_allocations AS
    SELECT a.*,r.effective_date FROM receipt_claim_allocations a
    JOIN freelance_receipts f USING(workspace_id,event_id,version)
    JOIN financial_events e ON e.workspace_id=f.workspace_id AND e.id=f.event_id AND e.state='POSTED'
    JOIN event_revisions r ON r.id=e.current_revision_id;
CREATE VIEW claim_positions AS
    SELECT c.*,coalesce(a.recovered,0) recovered,
      CASE WHEN c.waived THEN 0 ELSE c.expected_amount-coalesce(a.recovered,0) END outstanding
    FROM reimbursement_claims c LEFT JOIN LATERAL (
      SELECT sum(cash) recovered FROM current_claim_allocations a WHERE a.workspace_id=c.workspace_id AND a.claim_id=c.id
    ) a ON true;
CREATE TABLE equipment_records (
    id uuid PRIMARY KEY,workspace_id uuid NOT NULL,purchase_event_id uuid NOT NULL,
    description varchar(200) NOT NULL,acquisition_date date NOT NULL,business_use_percent numeric(5,2) NOT NULL CHECK(business_use_percent BETWEEN 0 AND 100),
    disposed_date date, version bigint NOT NULL DEFAULT 1, UNIQUE(purchase_event_id),
    FOREIGN KEY(workspace_id,purchase_event_id) REFERENCES financial_events(workspace_id,id),
    CHECK(disposed_date IS NULL OR disposed_date>=acquisition_date)
);
CREATE TABLE tax_plans (
    id uuid PRIMARY KEY,workspace_id uuid NOT NULL REFERENCES workspaces(id),year integer NOT NULL CHECK(year BETWEEN 2000 AND 9998),
    estimated_liability numeric(19,2) CHECK(estimated_liability>=0),notes varchar(2000),version bigint NOT NULL DEFAULT 1,
    UNIQUE(workspace_id,year),UNIQUE(workspace_id,id)
);
CREATE TABLE tax_payments (
    id uuid PRIMARY KEY,workspace_id uuid NOT NULL,plan_id uuid NOT NULL,event_id uuid NOT NULL,reference varchar(100),
    active boolean NOT NULL DEFAULT true,version bigint NOT NULL DEFAULT 1,
    UNIQUE(workspace_id,plan_id,id),
    FOREIGN KEY(workspace_id,plan_id) REFERENCES tax_plans(workspace_id,id),
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id)
);
CREATE UNIQUE INDEX tax_payment_active ON tax_payments(event_id) WHERE active;
CREATE TABLE tax_planned_payments (
    id uuid PRIMARY KEY,workspace_id uuid NOT NULL,plan_id uuid NOT NULL,due_date date NOT NULL,
    amount numeric(19,2) NOT NULL CHECK(amount>0),notes varchar(2000),completed_payment_id uuid,
    deleted boolean NOT NULL DEFAULT false,notified_at timestamptz,version bigint NOT NULL DEFAULT 1,
    FOREIGN KEY(workspace_id,plan_id) REFERENCES tax_plans(workspace_id,id),
    FOREIGN KEY(workspace_id,plan_id,completed_payment_id) REFERENCES tax_payments(workspace_id,plan_id,id)
);
CREATE INDEX tax_due_pending ON tax_planned_payments(due_date,id) WHERE NOT deleted AND completed_payment_id IS NULL AND notified_at IS NULL;
CREATE TABLE business_changes (
    id uuid PRIMARY KEY,workspace_id uuid NOT NULL REFERENCES workspaces(id),resource_id uuid NOT NULL,
    action varchar(32) NOT NULL,version bigint NOT NULL,reason varchar(500),facts jsonb NOT NULL,
    actor_id uuid NOT NULL REFERENCES identity_users(id),recorded_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX business_history ON business_changes(workspace_id,resource_id,recorded_at);
CREATE TRIGGER business_changes_immutable BEFORE UPDATE OR DELETE ON business_changes FOR EACH ROW EXECUTE FUNCTION guard_freelance_history();

-- Preserve the existing raw projection for immutable ledger history. All canonical consumers
-- use the classified projection below. Corrections retain exact cash reversal rows.
CREATE VIEW ledger_original_effects AS
    SELECT workspace_id,event_id,account_id,category_id,effect_type,effective_date,sum(signed_amount) amount
    FROM report_effects GROUP BY workspace_id,event_id,account_id,category_id,effect_type,effective_date HAVING sum(signed_amount)<>0;
CREATE VIEW freelance_cost_effects AS
    WITH costs AS (
      SELECT f.*,coalesce(l.target_event_id,f.event_id) cost_id,
        coalesce(c.nature,CASE WHEN f.effect_type='TAX_PAYMENT' THEN 'TAX' ELSE 'OPERATING' END) nature,coalesce(c.business_use_percent,100) percent,
        sum(-f.amount) OVER (PARTITION BY l.target_event_id ORDER BY f.effective_date,f.event_id ROWS UNBOUNDED PRECEDING) refund_through
      FROM ledger_original_effects f JOIN workspaces w ON w.id=f.workspace_id AND w.kind='FREELANCE'
      LEFT JOIN event_links l ON l.workspace_id=f.workspace_id AND l.source_event_id=f.event_id AND l.link_type='REFUND_OF'
      LEFT JOIN business_classifications c ON c.workspace_id=f.workspace_id AND c.event_id=coalesce(l.target_event_id,f.event_id)
      WHERE f.effect_type IN ('CONSUMPTION','TAX_PAYMENT')
    )
    SELECT *,CASE WHEN amount<0 THEN
      -(round(refund_through*percent/100,2)-round((refund_through+amount)*percent/100,2))
      ELSE round(amount*percent/100,2) END business_amount
    FROM costs;
CREATE OR REPLACE VIEW ledger_report_effects AS
    SELECT f.workspace_id,f.event_id,f.account_id,f.category_id,f.effect_type,f.effective_date,f.amount
    FROM ledger_original_effects f JOIN workspaces w ON w.id=f.workspace_id
    WHERE w.kind<>'FREELANCE' OR f.effect_type NOT IN ('INCOME','CONSUMPTION','TAX_PAYMENT')
    UNION ALL
    SELECT f.workspace_id,f.event_id,f.account_id,f.category_id,
      CASE f.nature WHEN 'OPERATING' THEN 'CONSUMPTION' WHEN 'EQUIPMENT' THEN 'CAPITAL_COST'
        WHEN 'REIMBURSABLE' THEN 'REIMBURSABLE_COST' WHEN 'TAX' THEN 'TAX_PAYMENT' ELSE 'CONSUMPTION' END::varchar(24),
      f.effective_date,CASE WHEN f.nature='PERSONAL' THEN 0 WHEN f.nature='OPERATING' THEN f.business_amount ELSE f.amount END
    FROM freelance_cost_effects f
    UNION ALL
    SELECT f.workspace_id,f.event_id,f.account_id,f.category_id,'INCOME'::varchar(24),f.effective_date,f.amount-coalesce(r.claim_cash,0)
    FROM ledger_original_effects f JOIN workspaces w ON w.id=f.workspace_id AND w.kind='FREELANCE'
    LEFT JOIN freelance_receipts s ON s.workspace_id=f.workspace_id AND s.event_id=f.event_id
    LEFT JOIN receipt_revisions r ON r.workspace_id=s.workspace_id AND r.event_id=s.event_id AND r.version=s.version
    WHERE f.effect_type='INCOME'
    UNION ALL
    SELECT f.workspace_id,f.event_id,f.account_id,f.category_id,'REIMBURSEMENT_RECOVERY'::varchar(24),f.effective_date,r.claim_cash
    FROM ledger_original_effects f JOIN freelance_receipts s ON s.workspace_id=f.workspace_id AND s.event_id=f.event_id
    JOIN receipt_revisions r ON r.workspace_id=s.workspace_id AND r.event_id=s.event_id AND r.version=s.version
    WHERE f.effect_type='INCOME' AND r.claim_cash>0;

-- Recheck the final published allocation when the transaction commits.
CREATE FUNCTION check_business_receipt() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE expected_cash numeric; assigned_cash numeric; invoice_cash numeric; actual_cash numeric;
BEGIN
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
CREATE CONSTRAINT TRIGGER business_receipt_totals AFTER INSERT OR UPDATE ON freelance_receipts
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_business_receipt();
CREATE CONSTRAINT TRIGGER business_claim_totals AFTER INSERT ON receipt_claim_allocations
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_business_receipt();
