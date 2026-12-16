CREATE TABLE support_requests (
 id uuid PRIMARY KEY, requester_id uuid REFERENCES identity_users(id),
 category varchar(16) NOT NULL CHECK(category IN ('ACCOUNT','IMPORT','EXPORT','BUG','PRIVACY','FEEDBACK','OTHER')),
 request_id uuid, state varchar(16) NOT NULL DEFAULT 'OPEN' CHECK(state IN ('OPEN','ACKNOWLEDGED','RESOLVED')),
 key_version varchar(32) NOT NULL, envelope bytea NOT NULL,
 created_at timestamptz NOT NULL, acknowledged_at timestamptz, resolved_at timestamptz,
 expires_at timestamptz NOT NULL
);
CREATE INDEX support_queue_order ON support_requests(state,created_at,id);
CREATE INDEX support_requester ON support_requests(requester_id,id);
CREATE INDEX support_expiry ON support_requests(expires_at,id);
CREATE TABLE support_operator_audit (
 id bigserial PRIMARY KEY, request_id uuid NOT NULL REFERENCES support_requests(id) ON DELETE CASCADE,
 action varchar(24) NOT NULL CHECK(action IN ('VIEWED','ACKNOWLEDGED','RESOLVED')),
 operator_name name NOT NULL DEFAULT session_user, recorded_at timestamptz NOT NULL DEFAULT current_timestamp
);
CREATE VIEW support_operator_queue AS
 SELECT id,category,request_id,state,created_at,acknowledged_at,resolved_at,expires_at,key_version,envelope
 FROM support_requests WHERE expires_at>current_timestamp;
CREATE FUNCTION support_transition() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN
 IF NEW.state=OLD.state THEN RETURN NEW; END IF;
 IF NOT ((OLD.state='OPEN' AND NEW.state IN ('ACKNOWLEDGED','RESOLVED')) OR (OLD.state='ACKNOWLEDGED' AND NEW.state='RESOLVED'))
 THEN RAISE EXCEPTION 'Invalid support transition' USING ERRCODE='23514'; END IF;
 NEW.acknowledged_at=coalesce(OLD.acknowledged_at,current_timestamp);
 IF NEW.state='RESOLVED' THEN
  NEW.resolved_at=current_timestamp;
  NEW.expires_at=least(OLD.expires_at,current_timestamp+interval '30 days');
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER support_transition_guard BEFORE UPDATE OF state ON support_requests FOR EACH ROW EXECUTE FUNCTION support_transition();
CREATE FUNCTION support_transition_audit() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
BEGIN
 IF NEW.state<>OLD.state THEN
  INSERT INTO public.support_operator_audit(request_id,action,operator_name) VALUES(NEW.id,NEW.state,session_user);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER support_transition_record AFTER UPDATE OF state ON support_requests FOR EACH ROW EXECUTE FUNCTION support_transition_audit();
REVOKE ALL ON FUNCTION support_transition_audit() FROM PUBLIC;
