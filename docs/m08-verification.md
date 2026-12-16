# M08 verification evidence

Date: 4 November 2026. Implementation and local checks completed; IN_REVIEW pending hosted CI/review. Public-launch readiness is not established. See [reporting handoff](reports.md) and [module register](module-status.md).

## Verified source

M07 prerequisite fingerprint: `aba75abe7b89d6f1ef85628114e4e46e13ae6b7ed51849c54bb460d6d57e3f2e` (340 files). HEAD remains `5b74106`; existing M05–M07 work was preserved. No commit, push or deployment performed.

Final combined working-tree fingerprint from `node scripts/source-fingerprint.mjs`, **363 source/configuration files**, normalized text line endings:

```text
fec0a7580fb0e2552e4a1e1abc80e7ca575bb35e947210efbf4bf2d357cf31ed
```

This excludes documentation, credentials, dependency caches and generated build/test output. A reviewed commit and hosted workflow URLs remain required for DONE acceptance.

## Executed verification

| Check | Observed result |
| --- | --- |
| Backend suites | **163 unique tests**: 62 unit/architecture and 101 PostgreSQL/provider integration tests; final XML records zero failures/errors/skips |
| Backend build/gates | Final `verify -Dit.test=ReportsIT` BUILD SUCCESS at 14:54 IST, including all unit/architecture tests, corrected report suite, packaging, all coverage gates and SBOM generation |
| Report scenarios | **10 ReportsIT** tests; exact signed SQL/API/drill reconciliation, V7 upgrade, launch-sized fixture, dates, permissions and cursor scope |
| Reporting coverage | **77/78 lines (98.72%)**, **53/53 branches (100%)**; 80% line/branch gate passes |
| Ledger coverage | **480/480 lines (100%)**, **510/553 branches (92.22%)**; all existing financial gates pass |
| Frontend unit suite | **70 tests / 14 files**, one isolated thread worker; zero failures or worker errors; all original thresholds retained |
| Frontend scoped coverage | **240/244 lines (98.36%)**, 269/301 branches (89.36%), 313/337 statements (92.87%), 69/76 functions (90.78%) |
| Static/packaging | Zero-warning lint, TypeScript production build, one independent-deployment packaging test and asset gates pass |
| Browser regression | **76 desktop/mobile tests pass**; final presentation changes also passed **12 focused report checks** and the packaged workflow |
| API compatibility | **61 implemented v1 operations**, generated types compile; pinned offline oasdiff finds no breaking changes against M07; 142 planned operations retain one owner each |
| Dependency audit | OSV: **180 backend components, zero findings**; npm: zero high/critical and 14 inherited moderate development-tool findings |
| Secret scan | Trivy repository scan: **zero secret findings**, excluding local credentials, dependencies and generated artifacts |
| Repository tooling | Seven tooling tests, actionlint, document links/API ownership/toolchain checks, 369 UTF-8 source/document checks and git whitespace check pass |
| Packaged synthetic workflow | Real frontend/API/PostgreSQL/Mailpit: adult verification, exact reports, actual-date refunds, transfer exclusions, signed drill-down/reload, category/trend chart/table, mobile layout and separate-area overview |

The full backend `clean verify` ran every suite. Its only failure was a new test fixture that selected the new category when it meant the original one; production report calculations, the upgrade test and all other suites passed. The fixture was corrected to retain the original category ID explicitly. The final focused Maven verify reran all 62 unit/architecture tests and all 10 ReportsIT tests, then passed every build/coverage/SBOM gate. The 91 unchanged non-report integration tests retain their successful full-run evidence; the total of 163 is unique tests, not the sum of reruns.

Two frontend fork-worker runs encountered Windows worker-startup timeouts in different legacy test files. Neither is counted as a complete pass. The final full run used `--maxWorkers=1 --pool=threads --isolate`: **all 70 tests passed**, with per-file isolation and unchanged thresholds. This is a local runner choice; project defaults were not weakened. The scoped coverage configuration adds report-filter/geometry primitives and does not claim blanket component coverage.

The initial browser run found that an asynchronously loaded category selector could display blank despite the correct URL/API filter. Selectors now initialize when their options arrive; all 76 browser regressions pass. A separate regression confirms that revoked report access removes previously displayed totals. Final visual review corrected report borders/alignment and mobile date wrapping; table scrolling is explicitly explained.

## Financial and security evidence

The income/expense fixture reconciles 20,000 income and 750.25 consumption to a 19,249.75 period surplus. Opening 5,000 appears in positions and opening movements, not income. Starting position plus net account change equals closing position. Every implemented summary measure reconciles to the signed contribution list, including empty lists and paginated decimal fractions.

