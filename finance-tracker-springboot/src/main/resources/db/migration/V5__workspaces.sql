CREATE TABLE workspaces (
    id uuid PRIMARY KEY, kind varchar(16) NOT NULL CHECK(kind IN ('PERSONAL','FREELANCE','HOUSEHOLD')),
    owner_user_id uuid NOT NULL REFERENCES identity_users(id), name varchar(100) NOT NULL,
    currency char(3) NOT NULL DEFAULT 'INR' CHECK(currency='INR'), timezone varchar(64) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','CLOSING','CLOSED')),
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    updated_at timestamptz NOT NULL DEFAULT current_timestamp, last_member_activity_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE UNIQUE INDEX workspace_private_owner ON workspaces(owner_user_id,kind) WHERE kind IN ('PERSONAL','FREELANCE') AND status<>'CLOSED';
CREATE INDEX workspace_owner ON workspaces(owner_user_id);
CREATE TABLE memberships (
    workspace_id uuid NOT NULL REFERENCES workspaces(id), user_id uuid NOT NULL REFERENCES identity_users(id),
    role varchar(8) NOT NULL CHECK(role IN ('OWNER','MEMBER')),
    status varchar(8) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','REMOVED','LEFT')),
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), joined_at timestamptz NOT NULL DEFAULT current_timestamp,
    ended_at timestamptz, PRIMARY KEY(workspace_id,user_id)
);
CREATE UNIQUE INDEX membership_one_owner ON memberships(workspace_id) WHERE role='OWNER' AND status='ACTIVE';
CREATE INDEX membership_user ON memberships(user_id,status);
ALTER TABLE workspaces ADD CONSTRAINT workspace_owner_membership FOREIGN KEY(id,owner_user_id)
    REFERENCES memberships(workspace_id,user_id) DEFERRABLE INITIALLY DEFERRED;
-- Final transaction state must contain the owner role, including after multi-row transfer.
CREATE FUNCTION check_workspace_owner() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE workspace_key uuid;
BEGIN
    IF TG_TABLE_NAME='workspaces' THEN workspace_key=COALESCE(NEW.id,OLD.id);
    ELSE workspace_key=COALESCE(NEW.workspace_id,OLD.workspace_id); END IF;
    IF EXISTS(SELECT 1 FROM workspaces w WHERE w.id=workspace_key AND NOT EXISTS
        (SELECT 1 FROM memberships m WHERE m.workspace_id=w.id AND m.user_id=w.owner_user_id AND m.role='OWNER' AND m.status='ACTIVE'))
    THEN RAISE EXCEPTION 'Workspace requires its active owner' USING ERRCODE='23514'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER workspace_owner_check AFTER INSERT OR UPDATE ON workspaces
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_workspace_owner();
CREATE CONSTRAINT TRIGGER membership_owner_check AFTER INSERT OR UPDATE OR DELETE ON memberships
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_workspace_owner();
CREATE TABLE participants (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id), user_id uuid,
    kind varchar(12) NOT NULL CHECK(kind IN ('ADULT','DEPENDENT')), alias varchar(100),
    responsible_participant_id uuid, active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(workspace_id,id), UNIQUE(workspace_id,user_id),
    FOREIGN KEY(workspace_id,user_id) REFERENCES memberships(workspace_id,user_id),
    FOREIGN KEY(workspace_id,responsible_participant_id) REFERENCES participants(workspace_id,id),
    CHECK((kind='ADULT' AND user_id IS NOT NULL AND responsible_participant_id IS NULL AND alias IS NULL)
       OR (kind='DEPENDENT' AND user_id IS NULL AND responsible_participant_id IS NOT NULL AND alias IS NOT NULL)),
    CHECK(responsible_participant_id IS NULL OR responsible_participant_id<>id)
);
CREATE INDEX participant_responsible ON participants(workspace_id,responsible_participant_id);
CREATE TABLE invitations (
    id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id), invited_by uuid NOT NULL REFERENCES identity_users(id),
    email_digest char(64) NOT NULL, email_cipher bytea, key_version varchar(32) NOT NULL, token_digest char(64) NOT NULL UNIQUE,
    state varchar(12) NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','ACCEPTED','REVOKED','EXPIRED')),
    accepted_by uuid REFERENCES identity_users(id), expires_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 1 CHECK(version>0), created_at timestamptz NOT NULL DEFAULT current_timestamp,
    updated_at timestamptz NOT NULL DEFAULT current_timestamp,
    UNIQUE(workspace_id,id)
);
CREATE UNIQUE INDEX invitation_pending_email ON invitations(workspace_id,email_digest) WHERE state='PENDING';
CREATE INDEX invitation_expiry ON invitations(expires_at);
CREATE INDEX invitation_actor ON invitations(invited_by);
CREATE INDEX invitation_accepted_actor ON invitations(accepted_by);
CREATE TABLE invitation_mail (
    id uuid PRIMARY KEY REFERENCES invitations(id), key_version varchar(32) NOT NULL, envelope bytea,
    sent_at timestamptz
);
ALTER TABLE command_receipts ADD CONSTRAINT receipt_workspace FOREIGN KEY(workspace_id) REFERENCES workspaces(id);
CREATE INDEX receipt_workspace ON command_receipts(workspace_id);
