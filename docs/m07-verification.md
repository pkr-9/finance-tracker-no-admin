# M07 verification evidence

Date: 4 November 2026. Implementation and local verification complete; IN_REVIEW pending hosted CI/review. Hosted CI/review remains separate from local evidence. Public-launch readiness is not established.

The module adds manual transactions, corrections/voids, actual-date partial refunds, same-area and atomic owned-area transfers, statement reconciliation and complete history. See the [implementation handoff](transactions.md) and [module register](module-status.md).

## Verified source and prerequisite

M06 prerequisite fingerprint: `557da02cd040382d41a2aa888c294b24067f008ab1ae43534acf1a43eec89cab` (322 files). HEAD remains `5b74106`; M05/M06 changes were preserved. No commit, push or deployment performed.

Current combined source fingerprint from `node scripts/source-fingerprint.mjs`: **340 source/configuration files**, normalized text line endings:

```text
aba75abe7b89d6f1ef85628114e4e46e13ae6b7ed51849c54bb460d6d57e3f2e
```

The fingerprint excludes documentation, secrets, dependency caches and generated build/test output. It includes source, tests, scripts, generated API contract/types and runtime configuration. A reviewed commit and hosted workflow URLs are still required for DONE acceptance.

## Executed checks

| Check | Observed result |
| --- | --- |
| Backend `clean verify` | BUILD SUCCESS on 4 November at 04:31 IST; **145 tests**, zero failures/errors/skips: 54 unit/architecture and 91 integration |
| M07 PostgreSQL/API scenarios | **12 TransactionsIT tests**; real HTTP sessions, disposable PostgreSQL and V7 migrations; initial focused run also passed alongside five legacy contract tests |
| Ledger coverage | **442/442 lines (100%)**, **468/507 branches (92.31%)**; all ledger/platform/workspace/identity/money/legacy coverage gates pass |
| Frontend static/build checks | Zero-warning ESLint, TypeScript, one packaging test, production build and bundle budgets pass |
| Frontend unit suite | Final one-worker run: **66 tests in 12 files**, zero test or worker failures; scoped coverage 229/233 lines (98.28%), 252/285 branches (88.42%), 293/318 statements (92.13%), 60/67 functions (89.55%) |
| Browser regression | **64 passed** on desktop/mobile Chromium, including 14 new M07 runs; accessibility and viewport/storage assertions pass |
| Contract compatibility | **57 implemented v1 operations**; generated TypeScript compiles; pinned offline oasdiff reports no breaking changes against the saved M06 snapshot; 142 planned operations retain exactly one owner |
| Dependency audit | OSV: **180 backend components, zero findings**; npm: zero high/critical, 14 inherited moderate development-tool findings |
| Secret scanning | Trivy repository scan: zero secret findings; local secrets, outputs and dependencies excluded |
| Repository checks | Seven tooling tests, actionlint, documentation links/ownership/toolchain validation, 333 UTF-8 source/document checks and git whitespace checks pass |
| Packaged live workflow | Passed with the packaged API, PostgreSQL and Mailpit: synthetic adult verification, income/expense, partial refund, owned transfer/void, reconciliation and loaded history; final desktop screenshot visually reviewed |

The first frontend unit run passed 63 tests but two worker processes timed out at startup. That run is not accepted as complete evidence. The full suite was rerun with `--maxWorkers=1`, preserving isolation, all tests and unchanged coverage thresholds, and passed. Lint and TypeScript defects found during implementation were fixed before the successful build/browser runs. Frontend coverage targets configured API/config/state/money/date primitives and retained characterization code; it does not claim blanket UI component coverage.

The initial live-smoke launch was not executed because automatic approval review hit a usage limit. After resumption, approval succeeded; services had stopped during the interruption and were restarted against the same isolated synthetic database. A failed connection before service readiness is retained in the work history, not counted as application verification.

## Financial, authorization and failure evidence

