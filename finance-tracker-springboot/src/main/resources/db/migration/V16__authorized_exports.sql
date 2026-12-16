CREATE TABLE exports (
    id uuid PRIMARY KEY, requester_id uuid NOT NULL REFERENCES identity_users(id),
    kind varchar(16) NOT NULL CHECK(kind IN ('TRANSACTIONS','HOUSEHOLD','FREELANCE','ACCOUNT')),
    workspace_id uuid REFERENCES workspaces(id), filters jsonb, scopes jsonb NOT NULL,
    security_version bigint NOT NULL,
    state varchar(12) NOT NULL CHECK(state IN ('QUEUED','RUNNING','READY','FAILED','EXPIRED')),
    object_id uuid, snapshot_at timestamptz, byte_count integer, digest char(64), error_code varchar(64),
    created_at timestamptz NOT NULL, expires_at timestamptz NOT NULL,
    CHECK((kind='ACCOUNT')=(workspace_id IS NULL)),
    CHECK(expires_at<=created_at+interval '24 hours')
);
CREATE UNIQUE INDEX one_active_export_per_requester ON exports(requester_id) WHERE state IN ('QUEUED','RUNNING');
CREATE INDEX export_expiry ON exports(expires_at,id);
