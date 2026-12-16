# Recurring plans and expected occurrences

M10 implements regular income and expense planning. Start future development with the [module ledger](module-status.md), [API catalog](03-api-contract.md) and [implementation plan](implementation-plan.md). The legacy recurringexpense/forecast controllers remain isolated; this module uses the target workspace, ledger, report and durable-job contracts.

## User behavior

A plan records expected activity. Creating, editing or generating a plan never creates cash, spending, income or budget usage. An owner explicitly records a payment, links a previously recorded payment, or skips the date. Members can read their shared area's plans; only its current owner can change them. Private areas remain private.

| Action | Result |
| --- | --- |
| Create | BASIC income/expense template, frequency, interval, start/end and IANA timezone; initial dates generated immediately within a bounded batch |
| Edit | New schedule revision applies strictly after today in both old and new timezones; past/today and resolved outcomes retain their applied revision |
| Pause | No generation, due notices or new payment/link commands; existing dates remain visible, outside expected report totals |
| Resume | Explicit KEEP_EXPECTED or SKIP policy for unresolved dates strictly between the pause day and resume day; today stays expected |
| Stop | Permanent; cancels future unresolved dates, retains past unresolved and all posted/skipped outcomes; never deletes cash |
| Record payment | Creates one actual ledger transaction with source RECURRING; budgets and actual reports update through the existing writer |
| Link payment | Uses an existing posted transaction in the same area; no second financial event is created |
| Skip | Resolves the date without creating a financial event |
| Reset outcome | Required reason; detaches the payment or unskips the date, preserving cash and immutable outcome history |

To correct or void a linked payment, first reset its occurrence, then use the transaction workflow. Partial refunds are permitted while linked because they do not rewrite the original payment. Linking an event with active refunds or other correction blockers is rejected. A reset on a stopped plan reopens only that retained date; it does not restart scheduling. Reminder delivery belongs to M17 and is not exposed as delivered functionality here.

## Calendar and limits

DAILY, WEEKLY, MONTHLY and YEARLY repeat every 1–12 calendar units, anchored to the original start. Weekly means multiples of seven local dates, independent of elapsed hours or daylight saving. Monthly day defaults to the start day; a day absent from a month clamps to that month's last day and returns in longer months. Annual 29 February clamps to 28 February in non-leap years and returns in leap years. A monthly day before the start date advances to the next eligible interval month. End dates are inclusive. Calendar dates are restricted to years 0001–9999.

| Bound | Implemented value |
| --- | --- |
| Plans per area | 100, including stopped plans |
| Initial backfill | Start at most 366 days before today in the plan timezone |
| Materialized future dates | Through today + 90 days |
| Generation checkpoint | At most 100 dates and 100 due notices per transaction |
| Periodic discovery | At most 50 due rules per poll; default 60 seconds |
| List page | Default 50, maximum 100; UI requests 20 |
| Occurrence/report date range | At most 366 inclusive days |

Initial backlogs can exceed one checkpoint. `generationPending` and `generatedThrough` expose progress. An empty future range beyond 90 days does not mean the plan has ended. `nextDate` may be computed beyond materialization. Overdue is derived at read time when an unresolved occurrence's date is before today in its **applied revision's** timezone; it is not a stored financial state.

## Implementation map

- Backend: `modules/recurring/domain/RecurrenceCalendar` is pure calendar arithmetic. `application/RecurringService` owns authorized commands and immutable versions; `RecurringGenerator` owns expected dates; `RecurringJobs` owns durable checkpoints; `RecurringStore` is the persistence port; `infrastructure/JdbcRecurringStore` owns SQL. `api/RecurringController` exposes nine v1 operations.
- Frontend: `features/recurring/RecurringPage`, `RulePage`, `RuleEditor`, `Occurrences` and `RecurringForm`; lazy routes `/w/:workspaceId/recurring` and `/w/:workspaceId/recurring/:id`. `recurringApi` uses generated contract types and actor/workspace-scoped caches.
- Ledger: typed `LedgerTemplates` BASIC integration delegates actual writes to `LedgerWriter`; `RecurringReferences` blocks correction/void until reset. No direct recurrence SQL creates ledger money.
- Reports: `RecurringReports` contributes only to EXPECTED. Contribution sources add `complete` and `coverageNote`; UI displays incomplete totals explicitly; partial projection definitions also carry the warning for older supported frontends. Actual totals and budgets remain unchanged until a real transaction is posted.
- Database: `V10__recurring_plans.sql`, forward-only migration after V9; no legacy-table conversion or production migration is performed in M10.

## Data and transaction boundaries

`recurring_rules` stores current configuration state/version, the active revision number, generation checkpoint and next-check instant. Its historical `owner_user_id` identifies the original creator; authorization and background eligibility use the **current workspace owner**, including after ownership transfer.

