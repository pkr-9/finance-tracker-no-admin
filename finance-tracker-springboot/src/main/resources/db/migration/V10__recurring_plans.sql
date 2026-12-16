-- Plans are separate from cash. Legacy recurring_expenses remains isolated until M20.
CREATE TABLE recurring_rules (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    owner_user_id uuid NOT NULL REFERENCES identity_users(id), name varchar(100) NOT NULL,
    state varchar(12) NOT NULL DEFAULT 'ACTIVE' CHECK(state IN ('ACTIVE','PAUSED','STOPPED')),
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), active_revision bigint NOT NULL DEFAULT 1,
    generated_through date, paused_day date, stopped_day date,
    next_check_at timestamptz NOT NULL DEFAULT current_timestamp,
    created_at timestamptz NOT NULL DEFAULT current_timestamp, updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(workspace_id,id)
);
CREATE INDEX recurring_rule_area ON recurring_rules(workspace_id,id);
CREATE INDEX recurring_rule_poll ON recurring_rules(next_check_at,id) WHERE state<>'PAUSED';
CREATE TABLE recurring_revisions (
    rule_id uuid NOT NULL, workspace_id uuid NOT NULL, rule_version bigint NOT NULL,
    valid_from date NOT NULL, valid_through date,
    frequency varchar(8) NOT NULL CHECK(frequency IN ('DAILY','WEEKLY','MONTHLY','YEARLY')),
    repeat_interval integer NOT NULL CHECK(repeat_interval BETWEEN 1 AND 12),
    start_date date NOT NULL, end_date date CHECK(end_date>=start_date),
    day_of_month integer CHECK(day_of_month BETWEEN 1 AND 31), timezone varchar(64) NOT NULL,
    template_kind varchar(16) NOT NULL CHECK(template_kind IN ('BASIC','HOUSEHOLD')), template jsonb NOT NULL,
    direction varchar(8) NOT NULL CHECK(direction IN ('INCOME','EXPENSE')),
    expected_amount numeric(19,2) NOT NULL CHECK(expected_amount>0 AND expected_amount<=999999999.99),
    account_id uuid, category_id uuid NOT NULL, title varchar(200) NOT NULL,
    reason varchar(500), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    PRIMARY KEY(rule_id,rule_version), UNIQUE(workspace_id,rule_id,rule_version),
    FOREIGN KEY(workspace_id,rule_id) REFERENCES recurring_rules(workspace_id,id),
    FOREIGN KEY(workspace_id,account_id) REFERENCES accounts(workspace_id,id),
    FOREIGN KEY(workspace_id,category_id) REFERENCES categories(workspace_id,id),
    CHECK(frequency='MONTHLY' OR day_of_month IS NULL),
    CHECK(extract(year FROM start_date) BETWEEN 1 AND 9999),
    CHECK(end_date IS NULL OR extract(year FROM end_date) BETWEEN 1 AND 9999)
);
ALTER TABLE recurring_rules ADD CONSTRAINT active_recurring_revision FOREIGN KEY(id,active_revision)
    REFERENCES recurring_revisions(rule_id,rule_version) DEFERRABLE INITIALLY DEFERRED;
CREATE TABLE recurring_occurrences (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, rule_id uuid NOT NULL, due_date date NOT NULL,
    rule_version bigint NOT NULL, state varchar(12) NOT NULL DEFAULT 'EXPECTED' CHECK(state IN ('EXPECTED','POSTED','SKIPPED')),
    event_id uuid, version bigint NOT NULL DEFAULT 1 CHECK(version>0), reason varchar(500),
    cancelled boolean NOT NULL DEFAULT false, notified_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT current_timestamp, updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(rule_id,due_date), UNIQUE(workspace_id,id),
    FOREIGN KEY(workspace_id,rule_id,rule_version) REFERENCES recurring_revisions(workspace_id,rule_id,rule_version),
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id),
    CHECK((state='POSTED')=(event_id IS NOT NULL)), CHECK(NOT cancelled OR state='EXPECTED'),
    CHECK(extract(year FROM due_date) BETWEEN 1 AND 9999)
);
CREATE UNIQUE INDEX occurrence_actual_once ON recurring_occurrences(event_id) WHERE event_id IS NOT NULL;
CREATE INDEX occurrence_area_date ON recurring_occurrences(workspace_id,due_date,id) WHERE NOT cancelled;
CREATE INDEX occurrence_due ON recurring_occurrences(rule_id,due_date,id) WHERE state='EXPECTED' AND NOT cancelled AND notified_at IS NULL;
CREATE TABLE recurring_pauses (
    id uuid PRIMARY KEY, rule_id uuid NOT NULL REFERENCES recurring_rules(id),
    from_date date NOT NULL, through_date date NOT NULL CHECK(through_date>=from_date),
    missed_policy varchar(16) NOT NULL CHECK(missed_policy IN ('KEEP_EXPECTED','SKIP')),
    created_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE TABLE recurring_outcomes (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, occurrence_id uuid NOT NULL,
    occurrence_version bigint NOT NULL, action varchar(24) NOT NULL,
    actor_user_id uuid REFERENCES identity_users(id), previous_event_id uuid, event_id uuid,
    reason varchar(500), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(workspace_id,occurrence_id) REFERENCES recurring_occurrences(workspace_id,id),
    FOREIGN KEY(workspace_id,previous_event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id),
    UNIQUE(occurrence_id,occurrence_version)
);
CREATE TRIGGER immutable_recurring_outcome BEFORE UPDATE OR DELETE ON recurring_outcomes FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_recurring_pause BEFORE UPDATE OR DELETE ON recurring_pauses FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE FUNCTION preserve_recurring_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Recurring revision history is immutable' USING ERRCODE='23514'; END IF;
    IF (to_jsonb(NEW)-'valid_through') IS DISTINCT FROM (to_jsonb(OLD)-'valid_through') OR OLD.valid_through IS NOT NULL
       OR NEW.valid_through IS NULL THEN
        RAISE EXCEPTION 'Recurring revision history is immutable' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER immutable_recurring_revision BEFORE UPDATE OR DELETE ON recurring_revisions FOR EACH ROW EXECUTE FUNCTION preserve_recurring_revision();