A corrected expense moves between accounts, categories and months: the old account/month has no residual spending or manufactured cash movement. Income/expense reclassification and voids leave the correct net effect. The V7-to-V8 fixture proves that the original and its reversal retain the old account while the replacement uses the new account; immutable updates and mismatched reversal accounts are rejected.

A 1,000 October purchase and 250 November refund preserve October spending and produce -250 November consumption and +250 surplus, without income. Archived/renamed categories remain readable. Credit-card purchases and repayments do not double-count spending. Same-area transfer legs cancel in area scope; owned-area transfers remain separate from income/consumption and change the relevant positions. Area cash figures include recorded card movements and are explicitly distinguished from a bank-only view; account cash includes all selected-account movements.

Range tests cover leap day, maximum 366 inclusive days, invalid dates/ranges/buckets, clipped partial months, empty buckets and area-timezone versus UTC-overview defaults. Permissions cover foreign areas/accounts, unverified actors, household membership and revocation. The overview never includes a different adult's private area or a grand total. Cursors are bound to actor/scope/measure/filters; changing measure invalidates continuation.

Cache tests prove that an owned transfer refreshes both area summaries and the overview, area metadata changes refresh report labels, and switching area clears private queries. Browser tests cover URL refresh/back/cursor filters, negative contributions, archived categories, empty/error states, optional charts, keyboard-accessible tables and permission-loss cleanup. Extension tests keep expected/outstanding/share providers separate, exclude shares under an account filter, require a caller transaction and reject duplicate/oversized providers. No future business provider is fabricated.

## Bounds and query evidence

A 10,000-event area (9,999 expenses plus an opening) totals exactly **999.90** consumption and outflow. Daily reports return exactly **366 buckets**, with the fixture asserting less than 1,200,000 response characters. Drill-downs remain capped at **100 rows**, with a cursor. Export-ready SQL contribution sums agree with the summary; no actual export feature is claimed.

The selective account/day EXPLAIN ANALYZE fixture uses `effect_report`, `posting_position` and `financial_events_pkey`. The final local plan records **1.667 ms planning / 1.284 ms execution**. This is one local query observation, not deployed latency, p95, concurrency qualification or a guaranteed SLA. Raw synthetic plan evidence is `finance-tracker-springboot/target/report-query-plan.json`.

| Production asset scope | Gzip bytes | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 135,741 | 256,000 |
| Initial CSS | 2,557 | 51,200 |
| Total initial resources | 139,106 | 512,000 |
| Dashboard additional resources | 19,296 | 204,800 |
| Category/trend route additional resources | 20,106 | 204,800 |
| Largest lazy route (transaction list) | 20,564 | 204,800 |

The chart is a separate dynamic import and loads only on request. Its additional-resource budget includes shared decimal/date code; it adds no chart dependency. Tables always provide exact values, with no floating-point financial aggregation in the browser.

## Reproduction and remaining limits

Use pinned tools from [development guidance](development.md). Backend: `mvn -f finance-tracker-springboot/pom.xml clean verify`. Frontend: lint, typecheck/build, `test:unit -- --maxWorkers=1 --pool=threads --isolate`, test:tooling, check:bundle and Playwright. Contracts: `node scripts/contracts.mjs`; types: frontend `contracts:types`. Local logs are `.artifacts/m08-*`, not release artifacts.

`finance-tracker-react/scripts/reports-live-smoke.mjs` requires `PFT_LOCAL_REPORT_SMOKE=1`, local packaged API with isolated `finance_m08_smoke`, frontend on localhost:5173, PostgreSQL/Mailpit providers and the pinned Playwright browser. It creates only synthetic adults/records and must never target real user data. Screenshots are `.artifacts/m08-live-dashboard.png`, `m08-live-trends.png` and `m08-live-mobile.png`; workflow results are `m08-live-smoke.json`.

M09 budgets and later recurring/shared/freelance/import/export modules remain unimplemented. Hosted CI/review, production deployment, migrated user data, load qualification, recovery and public launch are not established by these local results. Existing moderate npm tooling advisories remain tracked; no automatic major dependency upgrade was applied.

Final visual review: desktop metric cards have visible borders and readable definitions; mobile forms fit the viewport, trend dates stay together, and the wide table uses a labelled keyboard-accessible horizontal scroll region. Final packaged workflow and 12 focused report tests pass on that presentation.

Cleanup after the final interruption: the task-owned API and frontend processes were already absent. The Docker Desktop engine was unavailable, so `docker compose stop` could not contact it; no engine/service was restarted just for cleanup. Existing and synthetic database/object-storage volumes were preserved. This does not claim a successful Compose stop command against an available engine.
