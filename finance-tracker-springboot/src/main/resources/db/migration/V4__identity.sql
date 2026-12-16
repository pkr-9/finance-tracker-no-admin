-- Separate from the untouched legacy users table. M20 owns explicit legacy conversion.
CREATE TABLE identity_users (
    id uuid PRIMARY KEY, normalized_email varchar(254) NOT NULL UNIQUE,
    normalized_username varchar(64) NOT NULL UNIQUE, display_name varchar(100) NOT NULL,
    password_hash varchar(512) NOT NULL, email_verified_at timestamptz,
    status varchar(24) NOT NULL DEFAULT 'PENDING_VERIFICATION' CHECK(status IN ('ACTIVE','PENDING_VERIFICATION','DELETING')),
    security_version bigint NOT NULL DEFAULT 1 CHECK(security_version > 0),
    preferred_timezone varchar(64) NOT NULL DEFAULT 'Asia/Kolkata', adult_attested_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 1 CHECK(version > 0), created_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE TABLE policy_acceptances (
    user_id uuid NOT NULL REFERENCES identity_users(id), terms_version varchar(64) NOT NULL,
    privacy_version varchar(64) NOT NULL, accepted_at timestamptz NOT NULL,
    PRIMARY KEY(user_id, terms_version, privacy_version)
);
-- Serializes launch-cap and unique-identifier checks across instances.
CREATE TABLE identity_registration_gate (id integer PRIMARY KEY CHECK(id=1));
INSERT INTO identity_registration_gate VALUES (1);
CREATE TABLE spring_session (
    primary_id char(36) PRIMARY KEY, session_id char(36) NOT NULL UNIQUE,
    creation_time bigint NOT NULL, last_access_time bigint NOT NULL, max_inactive_interval integer NOT NULL,
    expiry_time bigint NOT NULL, principal_name varchar(100)
);
CREATE INDEX spring_session_expiry ON spring_session(expiry_time);
CREATE INDEX spring_session_principal ON spring_session(principal_name);
CREATE TABLE spring_session_attributes (
    session_primary_id char(36) NOT NULL REFERENCES spring_session(primary_id) ON DELETE CASCADE,
    attribute_name varchar(200) NOT NULL, attribute_bytes bytea NOT NULL,
    PRIMARY KEY(session_primary_id,attribute_name)
);
CREATE TABLE session_metadata (
    public_id uuid PRIMARY KEY, session_id varchar(128) NOT NULL UNIQUE,
    user_id uuid NOT NULL REFERENCES identity_users(id), security_version bigint NOT NULL,
    authenticated_at timestamptz NOT NULL, absolute_expires_at timestamptz NOT NULL,
    reauthenticated_at timestamptz, last_seen_at timestamptz NOT NULL,
    last_user_activity_at timestamptz NOT NULL, device_label varchar(64) NOT NULL
);
CREATE INDEX identity_sessions_user ON session_metadata(user_id);
CREATE TABLE identity_tokens (
    id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES identity_users(id),
    purpose varchar(16) NOT NULL CHECK(purpose IN ('VERIFY','RESET','EMAIL')),
    digest char(64) NOT NULL UNIQUE, proposed_email varchar(254),
    expires_at timestamptz NOT NULL, consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE UNIQUE INDEX identity_token_live ON identity_tokens(user_id,purpose) WHERE consumed_at IS NULL;
-- The token table contains ONLY digests. Durable email needs a short-lived encrypted envelope;
-- authenticated encryption binds it to this delivery UUID, and removes it on send/expiry/reissue.
CREATE TABLE identity_mail (
    id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES identity_users(id),
    token_id uuid REFERENCES identity_tokens(id), key_version varchar(32) NOT NULL,
    envelope bytea, expires_at timestamptz NOT NULL, sent_at timestamptz
);
CREATE INDEX identity_mail_expiry ON identity_mail(expires_at);
CREATE TABLE identity_login_attempts (
    digest char(64) PRIMARY KEY, attempts integer NOT NULL CHECK(attempts >= 0),
    expires_at timestamptz NOT NULL, next_allowed_at timestamptz NOT NULL
);
ALTER TABLE command_receipts ADD CONSTRAINT command_actor_identity FOREIGN KEY(actor_user_id) REFERENCES identity_users(id);
ALTER TABLE platform_audit ADD CONSTRAINT audit_actor_identity FOREIGN KEY(actor_id) REFERENCES identity_users(id);
ALTER TABLE private_objects ADD CONSTRAINT object_owner_identity FOREIGN KEY(owner_id) REFERENCES identity_users(id);