`recurring_revisions` snapshots calendar, timezone, typed template and exact-money projection with a validity window. The sole permitted revision mutation closes an open `valid_through`; all other updates/deletes are rejected. Same-day edits can leave an empty validity window. `recurring_occurrences` is unique on `(rule_id,due_date)` and references its applied revision. Only EXPECTED, POSTED and SKIPPED are stored; canceled EXPECTED rows are hidden, retain identity and can be reactivated when a future edit generates the same date. Posted/skipped history never silently adopts a new template.

`recurring_outcomes` records immutable action, actor, occurrence version, previous/current event and reason. A unique non-null `event_id` prevents one transaction resolving two dates. Composite workspace foreign keys prevent cross-area links. `recurring_pauses` stores immutable resumed windows/policies so delayed catch-up can skip dates that were never previously generated.

Owner commands use the existing verified session, Origin/CSRF, command receipt and workspace-lock rules. Creation uses Idempotency-Key; state/post/skip/reset additionally require If-Match. PATCH uses If-Match. Command replay reauthorizes the caller and does not repeat money. Posting, receipt, outcome, budget observers, audit and outbox are one transaction; any failure rolls them all back. Stale versions return 412; missing versions 428. Generated dates and due-notice checkpoints do not increment the user-edit configuration version.

For BASIC actuals, type and category must equal the occurrence template. Actual amount, account, title, notes and date can reflect what really happened. Active account/category, opening-date, money and actual-date rules are enforced by the ledger writer. Existing links require same area, POSTED status, matching type/category and no conflicting reference. Household BASIC income is available; shared expense templates deliberately remain unavailable until M11 supplies its adapter.

## Job recovery and due-item contract

`RECURRING_GENERATE` is a LIGHT durable job. Configuration changes enqueue deterministic rule/version work; resets use their command identity so a previously completed configuration job cannot suppress a new request. Each checkpoint locks/checks the lease, locks the current owner's identity and workspace, rechecks active verified ownership/membership, then locks the rule. A stale lease cannot commit. Paused/closed/revoked work exits without financial effects. Discovery uses bounded `FOR UPDATE SKIP LOCKED`; no request-scoped session is impersonated by a worker.

Committed checkpoints and unique rule/date keys make retries/reclaims safe. Completion schedules the next local midnight or an earlier pending notice from a preserved revision's timezone. Paused rules are excluded from polling; stopped rules never generate new dates but can retain overdue items for review.

`OCCURRENCE_DUE` uses occurrence UUID as aggregate and payload reference, event version 1. `notified_at` is committed atomically with the outbox row; a restart cannot duplicate it. No descriptions, notes or money are copied into the event payload. It is a due-item event, **not proof of notification delivery**. M17 must fetch and reauthorize current state, rule status, membership and preferences before delivery; a skipped/posted/canceled occurrence must not produce a stale reminder. Reset does not create a second due event for the same occurrence.

## M11 and later consumers

Implement `RecurringTemplateAdapter<T,A>` for `HOUSEHOLD` with concrete template/actual classes, Bean Validation, summary, validate, post and link methods. Do not accept arbitrary allocation JSON in the recurrence core. M11 owns payer/share validation, exact splits, shared-account/private-funding boundaries and redaction. Actual shared posting must use the ledger's atomic writer/observer contracts and register any reference guards. Expand generated OpenAPI and browser schemas when the household transport is implemented; M10 advertises BASIC shapes and returns TEMPLATE_NOT_AVAILABLE for unavailable kinds.

M15 imports can link existing events through the same occurrence command; they must not insert outcomes directly. M17 consumes due events as described above. M18 owns authorized deletion and retention across immutable revisions/outcomes, pause windows and outbox references. M19 owns scheduler lag/error metrics, worker recovery and production load/lock-contention qualification. M20 owns conversion of isolated legacy recurring data.

## Frontend guarantees

Queries use current data for the selected actor/area and hide cached values after denied reads. Plan changes invalidate Rules, Reports, Accounts, Transactions and Budgets in the affected area; ledger changes also invalidate Rules. Outcome forms snapshot their occurrence version; rule edits snapshot the selected rule. Unknown results freeze the original body, command key and version for retry, including across cache refreshes. A stale result requires explicit reload and draft discard. Stop/reset/payment actions explain their effect before confirmation. Dates, amounts and integer intervals are validated without binary floating-point money conversion.

The application remains independently deployable: frontend 0.10.0 uses the configured API origin; the service still advertises compatible older frontend versions. Production bundles exclude legacy pages and load recurrence routes on demand.

## M11 adapter delivered

HOUSEHOLD is now registered by HouseholdRecurringAdapter with typed payer/share templates and actual input, using the household command policy. The UI previews actual splits before recording a shared occurrence. Category matching, reference validation, explicit reset and single-outcome replay remain in force. Read the [household handoff](household.md) for responsibility, private funding and refund behavior.
