# M10 verification evidence

Date: 12 November 2026. Scope: recurring plans, expected occurrences and explicit actual outcomes. See the [implementation handoff](recurring.md). No public deployment, live financial-data migration or launch qualification is claimed.

## Source and verification scope

The M09 prerequisite fingerprint matched `ca7538e367519536dc85ea12b9e03728e3a6f3f10ec96c3e2e94554e23b1b7a4` (385 files). M01–M09 are committed at `1903eb1` (`half done`); M10 changes are uncommitted. No commit, push or deployment was performed. Final source fingerprint: `529d43dc86f78a023c0a9b5cf55bd67f0b63301cfcdd8c8c2392784cebf48240` (414 source/configuration files, normalized text line endings).

| Check | Observed result |
| --- | --- |
| Full backend regression | **206 tests**: 76 unit/architecture and 130 real PostgreSQL/provider integration tests; zero failures/errors/skips; Maven verify BUILD SUCCESS at 15:16 IST |
| Recurrence integration | **16 scenarios** pass, including sessions/CSRF, posting races, link/reset, rollback, applied timezones, delayed generation, pause policies, current-owner transfer, report completeness and bounds |
| Calendar | Five tests cover anchored daily/weekly/monthly/yearly intervals, month-end restoration, leap/century behavior, end dates, invalid inputs and year bounds |
| Recurrence coverage | Full-run snapshot: **326/327 lines**, **309/375 branches (82.40%)**. Final aggregate after the partial-disclosure follow-up: **326/327 lines**, **311/377 branches (82.49%)**; module gate requires 80% lines and branches; all existing coverage gates also pass |
| Ledger/report regression | Ledger **510/510 lines**, **536/593 branches**; reporting **80/80 lines**, **53/53 branches** |
| Frontend unit | **78 tests / 18 files**; 259/263 lines, 304/336 branches, 349/373 statements, 77/84 functions; original thresholds retained |
| Browser regression | **102 desktop/mobile checks** pass; **28 focused shell/recurrence checks** also pass after final help-text update |
| Static/build/packaging | Zero-warning ESLint, TypeScript production build, independent API-origin packaging test and all asset limits pass |
| API compatibility | **74 implemented operations**; nine new RULE/OCCURRENCE operations; pinned offline oasdiff reports no M09 breaking change; 142 planned operations retain exactly one owner |
| Dependency audits | OSV: **180 Maven components, zero findings**. npm: **10 moderate, development-only ESLint-related findings**, zero high/critical; dependency versions unchanged |
| Secret/repository checks | Trivy zero secrets in scanned source; seven tooling tests, actionlint, documentation/API/toolchain and whitespace checks pass |
| Final nullable schema | 56 affected backend tests (25 unit/architecture + 31 integration) and all coverage gates pass; generated types explicitly represent nullable dates, links and cursors; final oasdiff remains compatible |
| Final partial-total disclosure | 16 checks (five calendar tests, one historical-coverage recurrence scenario, ten report regressions) and all coverage gates pass; Maven BUILD SUCCESS at 20:02 IST; older supported frontends receive the partial-total warning through existing item definitions |
| Packaged workflow | Real local frontend/API/PostgreSQL/Mailpit smoke passes; exact budget/report effects, reset/link preservation, future edits, pause/resume/stop and no private browser storage; desktop/mobile screenshots visually reviewed |

The first full verify attempt after the afternoon interruption found Docker stopped and could not start its integration containers. It is excluded from passing evidence. Docker was restarted without resetting volumes; the subsequent complete verify passed all 206 tests. Initial test-fixture errors (wrong mismatch status expectation and unsupported synthetic identity status) were corrected before that full pass. The live script initially clicked before asynchronous account/category options were ready; explicit selected-value waits corrected its timing, and the complete live workflow then passed. An early payment-selector browser test used an unsuitable exact label locator; the accessible combobox locator passes on both viewports. None of these failures was hidden by reducing coverage or retrying failed financial writes with new command keys.

The 206-test full run precedes the final nullable-schema annotations and partial-total wording. The separate 56-test schema follow-up, 16-test disclosure follow-up and final frontend lint/build/packaging establish verification of those changes; the full suite was not repeated after each wording/type-only change. The packaged live pass used the final nullable schema; the later partial-total text change was verified by the targeted backend follow-up. The final coverage report combines full-run data for unchanged classes with follow-up execution for changed classes.

## Financial and calendar evidence

