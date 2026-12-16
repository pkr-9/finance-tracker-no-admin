# M20 verification record

Status: **local acceptance complete**, finalized 12 December 2026 from checks performed 11 December. Local synthetic containers only; no domain, server, Cloudflare account or real user data accessed. The [migration runbook](legacy-migration.md) describes the supported scope and the production cutover gate. [PR #33](https://github.com/pkr-9/personal-finance-tracker/pull/33) records final exact-head checks and repository closeout.

## Completed checks

| Check | Observed result |
| --- | --- |
| Offline validation and operating safeguards | 29 Python tests passed, including deterministic IDs, exact decimals/dates, unsupported-input quarantine, eligibility/category evidence, capacity, multiline notes, SQL delimiter safety, artifact tampering and synthetic-only execution. |
| Final conversion integration | Passed in the clean hosted backend suite against separate synthetic source and target PostgreSQL databases: 2 owners, 5 actual transactions, 1 budget and 2 paused recurring rules. Target has 7 events including 2 zero-reference openings. Source amount sum remains 2,223.63; Alice's reconstructed position is 776.56 and February spending is 123.55. |
| Atomicity, replay and password continuity | No approval refused; late injected failure rolled back; identical replay created no duplicate rows; populated target refused another conversion. BCrypt login through current HTTP succeeded and upgraded to Argon2. Other-owner access was denied. |
| Frontend verification | Lint, type checks, 77 unit tests, coverage, tooling test, production build and bundle limits passed. Fourteen tests of the removed legacy client are retired; current tests and coverage thresholds remain. |
| Backend verification | 394 tests passed: 151 unit/architecture and 243 integration; zero failures, errors or skips. All fifteen JaCoCo gates passed. Includes migration, restricted-role denial, identity-deletion mapping cleanup and JDBC environment safety. |
| Browser regression | All 196 desktop/mobile Playwright tests passed locally and in hosted CI, including the new reconstructed-account warning and accessibility check. |
| Packaged command rehearsal | Actual `legacy-migrate.py apply` refused a running API, then loaded the reviewed package into a fresh stopped target and replayed without duplicates. The matching JAR/schema/tool/file digests were checked. |
| Packaged HTTPS/API/browser | Verified TLS chain and hostname against the local CA. Real legacy login, private workspace, 776.56 account position, 123.55 budget spending, two paused rules, zero occurrences, and BCrypt-to-Argon2 upgrade passed. Actual browser sign-in, balance warning, reconciliation link and exact displayed value passed with zero axe/CSP/script errors. Browser certificate bypass was limited to the local test context; Python independently verified TLS without bypass. |
| Encrypted backup | Restic backup and integrity verification passed for the migrated database: 343,152-byte dump, snapshot `7fa5273a2340ab6f5b93ac8cc69715783d18644b9733056459782b77e5e445f0`. M19 restore/suppression evidence remains the prerequisite; no physical-host recovery claim is made. |
| Contracts and documentation | 148 implemented operations retained; only additive account `legacyReconstructed` boolean. Hosted compatibility comparison against the base contract passed, as did 10 contract/audit-tooling tests and local document/toolchain link checks. Current/prior supported frontend versions remain 0.18.0/0.17.0. |
| Dependencies/source security | Hosted npm audit passed the high/critical gate with 7 moderate findings still reported; resolved backend OSV audit returned no findings; hosted Trivy source secret scan passed. The local npm refresh encountered DNS failure and is not counted as a pass. |
| Runtime images | Both exact images below were scanned on 11 December with refreshed Trivy databases: zero HIGH/CRITICAL findings. This covers these API/frontend images, not all infrastructure images or future advisories. |
| Preservation | Six unrelated personal/IDE files match the M20 start hashes. Original Flyway SQL and synthetic source schema/seed remain unchanged; no real data was reset or migrated. |

## Verified revision and local evidence

Implementation revision `3e65d3af9f0ca088821ecb0004bc8b30f3c107a0` passed all five workflows: [Backend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48772750939), [Frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48772750829), [Operations](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48772750916), [Contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48772751360), and [Security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48772750756). Final documentation-only closeout receives the same five checks before merging; use PR #33 for its exact revision/result.

| Artifact | Verified identity |
| --- | --- |
| Local context | `.local/finance-m19-35e1a152` |
| Local release | `17c49774908447ce90a4a8de314ff599` |
| JAR SHA-256 | `c059ca5b877e140d43767c777bcb6f773032fea35ba3ff8e4406a9de280bc0de` |
| API image | `sha256:2aa0e713f7cdec24ab1ac4f8b1031f792811faecda3e158995df94c563c3dbe5` |
| Frontend image | `sha256:eacce5dffe833c6ea5a32d1966b454d04c216b8b96277dc520689069b28ce032` |
| Reviewed synthetic package | `b78b508f50e3d8aec9610a275b369d4654e46695ec071c8132b7c58b377ebfb5` |

The context contains `m20-package/`, `last-legacy-migration.json`, `m20-runtime-check.json`, `m20-browser-check.json`, and `last-backup.json`. Ignored `.artifacts/m20-*` contains detailed test logs, scans, source snapshots and the browser screenshot. Initial compressed page resources were 142,798 bytes, below the 512,000-byte budget; all individual JS/CSS/route limits passed. Retiring the duplicate client reduces installed dependencies; it does not claim a comparable bundle reduction because legacy code was already excluded from the target bundle.

## Verification limitations and resolved failures

The first full backend run exposed an obsolete mandatory JPA setting in `EnvironmentSafety`. It was stopped, the guard was adapted to JDBC while retaining rejection of schema mutation and adding an explicit SQL-initialization prohibition, and the complete suite restarted. Interrupted or failed runs are not counted as passes.

The IDE writes Eclipse-compiled classes into the original backend `target` directory; this was observed producing unresolved-compilation stubs. Local verification therefore used an isolated copy under ignored `.artifacts/m20-final`, with repository-root wiring for the migration planner. The slower duplicate local full run was stopped after the uninterrupted hosted suite passed; it is not counted as a complete local coverage pass. IDE metadata is preserved. Hosted Maven verification supplies the independent clean-checkout results above.

Private synthetic source/decision/package files stay in ignored test output and `.local`. Commit only aggregate results and links to hosted checks. Earlier Flyway SQL and source fixtures remain intact. Actual-data decisions, real eligibility proofs, live transport, external providers and public cutover remain M21/M22 prerequisites.
