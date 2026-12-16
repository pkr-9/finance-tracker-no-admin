# M09 verification evidence

Date: 5 November 2026 (work began 4 November). Implementation and local verification are complete; status is **IN_REVIEW** pending hosted CI/review. See the [budget handoff](budgets.md) and [module register](module-status.md). No public deployment or launch qualification is claimed.

## Verified source

M08 prerequisite fingerprint: `fec0a7580fb0e2552e4a1e1abc80e7ca575bb35e947210efbf4bf2d357cf31ed` (363 files). HEAD remains `5b74106`; existing M05–M08 working-tree changes were preserved. No commit, push or deployment was performed.

Final combined working-tree identity from `node scripts/source-fingerprint.mjs`, **385 source/configuration files**, with normalized text line endings:

```text
ca7538e367519536dc85ea12b9e03728e3a6f3f10ec96c3e2e94554e23b1b7a4
```

The fingerprint excludes documentation except contract documentation, secrets, dependency caches and generated build/test output. Reviewed commit and hosted workflow URLs remain necessary for DONE acceptance.

## Executed checks

| Check | Observed result |
| --- | --- |
| Full backend verification | **182 tests**: 68 unit/architecture and 114 PostgreSQL/provider integration tests; zero failures/errors/skips in final XML; Maven `verify` BUILD SUCCESS at 02:08 IST on 5 November |
| Budget integration | **13 BudgetsIT** scenarios pass with real cookie sessions, CSRF/Origin and PostgreSQL |
| Budget coverage | Target budget API/application/domain/infrastructure: **62/62 lines (100%)**, **52/54 branches (96.30%)**; new 80% line/branch gate passes; isolated legacy budget code is excluded from this module gate |
| Ledger/report regression | Ledger **490/490 lines**, **518/563 branches (92.01%)**; reporting **77/78 lines**, **53/53 branches**; all existing coverage gates pass |
| Frontend unit | **74 tests / 16 files**, one isolated thread worker; 249/253 lines (98.41%), 280/312 branches (89.74%), 327/351 statements (93.16%), 73/80 functions (91.25%); thresholds unchanged |
| Frontend static/build | Zero-warning lint, TypeScript production build, independent-deployment packaging test and bundle-size checks pass |
| Browser regression | **90 desktop/mobile tests pass**; after two help-text clarifications, **14 focused budget checks** pass again, including axe accessibility checks |
| Packaged workflow | Final real frontend/API/PostgreSQL/Mailpit smoke passes; desktop/mobile screenshots visually reviewed |
| API contract | **65 implemented v1 operations**; generated TypeScript types compile; pinned offline oasdiff reports no breaking change against M08; 142 planned operations retain one owner each |
| Dependency audits | OSV: **180 backend components, zero findings**; npm: zero high/critical and **10 moderate findings**, all in development-only ESLint-related packages |
| Secret scan | Trivy: **zero repository secret findings**, excluding local credentials, dependencies and generated artifacts |
| Repository checks | Seven tooling tests, actionlint, documentation links/API ownership/toolchain, UTF-8 decoding and git whitespace checks pass |

The first 4 November backend run was interrupted during a system pause: ReportsIT logged a roughly 65-minute clock leap and an HTTP timeout, and the run stopped before completion. It is not counted as passing evidence. The final 5 November `verify` reran **every** unit/integration suite and passed all gates. The earlier frontend run had one thread-worker startup timeout; its 73 completed tests are not represented as a complete pass. The final `--maxWorkers=1 --pool=threads --isolate` run passed all 74 tests without worker errors. Project test defaults and coverage thresholds were not relaxed.

The legacy characterization fixture emitted a scheduled session-cleanup warning while replacing its temporary schema; all five LegacyApiIT tests and the final backend verification passed. This fixture log is not a production incident or an application test failure.

## Correctness, concurrency and authorization

