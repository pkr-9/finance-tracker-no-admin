-- UUID actor/workspace constraints arrive with M04/M05. No protected v1 financial route exists yet.
CREATE TABLE command_receipts (
    actor_user_id uuid NOT NULL, command_id uuid NOT NULL, operation varchar(64) NOT NULL,
    workspace_id uuid, request_digest char(64) NOT NULL,
    resource_type varchar(64) NOT NULL, resource_id uuid NOT NULL,
    completed_at timestamptz NOT NULL DEFAULT current_timestamp,
    PRIMARY KEY (actor_user_id, command_id)
);
CREATE INDEX command_receipts_resource ON command_receipts(resource_type, resource_id);
CREATE TABLE outbox_events (
    id uuid PRIMARY KEY, event_type varchar(64) NOT NULL, aggregate_id uuid NOT NULL,
    aggregate_version bigint NOT NULL CHECK (aggregate_version > 0), payload_reference uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT current_timestamp, dispatched_at timestamptz,
    UNIQUE(event_type, aggregate_id, aggregate_version)
);
CREATE INDEX outbox_pending ON outbox_events(created_at) WHERE dispatched_at IS NULL;
CREATE TABLE jobs (
    id uuid PRIMARY KEY, type varchar(64) NOT NULL, deduplication_key uuid NOT NULL UNIQUE,
    payload_reference uuid NOT NULL, weight varchar(8) NOT NULL CHECK (weight IN ('LIGHT','HEAVY')),
    state varchar(16) NOT NULL DEFAULT 'READY' CHECK (state IN ('READY','RUNNING','SUCCEEDED','FAILED')),
    available_at timestamptz NOT NULL DEFAULT current_timestamp, lease_owner uuid, lease_expires_at timestamptz,
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5), last_error_code varchar(64),
    created_at timestamptz NOT NULL DEFAULT current_timestamp, finished_at timestamptz,
    CHECK ((state = 'RUNNING') = (lease_owner IS NOT NULL AND lease_expires_at IS NOT NULL))
);
CREATE INDEX jobs_claim ON jobs(weight, available_at) WHERE state IN ('READY','RUNNING');
CREATE TABLE rate_limit_windows (
    scope_digest char(64) NOT NULL, action varchar(64) NOT NULL, window_start timestamptz NOT NULL,
    count integer NOT NULL CHECK (count > 0), expires_at timestamptz NOT NULL,
    PRIMARY KEY (scope_digest, action, window_start)
);
CREATE INDEX rate_limit_expiry ON rate_limit_windows(expires_at);
CREATE TABLE platform_audit (
    id uuid PRIMARY KEY, actor_id uuid, action varchar(64) NOT NULL, resource_type varchar(64) NOT NULL,
    resource_id uuid NOT NULL, request_id uuid NOT NULL, created_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE INDEX platform_audit_parent ON platform_audit(resource_type, resource_id);
CREATE INDEX platform_audit_expiry ON platform_audit(created_at);
