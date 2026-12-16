-- Offline migration only; original four legacy tables are deliberately not dropped.
-- They may contain unknown owner data. Retirement removes their runtime consumers.
ALTER TABLE accounts ADD COLUMN legacy_reconstructed boolean NOT NULL DEFAULT false;
CREATE TABLE legacy_migration_runs (
    package_digest char(64) PRIMARY KEY,
    source_digest char(64) NOT NULL,
    completed_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE TABLE legacy_migration_mappings (
    package_digest char(64) NOT NULL REFERENCES legacy_migration_runs(package_digest),
    user_id uuid NOT NULL REFERENCES identity_users(id) ON DELETE CASCADE,
    source_table varchar(24) NOT NULL,
    source_id varchar(255) NOT NULL,
    target_id uuid NOT NULL,
    PRIMARY KEY(package_digest,source_table,source_id)
);
