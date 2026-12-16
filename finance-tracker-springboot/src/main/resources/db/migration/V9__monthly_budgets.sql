-- The legacy budgets table remains untouched until the explicit M20 conversion.
CREATE TABLE monthly_budgets (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id), category_id uuid NOT NULL,
    month_start date NOT NULL CHECK(extract(day FROM month_start)=1 AND extract(year FROM month_start) BETWEEN 1 AND 9999),
    limit_amount numeric(19,2) NOT NULL CHECK(limit_amount BETWEEN 0 AND 999999999.99),
    alert_threshold_percent integer NOT NULL DEFAULT 80 CHECK(alert_threshold_percent BETWEEN 1 AND 100),
    alerts_enabled boolean NOT NULL DEFAULT true, last_spent numeric(19,2) NOT NULL DEFAULT 0,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_by uuid NOT NULL REFERENCES identity_users(id),
    created_at timestamptz NOT NULL DEFAULT current_timestamp, updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    deleted_at timestamptz, UNIQUE(workspace_id,id),
    FOREIGN KEY(workspace_id,category_id) REFERENCES categories(workspace_id,id)
);
CREATE UNIQUE INDEX budget_category_month ON monthly_budgets(workspace_id,category_id,month_start) WHERE deleted_at IS NULL;
CREATE INDEX budget_month ON monthly_budgets(workspace_id,month_start) WHERE deleted_at IS NULL;
CREATE TABLE budget_threshold_crossings (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, budget_id uuid NOT NULL, month_start date NOT NULL,
    threshold_percent integer NOT NULL CHECK(threshold_percent BETWEEN 1 AND 100),
    budget_version bigint NOT NULL CHECK(budget_version>0), category_id uuid NOT NULL,
    limit_amount numeric(19,2) NOT NULL, spent_amount numeric(19,2) NOT NULL,
    cause varchar(24) NOT NULL CHECK(cause IN ('BUDGET_CREATED','BUDGET_UPDATED','LEDGER_CHANGED')),
    created_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(workspace_id,budget_id) REFERENCES monthly_budgets(workspace_id,id),
    FOREIGN KEY(workspace_id,category_id) REFERENCES categories(workspace_id,id),
    UNIQUE(budget_id,month_start,threshold_percent)
);
-- M17 consumes these immutable snapshots by the outbox payload reference.
CREATE TRIGGER immutable_budget_crossing BEFORE UPDATE OR DELETE ON budget_threshold_crossings FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
