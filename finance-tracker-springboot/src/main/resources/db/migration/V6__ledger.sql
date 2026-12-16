CREATE TABLE accounts (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    name varchar(100) NOT NULL, normalized_name varchar(100) NOT NULL,
    type varchar(12) NOT NULL CHECK(type IN ('CASH','BANK','WALLET','CREDIT_CARD')),
    currency char(3) NOT NULL DEFAULT 'INR' CHECK(currency='INR'), archived boolean NOT NULL DEFAULT false,
    opening_date date NOT NULL, opening_event_id uuid,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_by uuid NOT NULL REFERENCES identity_users(id),
    created_at timestamptz NOT NULL DEFAULT current_timestamp, updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(workspace_id,id), UNIQUE(workspace_id,normalized_name)
);
CREATE TABLE categories (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    name varchar(100) NOT NULL, normalized_name varchar(100) NOT NULL,
    applicable_type varchar(7) NOT NULL CHECK(applicable_type IN ('INCOME','EXPENSE')),
    is_default boolean NOT NULL DEFAULT false, archived boolean NOT NULL DEFAULT false,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(workspace_id,id), UNIQUE(workspace_id,applicable_type,normalized_name),
    CHECK(NOT is_default OR (NOT archived AND name='Uncategorized'))
);
CREATE UNIQUE INDEX category_default ON categories(workspace_id,applicable_type) WHERE is_default;
CREATE TABLE financial_events (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    kind varchar(24) NOT NULL, state varchar(6) NOT NULL DEFAULT 'POSTED' CHECK(state IN ('POSTED','VOIDED')),
    current_revision_id uuid, creator_user_id uuid NOT NULL REFERENCES identity_users(id),
    source varchar(10) NOT NULL CHECK(source IN ('MANUAL','CSV','RECURRING','MIGRATED')),
    command_id uuid NOT NULL, operation_group_id uuid NOT NULL,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    updated_at timestamptz NOT NULL DEFAULT current_timestamp, UNIQUE(workspace_id,id)
);
CREATE INDEX event_workspace_order ON financial_events(workspace_id,created_at DESC,id DESC);
CREATE INDEX event_group ON financial_events(operation_group_id);
CREATE INDEX event_creator ON financial_events(creator_user_id);
CREATE TABLE event_revisions (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, event_id uuid NOT NULL, revision_no bigint NOT NULL CHECK(revision_no>0),
    effective_date date NOT NULL, title varchar(200) NOT NULL, notes varchar(2000),
    amount numeric(19,2) NOT NULL, currency char(3) NOT NULL DEFAULT 'INR' CHECK(currency='INR'), reason varchar(500),
    actor_user_id uuid NOT NULL REFERENCES identity_users(id), recorded_at timestamptz NOT NULL DEFAULT current_timestamp,
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id),
    UNIQUE(workspace_id,event_id,id), UNIQUE(event_id,revision_no)
);
CREATE INDEX revision_date ON event_revisions(workspace_id,effective_date,event_id);
CREATE INDEX revision_actor ON event_revisions(actor_user_id);
ALTER TABLE financial_events ADD CONSTRAINT event_current_revision FOREIGN KEY(workspace_id,id,current_revision_id)
    REFERENCES event_revisions(workspace_id,event_id,id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE accounts ADD CONSTRAINT account_opening FOREIGN KEY(workspace_id,opening_event_id) REFERENCES financial_events(workspace_id,id);
CREATE INDEX account_opening ON accounts(workspace_id,opening_event_id);
CREATE INDEX account_creator ON accounts(created_by);
CREATE TABLE account_postings (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, account_id uuid NOT NULL, event_id uuid NOT NULL, revision_id uuid NOT NULL,
    signed_amount numeric(19,2) NOT NULL, effective_date date NOT NULL, reversal_of uuid UNIQUE,
    FOREIGN KEY(workspace_id,account_id) REFERENCES accounts(workspace_id,id),
    FOREIGN KEY(workspace_id,event_id,revision_id) REFERENCES event_revisions(workspace_id,event_id,id),
    UNIQUE(workspace_id,id), FOREIGN KEY(workspace_id,reversal_of) REFERENCES account_postings(workspace_id,id)
);
CREATE INDEX posting_position ON account_postings(workspace_id,account_id,effective_date,id);
CREATE INDEX posting_revision ON account_postings(workspace_id,event_id,revision_id);
CREATE TABLE report_effects (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL, event_id uuid NOT NULL, revision_id uuid NOT NULL, category_id uuid,
    effect_type varchar(24) NOT NULL CHECK(effect_type IN ('INCOME','CONSUMPTION','REIMBURSEMENT_RECOVERY','CAPITAL_COST','TAX_PAYMENT','ADJUSTMENT','REIMBURSABLE_COST')),
    signed_amount numeric(19,2) NOT NULL, effective_date date NOT NULL, reversal_of uuid UNIQUE,
    FOREIGN KEY(workspace_id,event_id,revision_id) REFERENCES event_revisions(workspace_id,event_id,id),
    FOREIGN KEY(workspace_id,category_id) REFERENCES categories(workspace_id,id),
    UNIQUE(workspace_id,id), FOREIGN KEY(workspace_id,reversal_of) REFERENCES report_effects(workspace_id,id)
);
CREATE INDEX effect_report ON report_effects(workspace_id,effective_date,category_id,effect_type);
CREATE INDEX effect_revision ON report_effects(workspace_id,event_id,revision_id);
CREATE INDEX effect_category ON report_effects(workspace_id,category_id);
CREATE TABLE event_links (
    workspace_id uuid NOT NULL, source_event_id uuid NOT NULL, target_event_id uuid NOT NULL,
    link_type varchar(24) NOT NULL, operation_group_id uuid NOT NULL,
    PRIMARY KEY(workspace_id,source_event_id,target_event_id,link_type),
    FOREIGN KEY(workspace_id,source_event_id) REFERENCES financial_events(workspace_id,id),
    FOREIGN KEY(workspace_id,target_event_id) REFERENCES financial_events(workspace_id,id), CHECK(source_event_id<>target_event_id)
);
CREATE INDEX event_link_target ON event_links(workspace_id,target_event_id);
CREATE TABLE usage_counters (
    workspace_id uuid PRIMARY KEY REFERENCES workspaces(id), active_event_count integer NOT NULL DEFAULT 0 CHECK(active_event_count BETWEEN 0 AND 10000),
    account_count integer NOT NULL DEFAULT 0 CHECK(account_count BETWEEN 0 AND 20)
);
CREATE TABLE capacity_reservations (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id),
    reserved_event_count integer NOT NULL CHECK(reserved_event_count BETWEEN 1 AND 2000),
    consumed_count integer NOT NULL DEFAULT 0 CHECK(consumed_count>=0 AND consumed_count<=reserved_event_count),
    expires_at timestamptz NOT NULL, UNIQUE(workspace_id,id)
);
CREATE INDEX reservation_expiry ON capacity_reservations(workspace_id,expires_at);
-- Financial history is append-only. M18 must introduce an explicitly privileged purge path.
CREATE FUNCTION reject_ledger_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Financial history is append only' USING ERRCODE='23514'; END $$;
CREATE TRIGGER immutable_revision BEFORE UPDATE OR DELETE ON event_revisions FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_posting BEFORE UPDATE OR DELETE ON account_postings FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE TRIGGER immutable_effect BEFORE UPDATE OR DELETE ON report_effects FOR EACH ROW EXECUTE FUNCTION reject_ledger_mutation();
CREATE FUNCTION check_ledger_reversal() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE original record;
BEGIN
    IF NEW.reversal_of IS NULL THEN RETURN NEW; END IF;
    IF TG_TABLE_NAME='account_postings' THEN
        SELECT * INTO original FROM account_postings WHERE id=NEW.reversal_of;
        IF original.account_id IS DISTINCT FROM NEW.account_id THEN RAISE EXCEPTION 'Invalid reversal account' USING ERRCODE='23514'; END IF;
    ELSE
        SELECT * INTO original FROM report_effects WHERE id=NEW.reversal_of;
        IF original.category_id IS DISTINCT FROM NEW.category_id OR original.effect_type IS DISTINCT FROM NEW.effect_type THEN
            RAISE EXCEPTION 'Invalid reversal classification' USING ERRCODE='23514'; END IF;
    END IF;
    IF original.id IS NULL OR original.reversal_of IS NOT NULL OR original.workspace_id<>NEW.workspace_id OR original.event_id<>NEW.event_id
       OR original.signed_amount<>-NEW.signed_amount OR original.effective_date<>NEW.effective_date THEN
        RAISE EXCEPTION 'Reversal must negate its original exactly' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER posting_reversal BEFORE INSERT ON account_postings FOR EACH ROW EXECUTE FUNCTION check_ledger_reversal();
CREATE TRIGGER effect_reversal BEFORE INSERT ON report_effects FOR EACH ROW EXECUTE FUNCTION check_ledger_reversal();
CREATE FUNCTION seed_workspace_ledger() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO usage_counters(workspace_id) VALUES(NEW.id);
    INSERT INTO categories(id,workspace_id,name,normalized_name,applicable_type,is_default)
    VALUES(gen_random_uuid(),NEW.id,'Uncategorized','uncategorized','INCOME',true),
          (gen_random_uuid(),NEW.id,'Uncategorized','uncategorized','EXPENSE',true);
    RETURN NEW;
END $$;
CREATE TRIGGER workspace_ledger_defaults AFTER INSERT ON workspaces FOR EACH ROW EXECUTE FUNCTION seed_workspace_ledger();
INSERT INTO usage_counters(workspace_id) SELECT id FROM workspaces;
INSERT INTO categories(id,workspace_id,name,normalized_name,applicable_type,is_default)
SELECT gen_random_uuid(),w.id,'Uncategorized','uncategorized',t.kind,true FROM workspaces w CROSS JOIN (VALUES('INCOME'),('EXPENSE')) t(kind);
