CREATE TABLE private_objects (
    id uuid PRIMARY KEY, owner_id uuid NOT NULL, purpose varchar(8) NOT NULL CHECK(purpose IN ('IMPORT','EXPORT')),
    key_version varchar(32) NOT NULL, byte_count integer NOT NULL CHECK(byte_count >= 0),
    expires_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN ('PENDING','READY','DELETE_PENDING')),
    created_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE INDEX private_objects_owner ON private_objects(owner_id);
CREATE INDEX private_objects_expiry ON private_objects(expires_at);
