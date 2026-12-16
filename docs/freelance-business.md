# Freelance business records (M14)

This is the implementation handoff for business classifications, reimbursable costs, equipment and the tax worksheet. Use it with [M13 receivables](freelance-receivables.md), [budgets](budgets.md), [reports](reports.md) and the [module register](module-status.md). All records belong to a private FREELANCE area; only its owner can read or change them.

## Workflows and accounting

| Workflow | Recorded result |
| --- | --- |
| Business → classify a paid expense | OPERATING, REIMBURSABLE, EQUIPMENT, PERSONAL or TAX; business-use percentage; tax-review label; optional client; reason and history. Cash does not move. |
| Client costs → add claim | Links a client and expected reimbursement to an existing paid expense. Combined reservations cannot exceed the cost remaining after refunds. |
| Receipts → recovery allocation | The same cash ceiling covers invoice cash and reimbursement recovery. Withholding remains a separate noncash amount. Replacement retains every revision and leaves the bank movement unchanged. |
| Client costs → waive or restore | Waiver releases the unpaid reservation but retains recovered cash and history. Restoration rechecks the cost ceiling and classification. |
| Equipment → add or edit | Links a paid expense to description, acquisition date, business-use share and optional disposal date. Explicit null clears an incorrect disposal. Sale proceeds require a separately recorded income transaction. |
| Tax worksheet → annual estimate | April 1 through March 31, identified by the starting year. Estimate and remaining planning amount stay null until an estimate is supplied. Zero is a valid explicit estimate. |
| Tax worksheet → payment | Creates an actual ledger expense or links an existing unrefunded paid expense in that year. Linking and retrying do not duplicate cash. |
| Tax worksheet → unlink | Removes the worksheet association and reopens any completed planned dates. The original cash entry and TAX classification remain. |
| Tax worksheet → planned date | A dated target and amount; optional completion link to an active actual payment in the same year. These targets never reduce the planning gap. |

The remaining planning amount is the entered annual estimate minus withholding dated within that April–March year minus active linked actual payments. Negative values represent a planning excess. The application calculates no legal tax liability, statutory due dates, deductibility or depreciation. POTENTIAL, NOT_DEDUCTIBLE and NEEDS_REVIEW record the owner's assessment.

Operating consumption uses the business-use share, rounded HALF_UP to paise. For example, ₹100.05 at 50% produces ₹50.03. Refunds apply the original classification: cumulative refunded business share is rounded once, and each refund receives the difference from the preceding cumulative share, ordered by date and event ID. This prevents repeated fractional refunds from manufacturing paise. Backdated refund changes notify all affected refund months so budgets follow the same projection.

Equipment purchases, reimbursable costs and tax cash are separate gross measures; personal operating share is excluded from consumption. Equipment business-use share is an additional informational measure. Changing a classification recalculates historical reports and affected category budgets, with an immutable classification history.

Cash revenue excludes recovery allocations. An unallocated receipt advance remains cash income under the existing cash-basis rule. Reallocating advance to recovery can therefore change income without changing cash. Claims reserve expected amounts while open and only recovered amounts when waived. A waived claim permits retaining or reducing existing allocations; additional recovery requires restoration.

## Read models and filters

The Business page separates cash revenue, operating business costs, client costs paid, recoveries, equipment purchases, actual tax cash, unpaid invoices, dated withholding, current unrecovered claims, personal-use costs and equipment business-use share. Each metric states its time basis: unpaid invoices are through the report end date, claims are current, and cash/cost/withholding measures use the selected period.

Whole-area cash and cost metrics link to canonical transaction contribution views. A client-filtered receipt may contain multiple clients, so client revenue/recovery use exact allocation sums and do not link to a misleading whole-transaction amount. Cost attribution uses the explicit classification client, including refunds of that cost. Creating claims for different clients clears automatic cost attribution; owners can set the desired classification explicitly. Invoice and claim list links remain available.

Queries use bounded pagination. Reports accept at most 366 inclusive days. The first worksheet implementation caps each year's actual payment records and active planned dates at 100; unlinking preserves a payment record. Claim and equipment lists use workspace/filter-bound signed cursors. Business history uses bounded descending resource versions. The refund window partitions by workspace and original cost so PostgreSQL can apply the workspace restriction before calculating cumulative refunds.

## Implementation entry points

