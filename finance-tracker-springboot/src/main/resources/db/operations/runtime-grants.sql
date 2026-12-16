-- Executed by the schema owner after each successful Flyway migration.
\set ON_ERROR_STOP on
SET ROLE finance_owner;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO finance_runtime;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO finance_runtime;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO finance_backup;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO finance_backup;
REVOKE ALL ON TABLE flyway_schema_history FROM finance_runtime;
GRANT SELECT ON TABLE flyway_schema_history TO finance_runtime;
REVOKE ALL ON TABLE users,transactions,budgets,recurring_expenses,legacy_migration_runs,legacy_migration_mappings FROM finance_runtime;
RESET ROLE;
