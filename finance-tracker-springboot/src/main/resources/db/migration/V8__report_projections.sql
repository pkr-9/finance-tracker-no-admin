-- Attribute effects to the account that produced them, including their exact reversals.
ALTER TABLE report_effects ADD COLUMN account_id uuid;
ALTER TABLE report_effects ADD CONSTRAINT effect_account FOREIGN KEY(workspace_id,account_id) REFERENCES accounts(workspace_id,id);
ALTER TABLE report_effects DISABLE TRIGGER immutable_effect;
UPDATE report_effects f SET account_id=p.account_id
FROM report_effects original JOIN financial_events e ON e.id=original.event_id
JOIN account_postings p ON p.revision_id=original.revision_id AND p.reversal_of IS NULL
WHERE original.id=coalesce(f.reversal_of,f.id) AND e.kind IN ('INCOME','EXPENSE','REFUND');
ALTER TABLE report_effects ENABLE TRIGGER immutable_effect;
CREATE INDEX effect_account_date ON report_effects(workspace_id,account_id,effective_date);
CREATE FUNCTION check_effect_account_reversal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.reversal_of IS NOT NULL AND NEW.account_id IS DISTINCT FROM
       (SELECT account_id FROM report_effects WHERE id=NEW.reversal_of) THEN
        RAISE EXCEPTION 'Invalid reversal account attribution' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER effect_account_reversal BEFORE INSERT ON report_effects FOR EACH ROW EXECUTE FUNCTION check_effect_account_reversal();

-- Views are the canonical actual report/export/drill-down contract. Never sum sign-filtered raw revisions.
CREATE VIEW ledger_report_effects AS
SELECT workspace_id,event_id,account_id,category_id,effect_type,effective_date,sum(signed_amount) AS amount
FROM report_effects GROUP BY workspace_id,event_id,account_id,category_id,effect_type,effective_date
HAVING sum(signed_amount)<>0;
CREATE VIEW ledger_report_movements AS
SELECT p.workspace_id,p.event_id,p.account_id,p.effective_date,e.kind,sum(p.signed_amount) AS amount
FROM account_postings p JOIN financial_events e ON e.workspace_id=p.workspace_id AND e.id=p.event_id
GROUP BY p.workspace_id,p.event_id,p.account_id,p.effective_date,e.kind HAVING sum(p.signed_amount)<>0;
CREATE VIEW ledger_report_contributions AS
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
    ('CASH_INFLOW',CASE WHEN p.amount>0 AND (s.report_scope='ACCOUNT' OR p.kind NOT IN ('OPENING','ADJUSTMENT','TRANSFER','TRANSFER_LEG')) THEN p.amount ELSE 0 END),
    ('CASH_OUTFLOW',CASE WHEN p.amount<0 AND (s.report_scope='ACCOUNT' OR p.kind NOT IN ('OPENING','ADJUSTMENT','TRANSFER','TRANSFER_LEG')) THEN -p.amount ELSE 0 END),
    ('OPENING_MOVEMENT',CASE WHEN p.kind='OPENING' THEN p.amount ELSE 0 END),
    ('ADJUSTMENT_MOVEMENT',CASE WHEN p.kind='ADJUSTMENT' THEN p.amount ELSE 0 END),
    ('TRANSFER_MOVEMENT',CASE WHEN p.kind IN ('TRANSFER','TRANSFER_LEG') THEN p.amount ELSE 0 END)
) v(measure,amount) WHERE v.amount<>0;