MONEY-01: bank opening 5000 + income 20000 − expense 750.25 gives 24249.75 exactly. MONEY-02/03: same-area transfers and credit card payoffs change both account positions without new income/consumption effects. MONEY-04: an October purchase of 1000 and November refund of 250 preserve October consumption and produce negative November consumption. MONEY-05: correcting 100 to 120 and retrying with the old ETag leaves one correction; POST replay also returns one original effect. MONEY-06: zero/negative ordinary movements, numeric JSON money, exponents, extra fraction digits and over-limit values are rejected atomically.

Additional tests verify historical kinds across income/expense reclassification, explicit-null notes, complete revision pagination, signed filter-bound cursors, bounded search/ranges, missing/stale versions and same-area ownership. Household members can read shared entries but cannot use owner writes; household generic expense creation is unavailable until M11. Future specialized links block generic corrections.

Concurrent partial refunds produce one success and one remaining-amount conflict when their sum would exceed the purchase. Refunds retain an archived original category, restore refundable capacity when voided, and alone can use the reserved 1,000 closure slots above normal event capacity. Active refunds block invalidating their purchase. Actual refund dates and reasons remain in history.

Owned-area transfers require both private areas, deny foreign actors, prevent one-leg voids, correct/void the complete group and roll back the first leg if the destination cannot accept the second. Statement preview has no financial side effects; commit checks the account version, supports negative/zero balances, stores a zero-difference snapshot without an event and preserves precision for a derived adjustment exceeding the ordinary input limit.

The browser suite exercises decimal strings, uncertain POST retry with the original body/key, retained stale-edit drafts, explained refund/void flows, filtering, cross-area payloads and reconciliation review. Changing statement input discards a preview; an uncertain reconciliation freezes the reviewed statement until retry. M06/identity/workspace browser regressions also pass.

## Asset measurements

Production build measurements are compressed bytes, including shared lazy dependencies per the existing budget script:

| Asset scope | Measured | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 135,267 | 256,000 |
| Initial CSS | 2,345 | 51,200 |
| Total initial resources | 138,397 | 512,000 |
| Largest lazy route (transaction detail) | 20,101 | 204,800 |

No new application dependency was required. Existing 14 moderate npm tooling advisories remain documented; no automatic audit fix or major dependency substitution was applied.

## Reproduction and limits

Use the pinned Node 24.22.2, npm 11.19.1, JDK 21 and Maven 3.9.16 from the development guide. Backend command: `mvn -f finance-tracker-springboot/pom.xml clean verify`. Frontend: lint, typecheck, `test:unit -- --maxWorkers=1`, test:tooling, build and check:bundle. Browser: `npm --prefix finance-tracker-react run test:e2e`. Contracts: `node scripts/contracts.mjs`; types are generated from OpenAPI. Local evidence logs are under `.artifacts/m07-*` and are not release artifacts.

The synthetic live script is `finance-tracker-react/scripts/transactions-live-smoke.mjs`. It requires `PFT_LOCAL_TRANSACTION_SMOKE=1`, a local-profile packaged API using the isolated `finance_m07_smoke` database, frontend at localhost:5173, local PostgreSQL/Mailpit/storage providers and the pinned Playwright browser. It creates synthetic data only and must never be pointed at a real user database.

Reports/dashboard remain M08; budgets/recurrence/shared accounting/freelancer specializations/import/export remain their owning modules. M18 owns privileged purge of immutable revisions and reconciliation snapshots. Real migration, hosted CI, production operations, capacity/load qualification and public launch remain unverified here.

The final live check verifies balances through real authenticated API reads after browser actions: 24249.75 after the expense, 24499.75 after its refund, 23499.75/1000.00 across the owned transfer, restored destination 0.00 after void, and 24490.00 after reconciliation. The screenshot shows the private scope, account movements, remaining refund amount, linked-refund restriction and revision history without clipped controls. Browser financial data stays out of persistent storage. The script explicitly waits for loaded history before capture.

Cleanup: the task-owned API/frontend processes and local Compose services were stopped after verification. Existing and synthetic volumes were preserved. No hosted deployment or user data was changed.
