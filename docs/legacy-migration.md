# Legacy migration and runtime retirement

M20 provides an offline, deterministic conversion rehearsal for the original four-table application. It does not connect to an unknown deployment, reset a database, accept uploads through a public endpoint, or authorize production cutover. The current owner-approved scope is synthetic data in local containers. See [module scope](implementation-plan.md#m20--legacy-migration-rehearsal-and-runtime-retirement), [deployment operations](deployment-operations.md), and [verification evidence](m20-verification.md).

## Source and destination

The source is the original `users`, `transactions`, `budgets`, and `recurring_expenses` schema preserved in [synthetic fixtures](legacy-fixtures.md). The destination is a **fresh**, migrated target database through `V21__access_epoch.sql`. A populated target, including populated original tables, is refused. This is a separate-database conversion, not an in-place upgrade or merge of two ledgers.

V20 adds a reconstructed-account flag, an offline conversion-run record, and source-to-target mappings. Earlier Flyway files are immutable. Original tables remain in the schema because their real-world contents are unknown; no source table is dropped. Runtime grants deny the API access to all four legacy tables and both migration metadata tables. Backup and migration roles retain their intended privileges. Mapping rows cascade on identity deletion; digest-only run evidence can remain without user identifiers.

| Source | Conversion and explicit limits |
| --- | --- |
| User | Preserve UUID and supported BCrypt hash; normalize username/email using current conventions; reject normalized collisions. Create one private PERSONAL workspace, owner membership and adult participant. No historical record becomes shared. |
| Eligibility | Require recorded adult attestation, email verification, policy acceptance timestamp and accepted terms/privacy versions. The old schema does not prove these. Missing evidence quarantines the owner and associated rows; never invent acceptance. |
| Account | Create `Unassigned legacy account`, with a zero reference opening at the earliest actual date. CASH is a storage classification, not a claim that the source money was cash. Both list and detail explain that the balance is reconstructed. Reconcile against statements before treating it as verified. |
| Transaction | Preserve UUID, actual date, direction, exact decimal amount, title and notes. One immutable event/revision, signed account posting and report effect; source is MIGRATED. Opening values never become income. No synthetic payer/consumer splits, transfers or refunds are inferred. |
| Category | Require an explicit reviewed mapping for each owner, direction and original category. Stable UUIDs derive from owner, direction and normalized target name. Categories remain owner-scoped. Mapping to the reserved Uncategorized default is refused. |
| Budget | Preserve UUID/limit and normalize the source month to its first day. Category/month collisions block the package. Derive exact spent totals from accepted actual expenses; alerts start disabled for review. |
| Recurring expense | Preserve UUID, amount, category, monthly day or ISO weekday. Start at the cutover date/next matching weekday, retain six preview dates, and import PAUSED. Monthly day 31 clamps in short months and returns to 31 later. No overdue catch-up, occurrences, reminders or financial actuals are manufactured. |

The bounded tool accepts at most 100 source users, 100,000 rows per non-user source table, and 25 MiB per input file. Current destination caps still apply: at most 9,999 imported transactions plus the opening event, 198 custom categories plus two defaults, and 100 rules per user. Larger histories require a separately designed migration; these limits do not silently discard data.

## Review package

Entry points are [export SQL](../scripts/migration/export.sql), [planner/executor](../scripts/legacy-migrate.py), [validation](../scripts/migration/transform.py), and [SQL compiler](../scripts/migration/sql.py). They use Python's standard library. Execute from the repository root with Python 3.12+.

`export.sql` starts a repeatable-read, read-only transaction and returns a single JSON object with `format: 1` and the four named arrays. Amounts and dates are strings. Use a read-only source account and `psql -XqAt -v ON_ERROR_STOP=1 -f scripts/migration/export.sql`, redirecting output to a protected UTF-8 file. On Windows, avoid legacy shell redirection that produces UTF-16; explicitly write UTF-8 or use the operator's controlled export client. The Java rehearsal uses an independent source container database and never the current application database.

The decision file has this structure (fictional values only):

```json
{
  "format": 1,
  "synthetic": true,
  "cutoverAt": "2026-12-11T00:00:00Z",
  "users": {
    "00000000-0000-0000-0000-000000000001": {
      "adultAttestedAt": "2026-12-11T00:00:00Z",
      "emailVerifiedAt": "2026-12-11T00:00:00Z",
      "policyAcceptedAt": "2026-12-11T00:00:00Z",
      "termsVersion": "synthetic-v1",
      "privacyVersion": "synthetic-v1"
    }
  },
  "categories": {
    "[\"00000000-0000-0000-0000-000000000001\",\"EXPENSE\",\"Food\"]": "Groceries"
  }
}
```

Category keys use compact canonical JSON for `[user UUID, direction, original trimmed category]`. Supply every observed category, including those used only by a budget or recurring rule. Keep the owner-reviewed meaning of merged/renamed categories in the private decision record. Confirm policy versions against the intended deployment before any real conversion; this offline tool validates presence/timestamps, not the authenticity of legal acceptance evidence.

```text
python scripts/legacy-migrate.py plan --source .local/m20-source.json --decisions .local/m20-decisions.json --output .local/m20-package-001
```

The output directory must be new. Planning writes:

| File | Purpose |
| --- | --- |
| `review.json` | Source/accepted counts, per-user/per-month income and expense control totals, exceptions, deterministic ID/category mappings and paused-rule date previews. |
| `load.sql` | Only produced when every exception is resolved. Contains private identity/hash/financial data and one guarded atomic transaction. |
| `package.json` | Source, decisions, tool and exact target-schema hashes; cutover timestamp; file hashes; conversion identity and final reviewed package digest. |

**Any exception blocks the entire load.** Unknown fields, duplicate JSON keys/UUIDs, malformed dates, future actuals, numeric rather than string amounts, excess precision, unknown types, orphan ownership, unsupported hashes, missing eligibility/category decisions and target capacity conflicts must be resolved explicitly. There is no skip/quarantine-and-load switch. Review exception codes against the private source; invalid IDs are replaced with a non-identifying marker in exception output. Raw financial totals and mappings in the review file are still private.

UUID5 identifiers and canonical sorted source data make conversion repeatable. The final `packageDigest` binds both SQL and review bytes as well as source/decision/tool/schema identity. Retyping a hash from an unreviewed package is not a review. Any edited SQL/report, changed schema/tooling, extra file or unresolved exception requires regenerating and reviewing a new package. The database column `legacy_migration_runs.package_digest` stores the **conversion identity** (`conversionDigest`), whereas `last-legacy-migration.json` records the accepted final artifact digest. This avoids a circular hash of SQL containing its own hash.

## Local container rehearsal

Use a newly initialized [M19 rehearsal context](deployment-operations.md), a verified M20 JAR, and the verified frontend build. The build command records the exact Flyway-file hashes from the JAR. Do not select a previous fault-test candidate or reuse a populated rehearsal as the destination.

```text
python scripts/rehearsal.py init
node finance-tracker-react/scripts/configure-runtime.mjs --api-url https://api.finance.test:8443/api/v1 --environment staging --out <copied-frontend-build>
python scripts/rehearsal.py build --context <new-context> --jar <verified-M20-jar> --frontend <copied-frontend-build>
python scripts/rehearsal.py start --context <new-context>
docker compose --env-file <new-context>/compose.env -f infra/compose.rehearsal.yml stop api
python scripts/legacy-migrate.py apply --context <new-context> --package .local/m20-package-001 --accept-digest <reviewed-packageDigest>
docker compose --env-file <new-context>/compose.env -f infra/compose.rehearsal.yml up -d api
```

The executor only accepts a validated `synthetic-rehearsal` context and a package explicitly marked synthetic. It requires matching schema hashes, an offline API/worker process and the existing deployment lock. It authenticates with the migration role using the container secret file, not credentials in arguments. SQL has an advisory transaction lock, timeouts, explicit approval setting, cutover-time/schema/empty-target guards and independent count/monthly-total checks. A failure rolls back the whole load. The exact already-applied conversion returns without duplicating rows; a different conversion cannot merge into a populated destination.

Verification must establish source/accepted/target counts, monthly directional totals, source date preservation, one private workspace per owner, zero cross-user access, no generated recurring actuals, paused rules and matching date previews, budget actual totals, and login with a migrated hash followed by the current Argon2 upgrade. Check the new reconstructed warning and reconciliation entry point in the current frontend, and continued account access for the supported prior client. API additions remain optional/additive for the existing current/prior clients; no retired endpoint is restored for compatibility. The rehearsal uses a staging label to exercise HTTPS configuration; it still runs only on loopback with synthetic providers.

Keep exports, decision proofs, SQL, hashes, keys, database dumps, local test CA and private reports outside Git and public CI artifacts. Use encrypted storage, restricted owner access and an explicit retention schedule before real-data handling. POSIX mode settings alone do not establish Windows ACLs or disk encryption. Standard CI publishes test results and aggregate evidence, not `target/migration-rehearsal-*` source/package files. Stop task containers after verification and preserve the evidence volumes.

## Production cutover gate and rollback boundary

These are M22 operator requirements, **not completed production actions**. The supplied `apply` command intentionally has no production override.

1. Establish whether any real legacy deployment/data exists and record owner approval to preserve it or explicitly reset it. Inventory users, source version/schema, data volume, policies and recovery obligations. Resolve unsupported identities/eligibility through a real onboarding/reset process; do not falsify evidence to satisfy the planner.
2. Qualify the exact target release in M21, its current/prior frontend contracts, privileged migration transport, encryption, external providers and independently recoverable backups/keys/deletion manifests. Decide private source/export retention and access ownership. Real cutover requires a separately reviewed execution mechanism.
3. Announce a write freeze; stop all old writers/jobs. Take and verify the final source backup; retain source checksums and a read-only snapshot. Export that frozen snapshot, apply reviewed category/eligibility decisions, regenerate the package and approve its exact digest. A prior rehearsal package is not a substitute for the final frozen source.
4. Build a separate empty target at the exact schema. Keep public writes, workers and registration off. Load atomically, compare every control and exception report, and perform private acceptance with isolated test sessions. Confirm backup, alert delivery and deletion suppression on the converted target.
5. Before **any new target write**, a failed acceptance can leave the target isolated and restore service to the preserved old release/source after checking that its freeze was complete. Discarding a target needs explicit approval; retain evidence. The immutable source remains the recovery anchor.
6. Once new target writes are accepted, the old source is stale. Never roll back by blindly restoring it or downgrading Flyway. Freeze again, preserve the new target and logs, restore a compatible target backup if necessary, and reconcile/replay every intervening financial change under an approved recovery plan. Prefer application rollback only when the schema remains compatible.
7. Record deployment versions, hashes, source/target totals, timing, accepted exceptions (must be zero for this tool), responsible operator, opening of writes and evidence locations. Resume a recurring rule only after the owner reviews its schedule/account/category; enabling budget alerts is likewise explicit. Monitor failures, balance discrepancies and user support after reopening.

## Retired runtime inventory and retained evidence

- Removed frontend `src/legacy/`, its standalone `legacy-tests/`, old legacy form tests and obsolete Vercel rewrite configuration. Removed Axios, unused TanStack Query, old Redux typings, toast/chart/form/schema/icon and Tailwind CLI dependencies that had no target imports. The active client remains runtime-configured RTK Query with cookie sessions.
- Removed backend legacy analytics/user/transaction/recurring-expense controllers, services, entities, DTOs and mappers, the legacy budget implementation, duplicate root/test controllers and unused old exception paths. Current budget/ledger modules remain. Replaced JPA starter with JDBC; removed unused JWT implementation/Lombok and JPA configuration after verifying no runtime imports remained.
- Removed the duplicate hand-maintained `db/schema.sql`; retained original Flyway V1 and immutable source fixtures. Retired characterization-only tests are replaced by current API/conversion integration coverage. All fifteen coverage gates remain; the original two-class gate now covers active `LedgerRules` and `Money` with its unchanged 80% line/branch thresholds. Other stronger package gates remain unchanged.
- ArchUnit prevents reintroducing retired packages/JPA/JWT and checks current API/application boundaries. Frontend lint/bundle rules continue rejecting legacy clients. There is no second active authentication or ledger path.

Historical M01–M19 evidence describes code that existed at those revisions; do not treat a historical path/command as a current entry point. Use this guide and the M20 handoff for subsequent modules.