| Boundary | Files and responsibilities |
| --- | --- |
| API/application | `BusinessController`, `BusinessService`, `TaxService`, `BusinessViews`, `BusinessStore` in `modules/freelance`: typed requests, owner authorization, money/date checks, versioning, atomic commands and history. |
| Persistence | `JdbcBusinessStore` and Flyway V14: classifications, claims, immutable receipt recovery rows, equipment, tax plans/payments/dates and business changes. V14.1 scopes the refund window; the committed V14 checksum is preserved. |
| Shared receipt port | `BusinessService` implements `ReceiptClaimAllocations`. Receipt revisions append invoice and claim rows before `FreelanceStore.publish` makes that revision current. Reads include recovery rows for every revision. |
| Ledger/report projections | `ledger_original_effects` is signed raw history; `freelance_cost_effects` applies classification/refund rounding; `ledger_report_effects` feeds existing contributions, report/drill-down and budget consumers. Cash postings are unchanged. |
| Correction guards | `FinancialReferencePolicy` blocks generic correction/void/refund while active claims, equipment or tax-payment links depend on the cost. Receipt corrections must use allocation replacement. |
| Events and retention | `TaxDueNotices` creates one ID-only TAX_PAYMENT_DUE outbox event per due pending item. `FreelanceRetention` deletes M14 children before M13 roots, only under deleting-owner policy. |
| Frontend | `features/freelance/BusinessPage`, `ClaimsPage`, `EquipmentPage`, `TaxPage`, `BusinessHistory`, `businessApi`, `RecordedCostSelect` and receipt recovery fields. Routes are `/w/:workspaceId/business`, `claims`, `equipment`, `tax`. |

The API snapshot now includes 17 M14 operations: classification GET/PATCH; claim and equipment list/create/update; worksheet GET/PUT; actual payment create/unlink; planned date create/update/delete; freelance report; resource history. See [OpenAPI](../contracts/openapi.json) and generated frontend types.

Creates and allocation replacements use the existing durable idempotency protocol. Versioned edits require If-Match; creating an estimate on a previously nonexistent plan requires If-None-Match: *. A competing creation returns 412. Creating a planned date or payment can materialize a plan with a null estimate, so reload the worksheet version before editing it.

The transaction lock serializes claims and receipt allocation within the area. Composite foreign keys prevent cross-area links. Deferred receipt checks verify that published claim totals match their header, invoice-plus-claim cash fits the source, and claims are not over-recovered at commit. Historical allocation rows and business changes cannot be edited outside the authorized retention path.

Frontend mutations invalidate actor/workspace-scoped accounts, transactions, reports, budgets and freelance data. Forms preserve stale drafts and offer an explicit reload; idempotent receipt/payment requests retain their command on uncertain delivery. PUT and DELETE use their own conditional headers. There is no browser persistence of entered financial records.

Release 0.14.0 is the sole advertised frontend version: an older receipt editor cannot preserve recovery rows during replacement. This is a local pre-launch compatibility boundary. M19/M22 still own independent hosted rollout and rollback qualification.

## Next-module contracts

- **M15 imports:** use ordinary financial commands, then explicit classification/receipt enrichment. Never insert around claim or tax-link guards. Undo must check references; unlinking a worksheet payment alone does not void cash.
- **M16 exports:** snapshot canonical contribution views for measures; use original revisions for cash history. Include classifications, claim positions and all receipt allocations, equipment and worksheet associations. Distinguish current balances from period totals.
- **M17 notifications:** consume TAX_PAYMENT_DUE by resource ID, reload current year/date/completion/owner access and preferences at delivery. No money or contact data is carried in the outbox. Due edits do not automatically send a second notice. M14 only produces events.
- **M18 retention:** reuse the extended freelance contributor and deletion-policy guards; no bypass of immutable-history triggers.
- **M19 operations:** migrations V14 and V14.1 precede the matching frontend. V14.1 replaces only the refund projection and supports databases already at V14. Qualify monitoring, deployment and recovery with the final release.

## Reproduction

Use a fresh synthetic database and the [local platform setup](platform.md#local-startup), with the packaged API at localhost:8080, production frontend preview at localhost:5173 and local Mailpit. From the frontend directory, set `PFT_LOCAL_FREELANCE_SMOKE=1` and run `node scripts/freelance-live-smoke.mjs --business`. This runs the M13 receipt workflow followed by M14 classification, recovery, equipment and tax workflows, and verifies exact reports and bank position.

See [M14 verification](m14-verification.md) for executed checks and limitations. This module does not imply public launch or hosted acceptance.
