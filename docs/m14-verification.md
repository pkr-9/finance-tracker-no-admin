# M14 business records verification

Work began from commit `049cf75` (M13 done). M14 implements the classification, reimbursement, equipment and tax-planning scope in the [module plan](implementation-plan.md#m14--business-classifications-recoveries-equipment-and-tax-worksheet). See the [implementation handoff](freelance-business.md).

## Acceptance cases

| Area | Scenario |
| --- | --- |
| Mixed use and budgets | ₹100.05 at 50% produces ₹50.03 business consumption. Two ₹0.01 refunds together remove ₹0.01 from that business share. A backdated refund recomputes month allocation, and budgets and reports agree. Classification preserves cash. |
| INVOICE-03 | One ₹10,200 receipt allocates ₹9,000 invoice cash, ₹1,000 noncash withholding and ₹1,200 recovery. Revenue is ₹9,000 and recovery ₹1,200. Reducing recovery to ₹600 retains receipt history and leaves bank cash unchanged. |
| Concurrency | Competing claims cannot reserve more than the paid cost. Competing recovery receipts cannot over-recover a claim. Rejected commands leave no extra cash posting. |
| Corrections | Waiver preserves recovered amounts and releases the unpaid reservation. Restoring a claim rechecks cost limits. Existing waived recovery can be corrected downward. Equipment disposal and planned-payment completion support explicit clearing. |
| Equipment | ₹1,000 equipment at 75% is separate from operating consumption. Updating share to 50% changes the informational share to ₹500, with cash still ₹1,000 paid. Disposal metadata does not create income. |
| TAX-01/02 | An absent estimate yields a null gap. ₹20,000 estimate less ₹5,000 dated withholding and ₹10,000 actual tax payment gives ₹5,000 remaining. A planned ₹7,000 does not change it. Idempotent replay posts once; unlink removes the worksheet association while preserving tax cash. |
| Security and retention | Foreign-owner reads fail, stale versions fail, history rejects mutation, and deleting-owner retention removes dependent business records while preserving another owner's data. |
| Filtering | Client cash/recovery sums use exact allocations. Multi-client source costs require explicit classification attribution. Transaction filtering includes invoice, recovery, classified cost and related refunds. |

The database-backed coverage is in `ReportsIT`; `BusinessMathTest` checks money and year boundaries. Architecture checks now cover freelance API, application and domain boundaries.

## Verification status

Local acceptance is complete as of **24 November 2026**. M14 is IN_REVIEW pending hosted CI and review; M15 is ready for local development.

Completed checks:

- Eight M14 desktop/mobile browser checks passed, covering stale classification drafts, conditional estimate creation, planned deletion, combined recovery cash limits and disposal correction. Accessibility checks run against the business and tax screens.
- The complete production-build browser suite passed all **140 tests** across desktop and mobile Chromium. See `.artifacts/m14-browser-final.log`.
- All 84 frontend unit tests in 20 files passed using one isolated fork. Configured coverage was 98.56% lines and 91.42% branches.
- The production frontend build and bundle gate passed: initial JavaScript 137,869 gzip bytes, CSS 2,608 bytes, total initial resources 141,287 bytes.
- All **256 distinct backend tests** passed: 93 unit/architecture tests across 17 suites and 163 PostgreSQL integration tests across 11 suites, with zero failures, errors or skips. Repeated report runs are counted once.
- All **11 configured backend coverage gates** and executable JAR packaging passed on 24 November. Freelance coverage is 705/711 lines (99.16%) and 338/412 branches (82.04%); the separate `InvoiceAmounts` branch requirement also passed.

The packaged browser scenario passed with a fresh synthetic database, local Mailpit and the packaged API. It recorded ₹1,000 internet cost at 50% business use, ₹1,200 client travel and its full recovery, ₹2,000 equipment at 75% use, and ₹1,000 actual tax cash. The final report showed ₹9,000 revenue, ₹500 operating consumption, ₹1,200 client costs, ₹1,200 recovery, ₹2,000 equipment purchases and ₹1,000 tax cash. Bank position reconciled to ₹5,000. A ₹20,000 estimate less ₹500 withholding and ₹1,000 payment produced an ₹18,500 gap; unlinking restored a ₹19,500 gap while preserving cash and reopening the completed planned item. Planned deletion and mobile layout also passed.

Reproduce with `node scripts/freelance-live-smoke.mjs --business` under the [local synthetic setup](freelance-business.md#reproduction). The successful run is `.artifacts/m14-live-complete.log`. Earlier attempts exposed and corrected a missing SQL separator in client-filtered transaction queries; another began before the local API was ready. The final run used the corrected package. Both verified task processes and the three Compose services were stopped, preserving volumes.

### Backend verification procedure

The 23 November verification uses `.artifacts/m14-verification`, an isolated copy of the backend POM and source tree. The main IDE output directory contained stale Eclipse-generated compilation-error classes despite valid source. Maven compiled the isolated copy with the pinned Java 21 toolchain, leaving the user's `.classpath` and `.project` changes intact. SHA-256 comparison matched all 250 POM/source inputs after the final migration change; the manifest is `.artifacts/m14-isolated-verified-inputs.json`.

The checks ran in batches, retaining cumulative JaCoCo data across forks. This is not a claim that one uninterrupted `mvn verify` run passed. Initial `test` plus `ReportsIT` execution is recorded in `.artifacts/m14-isolated-reports.log`; `.artifacts/m14-verify-remaining.ps1` ran the remaining integration batches. Final packaging and all configured coverage gates passed using those execution results with `'-DskipTests' '-Dcyclonedx.skip=true' verify`; tests were not rerun during this packaging step. The authoritative result is `.artifacts/m14-final-gates.log`. An earlier invocation failed before execution because PowerShell split an unquoted Maven property; quoting the property resolved it.

| Verification batch | Passed tests | Local evidence |
| --- | --- | --- |
| Unit and architecture | 93 | `m14-isolated-reports.log`, isolated `surefire-reports` |
| Budgets, household, reports | 56 (13 + 19 + 24) | `m14-batch-household-budgets.log` |
| Identity, ledger, recurring | 47 (20 + 11 + 16) | `m14-batch-identity-ledger-recurring.log` |
| Platform, providers, contracts, transactions, workspaces | 60 (22 + 3 + 5 + 12 + 18) | `m14-batch-platform-workspaces.log` |

Logs above are under `.artifacts/`. `.artifacts/m14-final-test-summary.json` records all suite counts from the isolated XML reports. The final JAR contains both V14 and V14.1, and its SHA-256 is `84068268e1a45be7cf917e98fcad05328ddbe32ea2aa09802bdaccca8d79040e`.

Earlier interrupted backend runs do not establish acceptance. Two expanded recovery-only fixtures initially omitted the required empty `invoiceAllocations` array; those fixtures were corrected and all 24 report tests subsequently passed. Reports from the main backend `target` directory are stale and are excluded from the final count.

### Refund query scope

A read-only PostgreSQL `EXPLAIN (FORMAT JSON)` comparison confirmed that including `workspace_id` in the cumulative-refund window permits the workspace restriction below `WindowAgg`. Before the change, the workspace filter remained on the outer subquery and the plan scanned unscoped report effects. Afterwards, `effect_report` was used with a workspace index condition. Plans are retained in `.artifacts/m14-refund-plan-before.json` and `.artifacts/m14-refund-plan-after.json`; this demonstrates predicate pushdown, not a production latency benchmark.

Flyway V14.1 applies that view change while preserving the already committed V14 checksum. It changes neither cash postings nor the rounding rule. The report/budget/household batch verifies the resulting view definition; subsequent integration batches apply the canonical V14 then V14.1 migration sequence, including platform validation on restart.

## Contract, tooling and security

The 125-operation contract passed the pinned offline oasdiff check against M13 with an empty findings array. The final `LegacyApiIT` export also matched the checked-in contract. Frontend 0.14.0 is deliberately the only advertised compatible release because allocation replacement must preserve reimbursement rows. Generated types, TypeScript checks, lint, ten repository-tooling tests, the separate-deployment packaging test and documentation checks passed.

Initial JavaScript is 137,869 gzip bytes and the largest lazy route is 29,719 bytes. The largest freelance route is receipt detail at 24,768 bytes. Existing bundle budgets passed.

Trivy found zero secrets across 545 selected source/documentation paths at the scan checkpoint. On 23 November 2026, OSV returned zero findings for the unchanged 180-package Maven inventory; fresh SBOM generation was skipped in the offline Maven run. The npm audit also completed on 23 November: nine moderate advisories in development-only lint dependencies and zero high/critical findings. Earlier npm attempts failed when the registry closed the connection; the later successful refresh supersedes that limitation. M14 adds no runtime dependencies.

## Verified source and limits

Final source fingerprint: `ac647ff96c5b44b71e39fa53074e46d261fda48e6c0b4e9dcfb4f288ceb7e658` across 505 source/configuration files, produced by `node scripts/source-fingerprint.mjs`. HEAD is `f6959e7`; V14.1, its platform schema expectation and this final documentation remain working-tree changes. The user's unrelated IDE metadata edits are preserved. No commit, push or deployment was performed.

No runtime dependencies were added. Hosted CI/review, deployment, delivery preferences for due notifications, production recovery and public launch qualification remain outside this local module acceptance. This verification uses synthetic accounts and records only.
