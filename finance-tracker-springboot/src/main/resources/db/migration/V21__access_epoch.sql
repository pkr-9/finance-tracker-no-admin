-- This row belongs to the live database. Backups retain the table but omit its data.
-- Seed an in-place upgrade without revoking existing access. A restore must start
-- with an empty table, including when migrating an older backup to this version.
CREATE TABLE access_epoch (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    epoch uuid NOT NULL DEFAULT gen_random_uuid()
);
INSERT INTO access_epoch DEFAULT VALUES;
