# Monthly budgets — M09 implementation handoff

This guide describes the implemented monthly budget module. Read it with [transactions](transactions.md), [reports](reports.md), and the [module register](module-status.md). Notification delivery is assigned to M17; M09 records durable threshold events and exposes their settings, without claiming to send notices.

## User behavior

Open **Budgets** within a finance area. The selected month is in the URL (`month=YYYY-MM`); the default comes from the area's timezone. Owners can create one active budget per expense category and month, edit its limit/threshold/alert setting, and remove it. Members can read shared-area budgets. Categories and months are immutable on an existing budget; create a separate budget for another period.

Existing spending appears immediately, including when the budget is created after purchases. Spending is signed area consumption from the same projection as the reports. Transfers, opening balances, reconciliation adjustments and expected future movements do not consume a budget. Refunds affect their actual refund month, not the original purchase month. Corrections, voids and income/expense reclassification update the affected categories and months together.

| Example | Spent | Remaining | State / percentage |
| --- | ---: | ---: | --- |
| Limit 1,000; purchase 800 | 800.00 | 200.00 | BELOW / 80.00 |
| Another purchase 200 | 1,000.00 | 0.00 | REACHED / 100.00 |
| Another purchase 0.01 | 1,000.01 | -0.01 | EXCEEDED / 100.00 after display rounding |
| Limit 100; refund 250 with no purchase that month | -250.00 | 350.00 | BELOW / -250.00 |
| Zero limit; no spending | 0.00 | 0.00 | REACHED / null |
| Zero limit; positive spending | Positive | Negative | EXCEEDED / null |

The state uses exact amounts, independently of the displayed percentage rounded HALF_UP to two decimal places. All zero limits return `percentUsed:null`, including negative spending. Only progress-bar geometry is clamped to 0–100; the displayed spending, remaining and percentage retain their signed values. Each spending total links to the category's canonical consumption transactions over the full calendar month, including leap days.

## API and authorization

Four planned BUDGET operations are implemented under `/api/v1/workspaces/{w}/budgets`. The generated [OpenAPI contract](../contracts/openapi.json) is the executable schema; the [design catalog](03-api-contract.md) retains ownership of all 144 planned operations.

| Operation | Request and concurrency | Response |
| --- | --- | --- |
| GET collection | Required `month=YYYY-MM`; verified current member | 200, bounded `BudgetProgress[]` |
| POST collection | Owner; CSRF, Origin and Idempotency-Key; `{categoryId,month,limit,alertThresholdPercent?}` | 201, progress and ETag; Location points to the filtered collection |
| PATCH `/{id}` | Owner; CSRF, Origin and If-Match; any nonempty subset of `{limit,alertThresholdPercent,alertsEnabled}` | 200, progress and new ETag |
| DELETE `/{id}` | Owner; CSRF, Origin and If-Match | 204; no transaction deletion |

Progress contains `id`, `categoryId`, current `categoryName`, `categoryArchived`, `month`, decimal-string `limit`, `spent`, `remaining`, nullable decimal-string `percentUsed`, `state`, `alertsEnabled`, integer `alertThresholdPercent` and configuration `version`.

Limit input is a decimal string from 0 through 999999999.99 with at most two fractional digits; aggregates retain the shared money precision. Numeric JSON money, exponents and implicit rounding are rejected. Thresholds are JSON integers from 1–100 (default 80), not strings or fractions. Creation starts alerts enabled. Unknown fields and empty updates are rejected. Only an active expense category in the same area can receive a new budget. Existing budgets retain readable current category metadata and remain editable/removable after the category is archived.

Missing ETags produce 428, stale versions 412, duplicate category/month creation 409 `BUDGET_EXISTS`, and inaccessible resources 404. Membership/verified identity are rechecked on reads, writes and idempotent retries. A retried POST reuses its resource reference without duplicating a budget or crossing; if that budget has since been removed, the retry returns 404 and does not recreate it. New creation with a new key gets a new budget ID.

## Backend boundaries and transaction workflow

- `modules/budget/api/MonthlyBudgetController` handles HTTP transport.
- `budget/application/MonthlyBudgetService` owns policy, command receipts, ETags and transaction boundaries. `BudgetStore` is its persistence port.
- `budget/domain/BudgetMath` computes exact progress/crossings; `ThresholdPercent` enforces integral transport values.
- `budget/infrastructure/JdbcBudgetStore` owns budget SQL; it requires a caller transaction.
- `ledger/application/LedgerBudgetRead` exposes bounded category metadata and one grouped consumption query per month. `JdbcLedgerBudgets` implements it using the V8 `ledger_report_contributions` projection and reauthorizes each read.
- `ledger/application/LedgerConsumptionObserver` is synchronous. `JdbcLedger` invokes it after all legs, replacement effects and reversals of a complete financial operation have been appended, within the same database transaction. It supplies every affected workspace/month, including an old month reversed by a correction.
- `budget/application/BudgetThresholds` reads the final canonical totals, records crossings and updates its previous-spending checkpoint. It performs no network delivery.

Workspace/actor locking follows the existing ledger authorization order, serializing budget edits with financial commands. The observer runs after the complete operation to avoid transient crossings from intermediate reversal/replacement steps. Its exceptions roll back the ledger records, command receipt, budget checkpoint, crossing and outbox together. Spending changes do **not** increment configuration versions, so unrelated new purchases do not make an owner's edit draft stale.

