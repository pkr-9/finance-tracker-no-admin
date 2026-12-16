# M15 verification

Updated 27 November 2026. **M15 is DONE:** implementation, local acceptance and hosted CI passed, and [PR #16](https://github.com/pkr-9/personal-finance-tracker/pull/16) was merged. M16 is READY and has not started. All acceptance data is synthetic. The sections below retain the 26 November local checkpoint; the hosted follow-up records subsequent corrections.

## Hosted acceptance follow-up

PR #16 preserved the completed module and V14.1 follow-up. A clean hosted install exposed stale ESLint/config-helper entries in the lockfile despite the previously passing local checks. Commit `58f53522da2251cf3f709167c66ee1b7ac717127` regenerated the lockfile against the pinned manifest and added an early manifest/lock consistency check. The subsequent fresh installation and all four workflows passed: [backend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854299001), [frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854301334), [contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854299004), and [security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854299077).

PR #16 merged as `31e5b89800c798517e0ffc36f1c4f8bbd4a7d4df` on 27 November. These hosted results supersede the earlier local dependency-install assumptions. Subsequent compatible dependency updates, patched NGINX scan, packaged import/undo revalidation and preservation checks are in [repository synchronization](repository-sync-2026-11-27.md).

## Backend evidence

Verification uses `.artifacts/m15-verification`, copied from canonical backend source and POM. All 268 source/POM files matched by SHA-256 after packaging (`m15-source-copy.json`). The main IDE `target` output is excluded from compiled evidence. The M14 V14.1 follow-up and unrelated IDE metadata edits are preserved.

| Verification group | Executed result | Evidence under `.artifacts/` |
| --- | --- | --- |
| Unit and architecture | 108 passed | `m15-optimized-imports.log`, isolated Surefire XML |
| Imports | All 21 scenarios passed together on final backend source | `m15-optimized-imports.log`, isolated `TEST-com.tracker.finance.ImportsIT.xml` |
| Budgets and household | 32 passed, with coverage recaptured | `m15-coverage-recapture.log`, isolated Failsafe XML |
| Reports | 24 passed | `m15-batch-reports-resumed.log` |
| Identity, ledger and recurring plans | 47 passed | `m15-batch-identity-ledger-recurring.log` |
| Platform, providers, contracts, transactions and workspaces | 60 passed | `m15-batch-platform-workspaces.log` |
| Packaging and twelve coverage gates | All passed | `m15-final-gates.log` |

The aggregate is **292 distinct backend tests: 108 unit/architecture and 184 integration**, with zero failures, errors or skips (`m15-final-test-summary.json`). Integration suites ran in batches. After the final internal candidate-matching change, all unit/architecture checks and all imports integration tests reran; the other 163 integration scenarios retain their earlier M15 regression evidence. Packaging used `verify -DskipTests -Dcyclonedx.skip=true` after execution, consuming the accumulated JaCoCo data; that command is not counted as another test run. Imports coverage is **99.26% lines (403/406) and 86.14% branches (553/642)**, above both 80% gates.

Import checks cover encoding/structure/size limits, exact amounts/dates, encrypted staging, explicit duplicate decisions, stale versions/counts, owner and original-uploader access, security-version revocation, ownership transfer, deterministic replay after a committed-row failure, lease fencing, capacity exhaustion/release, cancellation, expired staging, transfer linking across statements, household allocation/budget reversal, and changed/refunded/classified event undo guards. They also exercise registered HEAVY job handlers, pagination/filter-bound cursors, and invalid or extreme dates alongside valid rows. Four `CandidateIndexTest` cases check exact signed amounts, nearby dates/titles, transfer direction, deterministic ordering and the ten-candidate bound.

### Maximum-file preview

The final fixture contains **exactly 5 MiB, 2,000 CSV rows and 10,000 existing ledger events**. Mapping and validation took **1,602 ms**, below the 60-second assertion (`m15-verification/target/import-preview-performance.json`). The preview returned bounded pages without changing cash, creating events or reserving capacity. This measurement excludes fixture setup and upload and is a single local synthetic result, not a production concurrency guarantee.

This fixture exposed a real transaction timeout from querying candidate postings separately for each CSV row. The final implementation makes one bounded area/date-range query and builds a request-local index. It retains the 30-second transaction timeout and explicit duplicate decisions. No timeout threshold or financial constraint was relaxed to obtain the result.

The 10,000-event reports fixture also passed its indexed-plan/total assertions in 26.071 seconds. Its bulk setup refreshes statistics before deferred integrity checks and uses a 120-second setup statement timeout; all constraints remain enabled. This is test-fixture setup, not a production latency claim.

## Frontend and contracts

- 88 unit tests across 22 files passed (`m15-unit-1.log`). Configured coverage: 98.56% lines, 91.21% branches.
- The full browser suite passed 152 checks (`m15-browser-all.log`). After the last expiry/authorization changes, all 16 current import desktop/mobile checks passed (`m15-import-browser-final.log`). This verifies **156 distinct browser cases across the runs**, not one full 156-case run.
- Import browser cases cover uncertain-upload retry, explicit mapping and confirmation, retained stale drafts/navigation guards, household enrichment, text-only rendering, saved transaction links, blocked undo, mobile layout, accessibility, expiry with a failed row refresh, and stopped polling/expiry timers after access denial.
- Lint, TypeScript compilation, production build, the separate-API deployment tooling test and asset budgets passed. Initial JavaScript is 138,644 gzip bytes; CSS is 2,608 bytes; initial resources total 142,062 bytes. The import detail route adds 32,643 gzip bytes, within the 200 KiB lazy-route budget.
- The running backend export matches the checked-in 135-operation OpenAPI snapshot and generated types. Pinned oasdiff found no breaking changes against committed M14 (`m15-api-changes.json`), and the contract ownership check passed. Frontend versions 0.15.0 and 0.14.0 are advertised as compatible.
- Ten repository tooling tests and the frontend packaging tooling test passed. Final documentation-link/module/operation-owner validation is recorded in `m15-docs-final.log`.

## Packaged workflow

The verified executable JAR and production frontend build passed the real local workflow on 26 November (`m15-live-smoke.log`). The test used a dedicated PostgreSQL database, Mailpit and the real encrypted object-store adapter against local S3Mock. The reproducible browser entry point is `finance-tracker-react/scripts/imports-live-smoke.mjs`, guarded by `PFT_LOCAL_IMPORT_SMOKE=1` and local SERVICE-INFO.

The test registered and verified a synthetic owner, uploaded a quoted-comma CSV, explicitly mapped it, and confirmed that upload/preview left the opening balance at 1,000.00. Durable workers imported salary of 1,200.00 and groceries of 80.00: balance 2,120.00, report income 1,200.00 and consumption 80.00. Source links worked in both directions. Undo marked both receipts UNDONE, returned the import to COMPLETED, restored balance 1,000.00 and reduced both report measures to zero. The mobile layout had no horizontal overflow or browser JavaScript errors.

Task API/frontend processes and Compose services were stopped after acceptance, with volumes preserved (`m15-live-cleanup.log`). No public environment or user financial data was used.

## Security and source identity

On 26 November, OSV returned **zero findings for 183 Maven packages** (`m15-osv-audit-final.json`). npm reported **nine moderate findings in development-only lint dependencies, zero high/critical** (`m15-npm-audit-final.json`); these existing tooling findings remain open. The source-only Trivy scan found **zero secrets across 579 selected source/document paths**, including the final matching implementation and tests (`m15-secrets-final.json`). M15 adds Apache Commons CSV 1.14.1 and its dependency closure.

| Identity | Recorded value |
| --- | --- |
| Base committed revision | `f6959e7` (`M_14 done - final review pending`) |
| Working source/configuration fingerprint | `7ec393b542dc3d5604164f057662654306245c159ba08694646dbf63abfefd5a` across 536 files; CRLF normalized by `scripts/source-fingerprint.mjs` |
| Canonical backend versus isolated build | 268 source/POM files; zero mismatches |
| Executable JAR SHA-256 | `17ef6ab3c23e3fb28dc0d63f76b515ee1fad3fdd5ad016b92d76156bc1ea4629` |

At the original 26 November checkpoint, no commit, push or public deployment had been performed. Commit/push and hosted acceptance are now recorded above. Real-domain deployment/recovery and public mixed-load qualification remain with later release gates. Use the [M15 handoff](module-status.md#m15--implementation-and-verification-handoff) and [CSV guide](imports.md) as the focused prerequisites for M16.
