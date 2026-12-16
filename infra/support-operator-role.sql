-- Run with the migration administrator, in the intended database only.
-- This group has no login; grant it to a named operator login provisioned separately.
DO $$ BEGIN
 IF NOT EXISTS(SELECT FROM pg_roles WHERE rolname='finance_support_operator') THEN
  CREATE ROLE finance_support_operator NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
 END IF;
END $$;
GRANT USAGE ON SCHEMA public TO finance_support_operator;
GRANT SELECT ON support_operator_queue TO finance_support_operator;
GRANT SELECT(id,state,expires_at), UPDATE(state) ON support_requests TO finance_support_operator;
GRANT INSERT(request_id,action) ON support_operator_audit TO finance_support_operator;
GRANT USAGE ON SEQUENCE support_operator_audit_id_seq TO finance_support_operator;
-- Never grant this group the application role, table-wide SELECT, object keys or migration rights.