Month lists load bounded metadata, one grouped monthly consumption result and the month's budget rows. They do not fetch transaction rows into Java or the browser and do not issue one aggregate per budget. The workspace category cap bounds a month to at most 200 budgets (currently 199 expense categories when the default income category is retained). The boundary fixture exercises all 199. This is a query/response bound, not a measured production latency guarantee. M21 must still qualify write/query latency under mixed load.

## Threshold event semantics

A threshold is eligible when alerts are enabled and `spent × 100 >= limit × thresholdPercent`. With a zero limit, eligibility requires strictly positive spending; an empty 0/0 budget produces no notice.

Evaluate only transitions from ineligible to eligible:

1. Creation starts from ineligible and uses existing spending. A late-created budget already past its threshold records one crossing.
2. A completed ledger operation compares its previous spending checkpoint with the final canonical spending.
3. An edit compares old configuration eligibility against new configuration eligibility using the same current spending. Enabling alerts or lowering a limit can create a crossing. Raising a threshold/limit can make it ineligible again. Changing a setting while both old and new configurations are already eligible does not manufacture a crossing.
4. Disabled budgets keep their spending checkpoints but do not produce crossings.

A database unique constraint on `(budget_id, month_start, threshold_percent)` prevents repeat notices after refunds and re-crossing or concurrent commands. Only the configured threshold is evaluated; there is no extra automatic 100% event unless 100 is configured. Returning to a previously recorded threshold cannot produce another event for that budget/month. Removing and recreating a budget creates a new identity and can produce a new crossing.

`BUDGET_THRESHOLD_CROSSED` outbox records use the budget ID as aggregate ID, its configuration version as aggregate version, and the crossing ID as payload reference. The immutable crossing stores workspace, budget, category, month, threshold, configuration version, exact limit/spent snapshot, creation time and cause (`BUDGET_CREATED`, `BUDGET_UPDATED`, `LEDGER_CHANGED`). Event type distinguishes this from ordinary `BUDGET_CREATED/UPDATED/DELETED` audit/outbox records. A conflict in crossing insertion does not produce another outbox record.

**M17 delivery obligation:** resolve the crossing payload, then revalidate current area access, active/nondeleted budget, enabled alert setting, recipients and user preferences. Do not deliver from historical membership alone. Apply the documented retry/deduplication/quota policies; the crossing's immutable numbers describe when it occurred. No M09 endpoint exposes internal crossing or outbox rows to clients.

## Persistence, security and later integration

V9 adds `monthly_budgets` and `budget_threshold_crossings`. The old username/string-category `budgets` table remains isolated for migration characterization and M20 conversion. Target reads never use it. Month storage is the first calendar day, with a year 1–9999/first-day check. Composite workspace/category and workspace/budget foreign keys prevent cross-area references; nonnegative input limit and 1–100 threshold checks also exist in PostgreSQL.

Active budgets have a partial unique workspace/category/month index and a workspace/month index. Removal sets `deleted_at` and advances the configuration version; lists/updates hide the tombstone, while immutable threshold/audit history remains resolvable. Financial effects and postings are untouched. There is no hard-delete API. M18 must include both new tables, command/outbox references and immutable-trigger handling in its authorized retention/purge workflow; indefinite retention is not a claimed policy.

M10 actual occurrence posting must continue through the public ledger writer; planned occurrences never enter budget consumption. M11 must use canonical household consumption exactly once and verify corrections/refunds/private funding through these observer hooks. Household shares do not enter personal category budgets. M14 classification effects must update canonical consumption and notify affected periods. M15 imports must reuse those commands; direct SQL inserts bypass the observer and are not an acceptable import implementation. M16 exports must reuse these signed values and scopes. M19/M21 must measure query latency/lock contention and delivery backlogs before public launch.

## Frontend workflow and cache

`features/budgets/` owns the lazy page, editor, API bindings and exact validation/month helpers. The generated `BudgetProgress` type feeds the UI. Queries are scoped by actor, workspace and month, and render `currentData` only when the request has no error. Area/session changes clear private cached data through the existing boundary. Owner-only controls are a usability rule backed by server authorization.

Budget changes invalidate that area's budget tags. Ledger/category changes invalidate budgets in every affected area as well as existing report/account/transaction tags; renamed/archived category metadata is refreshed. A background progress refresh does not replace an active configuration draft. A 412 keeps the draft and offers explicit discard/reload. Unconfirmed create or update outcomes freeze the fields and retry the original request; POST retains its exact serialized decimal body and idempotency key, PATCH its original ETag. If PATCH already committed, a retry may return 412 and the owner can reload. Removal needs an explicit confirmation and saved ETag; an unconfirmed result offers reload to reconcile it. No finance/session data is persisted to browser storage.

## Verification and local reproduction

See [M09 verification evidence](m09-verification.md) for executed results and remaining acceptance gates. `BudgetsIT` covers real sessions/PostgreSQL/CSRF, exact progress, late creation, cross-month refunds, corrections, voids, reclassification, thresholds, permission revocation, concurrency, duplicate requests, immutable snapshots, deletion/recreation, rollback and the full category bound. Pure arithmetic and frontend helper/cache tests complement desktop/mobile browser checks.

The guarded `finance-tracker-react/scripts/budgets-live-smoke.mjs` uses `PFT_LOCAL_BUDGET_SMOKE=1`, an isolated `finance_m09_smoke` database, the packaged local API on localhost:8080, the production frontend preview on localhost:5173, local Mailpit and pinned Playwright. It creates synthetic adults and finance records only. Never point it at user data. The standard development/bootstrap instructions remain in [development guidance](development.md).
