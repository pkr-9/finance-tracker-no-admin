# M02 verification record

Dates: 30-31 October 2026. Scope: backend platform and durable infrastructure. Status: implementation and local acceptance complete; hosted CI review remains pending.

The user explicitly directed completing interrupted M01 work and proceeding to the next module. M01's local evidence was finalized first. Hosted workflow execution remains pending for both modules; no commit, push, cloud resource purchase or deployment was performed.

## Verification scope

The [platform handoff](platform.md) documents the implementation and exact consumer interfaces. Tests use Java 21, the pinned Maven wrapper, Docker Linux containers and synthetic fixtures. No existing user database or live provider credential was accessed.

| Check | Evidence / scope |
| --- | --- |
| Exact types and cryptography | Decimal strings/precision, strict day/month parsing, workspace timezone, ETags, signed scoped/expired cursors, AES-GCM tamper/owner/version rejection |
| Production/local configuration | Schema validation/baselining rules, verified database TLS, private management, origins, local provider isolation and closed v1 registration |
| Real PostgreSQL | Empty-database migrations/restart validation; unknown-schema refusal; concurrent identical commands; changed-key conflict; replay authorization; rollback before commit; lost response; actual deadlock; outbox deduplication; expired/fenced leases; bounded retries; durable quotas |
| Worker capacity | One heavy and two light executions per instance, with queued work retained |
| Private files | Ownership, capacity reservations, metadata retained after failed upload, ciphertext integrity, expired download rejection and deletion |
| Provider protocol | Real disposable Mailpit captures SMTP; real Adobe S3Mock accepts ciphertext/read/delete; loopback Resend server verifies stable idempotency and safe uncertain-failure handling |
| HTTP | Public truthful service info; request-ID normalization; no-store responses; strict unknown-field/numeric-money/body-size rejection; safe unexpected-error output |
| Compatibility | All M01 legacy backend characterizations remain in the full verification command |
| Architecture | API/application ports cannot depend on JDBC/provider implementations; domain cannot depend on Spring/persistence/API |

Generated build/test reports remain in ignored backend `target/`; local command logs remain in ignored `.artifacts/`. The checked-in record contains results and reproducible commands, never secrets or raw financial data.

## Results recorded on 31 October 2026

- **Backend:** pinned wrapper `clean verify` passed at 05:21 IST: **70 tests** (38 unit/architecture, 32 integration), zero failures/errors/skips. Both the M01 regression gates and new M02 gates passed.
- **Coverage:** complete platform package, 28 classes: **268/291 lines (92.10%)**, **180/204 branches (88.24%)**. The money policy: **17/17 lines and 18/18 branches (100%)**. Enforced minimums are 80% platform lines/branches and 90% money branches; the report includes missed paths rather than excluding them to reach a percentage.
- **Runtime:** documented Compose stack and local initializer started the packaged backend. SERVICE-INFO, database readiness and Prometheus returned HTTP 200; request IDs and no-store were present. Registration remained false and the only advertised v1 capability was SERVICE_INFO.
- **Failure/recovery:** stopping only the synthetic local PostgreSQL service produced readiness HTTP 503; restarting it restored HTTP 200. Local services were stopped after verification with volumes preserved.
- **Migrations:** the packaged `PropertiesLauncher` migration entry point validated V1-V3 and reported no pending migration on the already initialized synthetic local database. Integration tests separately proved fresh creation and refusal of an unknown populated schema. No production role-grant proof is claimed.
- **Contracts:** regenerated OpenAPI contains **22 operations**, preserving 21 legacy routes and adding SERVICE-INFO. Generated TypeScript was refreshed. Offline digest-pinned oasdiff found **no breaking changes** against the preserved M01 snapshot. The separate design inventory still contains 142 operations.
- **Dependencies:** OSV checked the final CycloneDX inventory at `2026-10-30T23:53:36Z` (31 October local time): **178 dependencies, zero known findings**. No image-vulnerability or complete application-security qualification is implied.
- **Tooling:** six contract/audit script tests and actionlint passed. Documentation validation passed (209 local links, 23 module specifications, 142 API owners), and `git diff --check` passed.
- **Frontend:** `npm run verify` passed: zero-warning ESLint, TypeScript, **14 unit/component tests**, coverage and production build. The existing bundle warning remains: 903.52 kB JavaScript, 265.44 kB gzip. Route splitting/launch budgets remain M03/M21 work; the warning was not suppressed. Browser behavior was unchanged, so the M01 browser evidence was not rerun.
- **Secrets:** Trivy 0.76.1 scanned the final source with local secret/cache/build directories excluded: **zero findings**, successful exit. This is a secret scan, not a claim of complete application security.
- **Source identity:** `7ddca1a0618c62308b755483c550d3d121fafe0647f91fe5eec223860759a538`, 222 source/configuration files. This replaces the M01 fingerprint for current development, includes `infra/`, and excludes documents, secrets, dependencies and generated build/test outputs. No reviewed commit was created.

Reproduction commands are in [development](development.md), [platform](platform.md), and the [contract guide](api-contracts.md). Local evidence logs: `.artifacts/m02-final-verify.log`, `m02-runtime-smoke.json`, `m02-db-outage.log`, `m02-migration-cli.log`, `m02-contract-compatibility.log`, `m02-backend-audit.json`, `m02-secret-scan.json`, and `m02-frontend-verify.log`.

## Corrections found during verification

- Jackson 3's stream constraints belong to the factory customizer; the mapper-builder compile failure was corrected.
- Spring's single default authentication entry-point mapping also affected legacy endpoints. An explicit path check preserves legacy 403 while v1 uses safe 401 Problem Details.
- PostgreSQL SQLSTATE `40P01` is translated to `PessimisticLockingFailureException` in this stack. Retry now checks that SQLSTATE within `DataAccessException`, rather than expecting only `CannotAcquireLockException`. The real deadlock test prevents that assumption from returning.
- Local startup exposed Spring/Windows configuration-tree resolution of paths containing `..`. The initializer now supplies a normalized absolute `APP_LOCAL_SECRETS_DIR`; the probe confirmed that property names are discovered without printing their values.
- A static pre-initialization configuration guard rejects unsafe settings before database/provider beans can start; an isolated context test checks that ordering.
- Registered outbox consumers are filtered before the bounded claim, so earlier unregistered event types cannot starve runnable work.

## Limits of this evidence

These checks prove local platform behavior, not production capacity or launch readiness. The live Resend/R2 accounts, bucket public-access/lifecycle settings, runtime database grants, encrypted host volume, alerts, cloud TLS and budget are unverified; M19 owns those environment controls. Sessions/authorization are M04/M05, financial domain behavior arrives in its owning modules, complete user deletion is M18, and public release qualification is M21/M22.

Database rollback and lease-expiry tests model the durable states left by an interrupted process; they do not claim host power-loss testing. External delivery remains at-least-once. Consumers must persist provider status and use the documented idempotency/fencing and authorization contracts.

No hosted CI URL or reviewed commit is available. Record those separately; do not describe local command execution as a GitHub Actions run.
