# M16 verification

Updated 2 December 2026. **M16 is DONE:** authorized period CSVs and full account ZIP archives passed local packaged acceptance and all four hosted workflows. Acceptance runs were executed on 27 November and confirmed during closeout on 29 November. Repository merge/synchronization completed on 2 December as recorded below. All verification data is synthetic; no public deployment is claimed.

**Repository closeout, 2 December 2026:** [PR #18](https://github.com/pkr-9/personal-finance-tracker/pull/18) merged as `ae831a7` after all four final-head checks passed on `d136c719`; the merged tree is identical to that head. The fresh main audit then detected a newly published critical cross-spawn advisory. The compatible lockfile-only fix in [PR #28](https://github.com/pkr-9/personal-finance-tracker/pull/28) passed all four checks before merge `025558f`; all four main checks also passed on that merge. Fresh audits show zero high/critical npm findings (seven existing moderate development-tool findings) and no backend OSV findings. Local `main` is synchronized, and the five unrelated local IDE/JSON files have matching preservation hashes. M17 development starts separately on `codex/m17-notifications-support`.

## Scope and implementation

The branch is `codex/m16-authorized-exports`, based on `e5c462822bb4d76198f1e6f5c16c4aa56b9081e1`. M16 adds migration V16, four APIs, durable encrypted export generation, private status/download routes and an EXPORTS retention contributor. Frontend release 0.16.0 adds export screens and transaction/report actions; the backend also supports 0.15.0.

The [export guide](exports.md) records exact file meanings, limits, scope checks and M17/M18/M19 contracts. It supersedes the preliminary `ExportView` example in the target design. No dependencies are added. Unrelated IDE metadata, the open-PR inventory and portfolio JSON remain outside this module.

## Acceptance checks

The isolated build under `.artifacts/m16-verification/finance-tracker-springboot` uses canonical source and the pinned Java 21/Maven toolchain, avoiding IDE-generated classes. PostgreSQL is the pinned real Testcontainers image. Export integration tests exercise real HTTP sessions/CSRF, financial services, durable jobs and authenticated encryption with a local in-memory ciphertext transport; packaged validation separately uses the real S3-compatible adapter.

| Area | Evidence |
| --- | --- |
| Formula and file boundaries | `ExportCsvTest`: whitespace/control/Unicode-prefixed formulas, quote/newline encoding, typed negative decimals, byte bounds and interruption |
| Canonical financial totals | CSV uses canonical report contributions; selected account/category/search/source/measure filters; correction 100 → 80 and refund 20 produce consumption 60, cash change -60 and ending balance 940; archive retains both revisions |
| Household privacy | Real private-funded shared purchase; shared CSV and area archive omit private IDs; only the funding owner's separate account files include bridges; another member's archive excludes them |
| Account scope | Recent authentication, shared acknowledgement, complete date history, scoped file manifest, dictionaries and expected datasets |
| Snapshot consistency | A separate committed financial write after the snapshot begins is excluded from that snapshot |
| Revocation | Membership removal/rejoin, changed security version, removal from one account-archive scope, changes during storage read/upload, requester-only access |
| Integrity and lifecycle | Ciphertext tampering, digest mismatch, expiry, storage failure/retry, duplicate READY invocation, exhausted job recovery, retention bounds and deleting-identity purge |
| Capacity | 10,000 events, complete selected CSV and full-history archive, exact consumption sum 999.90, snapshot deadline assertion |
| Frontend | Original command retry, shared acknowledgement/password confirmation, protected download, object URL release, expiry, revoked-scope hiding/poll stop, rejected HTML response, mobile width and axe accessibility |

The initial context-start failure (final JDBC repository preventing Spring proxy creation) and timestamp precision failure were corrected before the passing focused run. Request times are truncated to seconds so PostgreSQL microsecond rounding cannot produce an object lifetime fractionally greater than 24 hours. ZIP compressors are closed, selected CSVs carry area/timezone/filter metadata, and password confirmation mutation state is cleared after success or failure.

## Executed results

- The final-source **15 export integration tests passed**, zero failures/errors/skips (`m16-backend-resumed.log`); the two CSV unit tests also passed as part of all 110 unit/architecture tests. The earlier focused run (`m16-focused-backend-4.log`) is superseded for final-source acceptance.
- Final large-history fixture: **10,000 events**, CSV **24,498 ms**, **19,419,826 bytes** including scope/filter metadata; account archive **10,347 ms**, **25 files** (`target/export-performance.json`). Exact consumption is **999.90** and every event revision is retained in the archive. These are single local synthetic measurements excluding fixture setup, not production latency/concurrency promises. They supersede the initial 44,139/27,873 ms measurements.
- Final frontend verification passed lint, compilation, **91 unit tests across 23 files**, tooling, production build and bundle budgets (`m16-frontend-final.log`). Configured coverage is **98.56% lines / 91.21% branches**; it excludes most UI components, whose workflows are exercised by browser checks. Initial JavaScript is **139,027 gzip bytes**, CSS **2,608 bytes**, initial resources **142,445 bytes**, within the committed budgets.
- The initial complete browser run had **167 passes and one failure** (`m16-browser-all.log`): an existing import draft-expiry fixture expired before its editor opened under load. Both related fixtures now use a running controlled clock and advance only after the page/editor is ready, preserving the privacy assertions. The final targeted run passed **all 28 import/export desktop/mobile cases** (`m16-browser-recovery.log`). Together these runs cover **168 distinct passing browser cases**, rather than one final 168-case run. An intermediate full rerun was interrupted and is not counted as complete.
- The final source-only Trivy scan found **zero secrets in 603 project files** (`m16-secrets-final.json`, path inventory `m16-secret-manifest.json`). A prior whole-tree scan timed out and is not accepted evidence. The copied scan tree excludes dependency/build caches, local secrets and unrelated user files. No dependency versions are changed; the frontend release-number change is restricted to the root package metadata.
- Ten repository tooling tests, documentation/toolchain/142-operation ownership checks and the offline npm clean-install dry run passed. The final running JAR exports **139 operations**, including explicit binary CSV/ZIP download responses; pinned oasdiff reports **zero breaking changes** against `e5c4628` (`m16-api-changes.json`). Interrupted local full-suite runs are not counted as complete; the final hosted run supplies the complete regression and coverage evidence below.

## Packaged acceptance and artifact identity

The final executable JAR and production frontend passed the real local export workflow (`m16-live-smoke-final.log`). A fresh synthetic owner registered and verified through Mailpit, created an account and financial entries, requested a queued CSV in the UI, and downloaded it through the authenticated API. The file contained the expected period/timezone metadata and protected formula-like text. Password confirmation and shared-scope acknowledgement then produced a real ZIP with manifest, dictionary, profile and historical area files. Both files used the actual encrypted adapter against local S3Mock. Cash remained 2,120.00, income 1,200.00 and consumption 80.00; mobile layout had no horizontal overflow or JavaScript errors.

All **281 canonical backend source/POM files** matched the isolated build by SHA-256 (`m16-source-copy.json`). The verified executable SHA-256 is `931202047558935dd91641d60dc74fcd50f43a7c3c1ac843cade9457a50048c2`. The temporary local PostgreSQL port was changed to 55439 because Windows reserved 54329; this is an ignored test override, not a deployment/configuration change. Synthetic volumes are preserved. No public hosting or real financial data was used.

## Hosted review

[PR #18](https://github.com/pkr-9/personal-finance-tracker/pull/18) contains implementation commit `4b7f4b029d580e0321ffe782cb7b66158c7ed77b`, with unrelated local files excluded. [Contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46039060855), [security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46039060904) and [frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46039060887) passed. The hosted frontend run includes **91 unit tests and all 168 browser tests in one run**. OSV checked **183 Maven packages with zero findings**; npm reported **seven moderate development-tool findings**, with no high/critical failures. The hosted secret scan also passed.

The first [backend run](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46039060835) passed 308 of 309 tests. Its sole failure was the platform migration test still expecting version 15 after successfully applying V16. Commit `93a1090cbff3949b85e9aa82aa61f615632fa730` explicitly expects 16, retaining restart validation and the zero-additional-migrations assertion. The corrected check also passed locally (`m16-migration-final.log`). Application code and migration SQL are unchanged by this correction.

All four workflows passed on that corrected commit: [backend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46040210973), [frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46040211063), [contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46040210623) and [security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46040210779). The backend ran **110 unit/architecture and 199 integration tests: 309 passes, zero failures/errors/skips**, then passed **all twelve JaCoCo coverage gates**, packaging and the generated-contract check. The data-exchange gate includes both imports and exports and was not weakened. Frontend verification ran **91 unit tests and all 168 desktop/mobile browser cases**, with lint, type checking, tooling, assets and clean installation also passing. These results supersede partial/interrupted runs; no required M16 verification remains open.

Packaged task processes and Compose services were stopped after acceptance, preserving volumes (`m16-live-cleanup.log`). The superseded local regression was stopped after the known migration assertion failure was diagnosed in CI; the corrected isolated migration check completed successfully. Hosted full regression provides the final aggregate evidence.

## Reproduction

Use the pinned tools in [development guidance](development.md). Standard CI commands are backend `./mvnw -B -ntp verify`, frontend `npm run verify` then `npm run test:e2e`, `node scripts/contracts.mjs`, generated type verification and `node scripts/verify-docs.mjs`. Contracts/documentation CI also compares the previous supported API using pinned oasdiff.

For packaged local acceptance, start the dedicated synthetic PostgreSQL database, Mailpit, local object-store provider, executable JAR with the local profile and production frontend preview. Then run `PFT_LOCAL_EXPORT_SMOKE=1 node finance-tracker-react/scripts/exports-live-smoke.mjs`. The script rejects a non-local service, creates its own synthetic user, and tests real queued CSV/account exports, browser downloads, metadata, formula protection, unchanged cash/report totals and mobile layout. It does not send external email or access real financial records. Preserve local volumes when stopping task services.

Public hosting, restore suppression, deletion orchestration, mixed-load qualification and launch remain later module gates.