- A 1,000 limit reconciles 800 spending/200 remaining, exactly 1,000/zero, and 1,000.01/-0.01 to BELOW, REACHED and EXCEEDED. The final state remains EXCEEDED even though the two-decimal percentage displays 100.00. The report's category consumption equals budget spending.
- Late creation includes existing spending and can record its first threshold immediately. A November refund for an October purchase preserves October's spending and produces negative November spending. Zero limits avoid division and do not alert for empty 0/0 progress; strictly positive spending can cross.
- Category/month correction updates both old and new budgets after the complete replacement/reversal; voids and income reclassification remove the relevant consumption. Spending updates leave configuration versions unchanged.
- Concurrent duplicate category/month creation yields one success and one 409. Same-key replay returns the existing resource, and changed payload reuse is rejected. Concurrent spending records one crossing/outbox event. Refund/re-crossing and returning to a previously recorded threshold do not repeat it.
- Disabled/enabled alerts, changing thresholds and lowering/raising limits use explicit eligibility transitions. Each crossing stores immutable exact amounts and its configuration snapshot. Direct snapshot mutation is rejected.
- An injected threshold-outbox failure rolls back the spending event, command receipt, crossing and spending checkpoint together; retrying the original request commits exactly once.
- Owner-only configuration, verified membership reads, foreign/private category/resource isolation, revoked access, missing/stale ETags and archived category metadata pass. Numeric/exponent/negative/overprecise money, fractional/string/out-of-range thresholds, invalid months and unknown/empty updates are rejected.
- Removal retains the budget tombstone and crossing history without removing financial records. An old POST receipt cannot resurrect it; a deliberate new creation receives a new identity. Archived categories remain readable/editable for existing budgets but cannot receive new ones.

## Bounds, UI and independent deployment

The month-list fixture contains **199 expense-category budgets**, the current maximum under the 200-category cap with the default income category retained. It asserts fewer than **150,000 response characters**, preserves separate months and returns exact category IDs. Consumption is one grouped monthly SQL result, not a query per budget or an all-transactions browser download. This is a bounded-query/response check, not production p95/load qualification.

Frontend tests cover strict calendar months and leap/century boundaries, zero/max money, exact threshold input, bounded progress geometry, affected-area cache invalidation and actor/month isolation. Browser tests cover real URL refresh/back navigation, signed consumption drill filters, uncertain POST retries with the same key/body, frozen fields, stale draft preservation and explicit reload, member-only read controls, permission-loss cleanup, archived categories and confirmed ETag removal. Axe checks pass on desktop and mobile; no horizontal document overflow was observed.

| Final production asset scope | Gzip bytes | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 135,926 | 256,000 |
| Initial CSS | 2,608 | 51,200 |
| Total initial resources | 139,345 | 512,000 |
| Budget route additional resources | 19,566 | 204,800 |
| Largest lazy route | 20,581 | 204,800 |

The budget route is lazy-loaded and adds no new dependency. The packaging test still configures a separately hosted HTTPS API without changing JavaScript. The final visual review shows readable exact totals, wrapping mobile actions, native month selection, clear signed refunds and accessible focus indicators.

## Reproduction, cleanup and remaining obligations

Backend: pinned Maven `verify` (or `clean verify`) from the [development guide](development.md). Frontend: lint/build, `test:unit -- --maxWorkers=1 --pool=threads --isolate`, test:tooling, check:bundle and Playwright. Contracts: `node scripts/contracts.mjs`; generated types: frontend `contracts:types`. Evidence logs are `.artifacts/m09-*`; raw backend XML/coverage/SBOM are under `finance-tracker-springboot/target`.

`finance-tracker-react/scripts/budgets-live-smoke.mjs` requires `PFT_LOCAL_BUDGET_SMOKE=1`, isolated `finance_m09_smoke`, packaged local API on localhost:8080, frontend preview on localhost:5173, local Mailpit/providers and pinned Playwright. It verifies adult registration/email/session, late budget creation, all progress states, leap-month drill-down, actual-date negative refunds, zero-limit/alert edits and removal preserving reports. It checks for page errors and private browser storage. It uses synthetic data only. Final screenshots are `.artifacts/m09-live-desktop.png` and `m09-live-mobile.png`; machine-readable outcome is `m09-live-smoke.json`.

The verified smoke API/frontend processes and Compose services were stopped successfully; all pre-existing and synthetic database/object-storage volumes were preserved. Docker remains available for development. Earlier startup recovery preserved its unusable zero-byte socket in the renamed `docker-secrets-engine.m09-stale` directory under local AppData; no Docker data/credential directory was reset.

M17 owns actual notification delivery and current-membership/preferences checks. M18 owns authorized deletion/retention of tombstones and immutable snapshots. M10/M11/M14/M15 must route actual consumption through the ledger/observer contracts. Hosted CI/review, production deployment, load/lock-contention qualification, recovery, real-data migration and public launch remain outstanding in their respective modules. M10 is the next implementation module and has not been started.
