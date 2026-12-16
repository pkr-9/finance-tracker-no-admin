CREATE TABLE notifications (
 id uuid PRIMARY KEY, sequence bigserial UNIQUE NOT NULL,
 recipient_id uuid NOT NULL REFERENCES identity_users(id), security_version bigint NOT NULL,
 workspace_id uuid REFERENCES workspaces(id), membership_version bigint,
 source_type varchar(40) NOT NULL, source_reference uuid NOT NULL, source_version bigint NOT NULL,
 in_app boolean NOT NULL, email_eligible boolean NOT NULL,
 created_at timestamptz NOT NULL, expires_at timestamptz NOT NULL, read_at timestamptz,
 UNIQUE(recipient_id,source_type,source_reference,source_version)
);
CREATE INDEX notifications_recipient_page ON notifications(recipient_id,sequence DESC);
CREATE INDEX notifications_expiry ON notifications(expires_at,id);
CREATE TABLE notification_digest_clock (
 user_id uuid PRIMARY KEY REFERENCES identity_users(id), next_check_at timestamptz NOT NULL,
 last_reserved_at timestamptz
);
CREATE TABLE notification_digests (
 id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES identity_users(id),
 security_version bigint NOT NULL, local_date date NOT NULL, timezone varchar(64) NOT NULL,
 state varchar(16) NOT NULL CHECK(state IN ('QUEUED','RETRY','ACCEPTED','SUPPRESSED','FAILED')),
 created_at timestamptz NOT NULL, expires_at timestamptz NOT NULL, accepted_at timestamptz,
 provider_reference varchar(200), UNIQUE(user_id,local_date)
);
CREATE TABLE notification_digest_items (
 digest_id uuid NOT NULL REFERENCES notification_digests(id) ON DELETE CASCADE,
 notification_id uuid NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
 PRIMARY KEY(digest_id,notification_id), UNIQUE(notification_id)
);
CREATE TABLE notification_delivery_attempts (
 digest_id uuid NOT NULL REFERENCES notification_digests(id) ON DELETE CASCADE,
 attempt integer NOT NULL, state varchar(24) NOT NULL,
 attempted_at timestamptz NOT NULL, completed_at timestamptz,
 PRIMARY KEY(digest_id,attempt)
);
ALTER TABLE invoices ADD COLUMN due_notified_at timestamptz;
CREATE INDEX invoices_notice_due ON invoices(due_date,id) WHERE NOT draft AND void_date IS NULL AND due_notified_at IS NULL;
-- Completion and durable outbox record commit in the same transaction, including recovery paths.
CREATE FUNCTION enqueue_data_completion_notice() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE event_kind text; event_version bigint;
BEGIN
 IF TG_TABLE_NAME='exports' THEN
  IF NEW.state NOT IN ('READY','FAILED') THEN RETURN NEW; END IF;
  event_kind='EXPORT_FINISHED'; event_version=1;
 ELSE
  IF NEW.state NOT IN ('COMPLETED','PARTIAL','FAILED') THEN RETURN NEW; END IF;
  event_kind='IMPORT_FINISHED'; event_version=NEW.version;
 END IF;
 IF NEW.state=OLD.state THEN RETURN NEW; END IF;
 INSERT INTO outbox_events(id,event_type,aggregate_id,aggregate_version,payload_reference)
 VALUES(gen_random_uuid(),event_kind,NEW.id,event_version,NEW.id)
 ON CONFLICT(event_type,aggregate_id,aggregate_version) DO NOTHING;
 RETURN NEW;
END $$;
CREATE TRIGGER export_completion_notice AFTER UPDATE OF state ON exports FOR EACH ROW EXECUTE FUNCTION enqueue_data_completion_notice();
CREATE TRIGGER import_completion_notice AFTER UPDATE OF state ON imports FOR EACH ROW EXECUTE FUNCTION enqueue_data_completion_notice();
