-- Run once with the bootstrap administrator. Passwords arrive through psql stdin
-- variables supplied by the initializer; never put them in arguments or logs.
\set ON_ERROR_STOP on
REVOKE ALL ON DATABASE finance FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE ROLE finance_owner NOLOGIN;
CREATE ROLE finance_migrator LOGIN NOINHERIT PASSWORD :'migrator_password';
CREATE ROLE finance_runtime LOGIN PASSWORD :'runtime_password';
CREATE ROLE finance_backup LOGIN PASSWORD :'backup_password';
GRANT finance_owner TO finance_migrator;
ALTER DATABASE finance OWNER TO finance_owner;
ALTER SCHEMA public OWNER TO finance_owner;
GRANT CONNECT ON DATABASE finance TO finance_migrator, finance_runtime, finance_backup;
GRANT USAGE ON SCHEMA public TO finance_runtime, finance_backup;
ALTER ROLE finance_runtime SET statement_timeout = '15s';
ALTER ROLE finance_runtime SET lock_timeout = '3s';
ALTER ROLE finance_runtime SET idle_in_transaction_session_timeout = '30s';
ALTER ROLE finance_backup SET default_transaction_read_only = on;
ALTER ROLE finance_backup SET statement_timeout = '15min';
ALTER ROLE finance_backup SET idle_in_transaction_session_timeout = '15min';
SET ROLE finance_owner;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO finance_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO finance_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO finance_backup;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON SEQUENCES TO finance_backup;
RESET ROLE;
