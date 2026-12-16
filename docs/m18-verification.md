# M18 verification — privacy, deletion, closure and retention

Verification date: 4 December 2026 (Asia/Kolkata). Scope: [M18](implementation-plan.md#m18--privacy-deletion-closure-and-retention). Local, hosted and packaged recovery acceptance passed. The [privacy and retention guide](privacy-retention.md) contains the API, complete retention inventory, manifest contract and recovery procedure.

## Source and repository

Review: [PR #30](https://github.com/pkr-9/personal-finance-tracker/pull/30), based on M17 merge `b145e8d939ae46817d8f108dd7c11dfdfc443729`. Implementation `86d538e`, background-worker/fixture corrections `5ec9997`, import-retention regression correction `7070060`, and packaged-readiness correction `7594645e0f500e114aa46c2acf355008505085de`.

All four hosted workflows passed on `7594645`: [backend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/47251543471), [frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/47251543365), [contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/47251543460) and [security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/47251543724). Final documentation changes receive the same checks before merge; the PR records that final-head result and merged revision.

The isolated local Maven work area `.artifacts/m18-verification` matches all **348 backend source/POM files**. Its UTF-8 SHA-256 manifest is `.artifacts/m18-source-manifest.json`, file digest `4fac6cd4a5de86db9b8dda255172658a14f9890d4abe77b68bf032d37c3ce461`. The packaged exercise uses this matching source. No dependencies changed. V18 is additive; committed V1–V17.2 migrations remain unchanged.

SHA-256 checks confirm that `.classpath`, `.project`, `financetracker.json` and `open_prs.json` match the earlier preservation checkpoint. The unrelated `.factorypath` changed locally between checkpoints; its newer contents were retained. All five files are excluded from module commits, and `.artifacts/m18-preserved-files.json` records their final local hashes for merge/switch verification. Local credentials, synthetic databases, decrypted exports and diagnostic artifacts remain ignored.

## Backend acceptance

The 16 M18 PostgreSQL integration cases exercise:

- Export-first acknowledgments, recent authentication, immediate session/access revocation, and deletion of personal, freelance and sole-adult household areas.
- Ownership-transfer requirements and debtor deletion without inventing a settlement or changing retained amounts, payer shares or financial relationships.
- Private funding removal, dependent/alias handling, creator-attributed labels, recurring-template text redaction and immutable financial-history guards.
- User-requested closure, write freeze, authorized 30-day read/export window, original-deadline replay and bounded erasure of linked freelance records.
- Inactivity measured in UTC calendar months, accepted notices before the notice clock starts, activity cancellation and seven-day unverified-account expiry.
- Origin/CSRF checks, unguessable hashed receipts, rate limits, indistinguishable unknown/expired receipts and completion expiry.
- Provider-delete retries, an upload racing with deletion, missing manifest/request rollback, and failure to write completion without falsely reporting success.
- Restored completed deletions, restored ownership before a transfer, revoked sessions/invitations, expired tokens/contacts and closed readiness on failed recovery.

Eleven manifest unit cases additionally cover encryption/authentication, wrong keys, malformed records and filenames, catalog completeness, orphan adoption, capacity/size boundaries, write locking and retention. Five recovery unit cases cover fence and batch/failure handling. The existing architecture checks enforce module boundaries.

The full hosted suite on `7594645` passed **161 unit/architecture + 246 integration tests (407 total)** and all **fifteen coverage gates**. The corrected import case verifies that deletion removes the uploader's shared-area import/staging metadata while preserving the new owner's area and balance. The first packaged run detected a privacy health-contributor naming mismatch outside the isolated test profile. The correction gives it an explicit name, uses the configured management listener instead of a hardcoded port, and extends the recovery test to exercise real readiness responses and deny monitoring access through the public API port. All 16 local M18 cases and the full hosted suite passed with this correction.

Earlier regression fixes included request-independent workspace authorization for background CSV workers, ACTIVE identity fixtures for encrypted uploads, the V18 migration assertion, expired-token cleanup through its new privacy owner, and timezone-aware/microsecond-precision test clocks. The final focused runs passed the identity-retention case, all 22 platform cases, the owner-label case and the corrected import case. Local accumulated privacy coverage is **335/343 lines (97.67%) and 326/386 branches (84.46%)**; the privacy gate requires at least 80% of each. The clean hosted run verifies all fifteen coverage gates together.

## Frontend, contracts and security

Frontend lint, TypeScript checks, **91 unit tests**, the bundle-tooling test, production build and asset budgets passed. The hosted frontend on `5ec9997` passed **194 browser cases**, including 12 privacy desktop/mobile cases. These exercise disclosure/acknowledgment, saved receipts, uncertain-response retries with the original intent, closure/read-only behavior, keyboard focus and automated accessibility checks. Desktop privacy/closure and mobile privacy/receipt screenshots were visually inspected for layout and overflow. The initial parallel local unit run had two worker-start timeouts; the complete single-worker rerun passed all 91 tests. Hosted execution independently passed the complete suite.

Local compressed build sizes: initial JavaScript **139,326 bytes**, CSS **2,649 bytes**, all initial resources **142,783 bytes**. Limits are 256,000 / 51,200 / 512,000 bytes. The three privacy routes contribute 2,444–3,971 compressed bytes each; all routes meet their budgets. These measurements do not claim public-network latency.

Generated OpenAPI/TypeScript expose **148 implemented operations**. The separate design inventory has **144 planned operation identifiers**, including the four M18 operations. Frontend compatibility is 0.18.0/0.17.0. Contract comparison reports no breaking changes. Documentation/API ownership validation and ten root tooling tests passed.

The refreshed npm audit reports **zero high/critical** findings and seven existing moderate development-tool findings. OSV reports **zero findings across 183 backend packages**. Source-only and hosted secret checks passed. Scans exclude local keys, synthetic artifacts and unrelated files. These are dated audit results; dependencies remain subject to new advisories.

## Packaged deletion and actual snapshot restoration

The final packaged JAR ran against a new synthetic PostgreSQL database, Mailpit and encrypted local object storage. Existing databases, volumes and keys were preserved. Through the actual HTTP/cookie/CSRF and local provider paths, the exercise:

1. Registered a synthetic adult, received and used the verification email, and signed in.
2. Created personal, freelance and household areas with one bank account and a 25.00 opening balance each; submitted a support request and saved notification preferences.
3. Reauthenticated, generated an encrypted account archive, downloaded it through the protected API and validated its ZIP contents.
4. Took an actual PostgreSQL SQL snapshot **before deletion**, excluding the independently mounted deletion manifest.
5. Saved a high-entropy receipt, requested deletion with all required acknowledgments, and observed immediate HTTP 401 for the former session.
6. Waited through the unmodified **five-minute drain window**. Receipt status became `COMPLETED`; identity, workspace, private-object, support-request and notification-preference counts were all zero, with no queue failures or retries.
7. Stopped only the recorded synthetic API process and restored the older SQL snapshot into a **different new database**, retaining the same independent manifest and keys.
8. Restarted the same packaged JAR. Once readiness became `UP`, restored identity, workspace, private-object, session, token, support and preference counts were all zero, with one reapplied completed deletion. The startup recovery fence prevented restored private access while reconciliation ran.

JAR SHA-256: `a2c3e661542fbfd9e7b4b8616c056223f9e8631eaff422b8a651632c94b62cba`. Safe results are in `.artifacts/m18-packaged-evidence.json`; the snapshot, independent encrypted manifest and diagnostic logs remain ignored local artifacts. The API and local providers were stopped after acceptance; databases, volumes, keys and manifests were preserved. This is a local actual-snapshot recovery test, not an off-host recovery-time measurement.

## Handoff and remaining module boundaries

M18 supplies FR-43 data-control workflows, shared-history treatment for FR-32, deletion portions of NFR-04, restore suppression for NFR-10 and retention orchestration for NFR-17. It does not establish public deployment or external provider retention.

M19 must verify restricted independent manifest/key mounts and recovery, encrypted off-host backups with a maximum 35-day age, logs expiring within 30 days even while the API is stopped, 90-day aggregate metric retention, delivered purge/readiness alerts and actual storage timeout/lifecycle behavior. The committed alert rules are inputs to that deployment work, not proof of alert delivery. Conservative reconciliation currently revokes sessions, pending invitations and verification links on every startup; any more selective restart behavior requires a tested durable restore-epoch mechanism. M20 must resolve unknown legacy text provenance. M21/M22 retain release qualification and controlled launch.

The next session should consume the [M18 handoff](module-status.md#m18--implementation-and-verification-handoff), the privacy guide, M02/M03 deployment prerequisites and the M19 plan. M19 is ready but has not started. No public service, off-host restore, measured RPO/RTO or policy approval is claimed by this local module acceptance.
