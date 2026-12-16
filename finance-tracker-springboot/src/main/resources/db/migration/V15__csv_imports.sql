CREATE TABLE imports (
    id uuid PRIMARY KEY,workspace_id uuid NOT NULL,account_id uuid NOT NULL,
    owner_user_id uuid NOT NULL REFERENCES identity_users(id),file_digest char(64) NOT NULL,
    byte_count integer NOT NULL CHECK(byte_count BETWEEN 1 AND 5242880),object_id uuid,
    state varchar(24) NOT NULL CHECK(state IN ('UPLOADING','UPLOADED','VALIDATING','REVIEW_REQUIRED','READY','COMMITTING','COMPLETED','PARTIAL','FAILED','CANCELLED','EXPIRED','UNDOING')),
    delimiter varchar(12) NOT NULL,mapping jsonb,headers jsonb,total_rows integer NOT NULL DEFAULT 0 CHECK(total_rows BETWEEN 0 AND 2000),
    errors jsonb NOT NULL DEFAULT '[]',duplicate_file boolean NOT NULL DEFAULT false,
    security_version bigint,undo_command uuid,undo_reason varchar(500),version bigint NOT NULL DEFAULT 1,
    created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL,preview_purged boolean NOT NULL DEFAULT false,
    UNIQUE(workspace_id,id),FOREIGN KEY(workspace_id,account_id) REFERENCES accounts(workspace_id,id)
);
CREATE UNIQUE INDEX one_import_upload ON imports(owner_user_id) WHERE state IN ('UPLOADING','UPLOADED','VALIDATING');
CREATE UNIQUE INDEX one_import_commit ON imports(workspace_id) WHERE state IN ('COMMITTING','UNDOING');
CREATE INDEX import_history ON imports(workspace_id,owner_user_id,id);
CREATE INDEX import_digest ON imports(owner_user_id,workspace_id,account_id,file_digest);
CREATE INDEX import_expiry ON imports(expires_at,id) WHERE NOT preview_purged;
CREATE TABLE import_rows (
    import_id uuid NOT NULL REFERENCES imports(id) ON DELETE CASCADE,
    row_number integer NOT NULL CHECK(row_number BETWEEN 1 AND 2000),preview jsonb NOT NULL,
    PRIMARY KEY(import_id,row_number)
);
-- Durable results outlive raw and normalized staging content. No descriptions/cells here.
CREATE TABLE import_row_receipts (
    import_id uuid NOT NULL,workspace_id uuid NOT NULL,row_number integer NOT NULL CHECK(row_number BETWEEN 1 AND 2000),
    outcome varchar(16) NOT NULL CHECK(outcome IN ('IMPORTED','LINKED','SKIPPED','FAILED','CANCELLED')),
    event_id uuid,event_version bigint,fingerprint char(64),error_code varchar(100),
    undo_requested boolean NOT NULL DEFAULT false,undo_outcome varchar(16),undo_error varchar(100),
    PRIMARY KEY(import_id,row_number),
    FOREIGN KEY(workspace_id,import_id) REFERENCES imports(workspace_id,id) ON DELETE CASCADE,
    FOREIGN KEY(workspace_id,event_id) REFERENCES financial_events(workspace_id,id)
);
CREATE INDEX import_event_result ON import_row_receipts(workspace_id,event_id);
ALTER TABLE financial_events ADD COLUMN import_id uuid, ADD COLUMN import_row_number integer;
ALTER TABLE financial_events ADD CONSTRAINT csv_provenance CHECK ((import_id IS NULL AND import_row_number IS NULL) OR (source='CSV' AND import_id IS NOT NULL AND import_row_number BETWEEN 1 AND 2000));
CREATE UNIQUE INDEX event_import_row ON financial_events(import_id,import_row_number) WHERE import_id IS NOT NULL;