- Creating/generating plans leaves account balances and actual consumption unchanged. Explicit posting creates one RECURRING transaction; the ledger observer updates budgets in the same transaction. Expected and actual report sections remain distinct.
- Same-key concurrent posting and replay produce one financial effect. Changed payload/key reuse is rejected; stale outcomes return 412. Existing event links require matching direction/category, same area, posted status and no other occurrence. Partial refunds remain possible while linked; resetting preserves the recorded cash, then allows explicit correction/void as appropriate.
- Injecting an occurrence-outbox failure rolls back the new event, occurrence outcome and receipt. The expected date remains unresolved and a subsequent explicit attempt succeeds.
- Future edits preserve today's/past applied amounts/timezones and all posted/skipped snapshots. Repeated same-day edits retain immutable revisions. Tampering with revision contents is rejected.
- Monthly 31st returns after February, and annual leap-day schedules recover in leap years, including century boundaries. A timezone edit from Pacific/Pago_Pago to Pacific/Kiritimati preserves dates through the later local today; later dates adopt the new revision. Overdue state uses each occurrence's applied timezone.
- Resume requires an explicit KEEP_EXPECTED/SKIP choice. The paused and resume days are excluded from the missed window. A 150-day pause tests skipping dates not yet materialized. Reset can reopen a skipped date. Stop is terminal and cancels future unresolved dates while retaining history.
- A 300-day backlog materializes 100 rows immediately, then finishes through +90 days (391 unique dates). Expired lease/reclaim rejects the stale worker; repeat discovery/generation does not duplicate dates or due events. Paused/revoked owners cannot generate. Ownership transfer uses the new current owner, retains scheduling and revokes the former owner's mutation rights.
- Historical expected-report coverage remains incomplete while old revisions still need catch-up, including after editing the active start into the future. Unrelated account filters remain complete; draining generation updates coverage. Beyond-horizon reports explicitly remain incomplete.

## Authorization, bounds and UI

Owner-only mutations, verified member reads, stranger/private-area denial, cross-area template references, archived accounts, wrong category direction, integer-only intervals, calendar/timezone validation, explicit null clearing, missing/stale ETags, immutable history and signed cursor scopes are covered. The 100-rule fixture includes stopped rules and rejects a 101st rule; its bounded response is below 150,000 characters. Lists have a 100-row server maximum and 20-row UI pages, with at most 366 inclusive dates. These are bounded correctness checks, not production load/p95 qualification.

Browser tests exercise explicit payment/link/reset, exact decimal amounts, frozen retry key/body/version, stale draft retention and explicit reload, mandatory missed-date choice, permanent-stop confirmation, member read-only controls, permission-loss hiding, axe accessibility and mobile overflow. Rule/occurrence snapshots are retained across cache refreshes; session/area teardown remains the established privacy boundary.

| Production asset | Gzip bytes | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 136,450 | 256,000 |
| Initial CSS | 2,608 | 51,200 |
| Initial resources | 139,868 | 512,000 |
| Recurring list additional resources | 23,480 | 204,800 |
| Recurring detail additional resources (largest lazy route) | 23,983 | 204,800 |

No new package dependency was added. Frontend 0.10.0 remains independently deployable and existing frontend versions remain advertised by the API.

## Reproduction and responsibilities

Use the pinned tools in the [development guide](development.md). Full backend command: Maven `verify`. Focused recurrence: `-Dtest=RecurrenceCalendarTest,ArchitectureTest -Dit.test=RecurringIT,LegacyApiIT,ReportsIT`. Frontend unit: `test:unit -- --maxWorkers=1 --pool=threads --isolate`; browser: `test:e2e`; static/build: lint, build, test:tooling and check:bundle. Export/check contracts with `node scripts/contracts.mjs`, then frontend `contracts:types`.

Final disclosure follow-up: Maven `verify -Dtest=RecurrenceCalendarTest -Dit.test=RecurringIT#incompleteReportsCoverHistoricalRevisionsAndAccountFilters,ReportsIT`. Full backend log: `.artifacts/m10-backend-final.log`; schema follow-up: `.artifacts/m10-backend-contract-final.log`; disclosure follow-up: `.artifacts/m10-backend-delivery.log`; browser logs: `.artifacts/m10-browser-final.log` and `.artifacts/m10-focused-final.log`; final frontend checks: `.artifacts/m10-{lint,build,bundle,packaging}-delivery.log`.

`finance-tracker-react/scripts/recurring-live-smoke.mjs` requires `PFT_LOCAL_RECURRING_SMOKE=1`, synthetic `finance_m10_smoke`, packaged local API on 8080, frontend on 5173 and local Mailpit/providers. Management readiness is on 9090. The script waits for asynchronous account/category selections, uses real registration/email/session, creates a plan through the UI, records money, checks budget/report effects, resets without losing cash, relinks without a duplicate, edits future plans, pauses/resumes/stops and checks desktop/mobile layout and private browser storage. Artifacts use `.artifacts/m10-*`; raw XML/coverage/SBOM remain under backend `target`.

M11 owns shared template implementation and allocation/privacy validation; M17 owns actual notification delivery and current-state reauthorization. M18 owns retention/purge across immutable history. Hosted CI/review, production hosting, scheduler/load/lock-contention qualification, recovery, real-data migration and public launch remain with their planned modules.

## Cleanup

Verified task-owned API/frontend processes and Compose providers were stopped after the live pass. All pre-existing and synthetic database/object volumes were preserved. Docker remains available for development. No production settings or external messages were changed.
