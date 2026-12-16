# Household finances — M11 handoff

Implementation date: 13 November 2026. Verification is recorded separately in [M11 evidence](m11-verification.md). Read this before M12, M15 or M18. The [module register](module-status.md) remains authoritative for acceptance status.

## Delivered behavior

Adult household members can preview and record shared purchases. Payers and beneficiaries are separate lists: an adult or joint account pays; adults and dependent aliases consume. The author or current owner can correct, refund or void an entry. Declaring someone as a payer never authorizes access to that person's private account.

All household members see the shared title, notes, category, date, amount, payer amounts, beneficiary shares, historical responsibility and obligation changes. A preview explains this before the UI asks for confirmation. Private account names, private area/event IDs, bridge IDs and whether another adult has a bridge are absent from shared detail, history, balances and reports.

Member balances are recorded obligations, not bank balances. Positive means owed to the adult; negative means the adult owes. M12 enables `settlementsAvailable`. Both adults review payments made outside the tracker. See the [settlement guide](settlements.md) for confirmation, reversal, history and departure.

## Exact allocations

`HouseholdMath` calculates in integer paise, with BigInteger intermediate multiplication. Equal, exact and percentage splits are supported. Payers must sum to the purchase; beneficiaries independently sum to the same amount. Exact shares can be zero. Percentages must be positive, have at most two decimal places and sum to 100. Largest remainder allocation distributes leftover paise; canonical UUID **text** order breaks ties, including across the signed UUID boundary.

Only the member-funded portion creates personal obligations. Allocate the sum paid by adults proportionally over beneficiary consumption, then assign each dependent's allocated portion to its recorded responsible adult. An adult's obligation change is their declared payment minus their allocated responsibility. Joint-funded consumption creates no personal receivable.

For a ₹1,200 purchase paid ₹600 by A and ₹600 by joint funds, with A/B/C consuming ₹400 each, A is owed ₹400 and B/C each owe ₹200. Joint cash falls ₹600 and household consumption is ₹1,200. A's personal household-share report shows ₹400 separately from their private ledger consumption.

Responsibility is snapshotted per revision. Changing or archiving a dependent later does not rewrite old obligations. A correction may retain historical participants/accounts/category, but may not introduce an archived reference. Newly added beneficiaries use their current responsible adult.

## Commands and API

All routes below are under `/api/v1/workspaces/{w}`. Verified identity, membership, writable area, CSRF, command receipts and version checks reuse M04–M07. Resource lookup remains area-scoped. Money is serialized as decimal strings.

| Operation | Route | Behavior |
| --- | --- | --- |
| HOUSE-SPLIT-PREVIEW | POST `/household/split-preview` | Validates a complete `SharedExpenseInput`, returns allocations and disclosure; no money written. Optional `eventId` enables authorized correction with retained historical references |
| HOUSE-EXPENSE-CREATE | POST `/household/expenses` | Keyed atomic shared purchase; returns transaction detail |
| HOUSE-EXPENSE-UPDATE | PATCH `/household/expenses/{id}` | Full allocation replacement with reason and If-Match; author/current owner |
| HOUSE-BALANCES | GET `/household/balances` | Adult positions, active flag, generation timestamp and settlement availability |
| HOUSE-FUNDING-GET | GET `/household/events/{id}/my-funding` | Requester's active private links only |
| HOUSE-FUNDING-LINK | POST `/household/events/{id}/my-funding` | Keyed own private funding, either new payment or existing event |
| HOUSE-FUNDING-UNLINK | DELETE `/household/events/{id}/my-funding/{linkId}` | Owner-only If-Match removal of a reference; cash and classification preserved |
| HOUSE-CONTRIBUTION | POST `/household/contributions` | Joint-account funding, no income/consumption/receivable; members record themselves, owner can record another adult |
| HOUSE-ALLOWANCE | POST `/household/allowances` | Owner-only tracked transfer or untracked consumption |

Existing `REFUND-CREATE`, `TX-VOID-PREVIEW` and `TX-VOID` delegate shared kinds through `SharedFinancialCommands`. Shared refunds use `householdRefund.payerReturns` (original payer-row ID and amount) and `shareReductions` (participant ID and amount). No account override is accepted. `TX-GET` and paged `TX-HISTORY` include nullable `shared` allocations; `TX-LIST` accepts `participantId`, covering payer, beneficiary, recorded responsibility, contributor and allowance recipient.

The UI uses `availableActions` such as MANAGE_SHARED, EDIT_SHARED, REFUND_SHARED and VOID_SHARED. It never infers mutation permission merely from visibility. CONTRIBUTION and tracked ALLOWANCE_TRANSFER corrections use an explicit void followed by a replacement entry.

## Corrections, refunds and voids

The purchase preview shows the obligations that the proposed allocation would create. Saved purchases, refunds and revision history show the **balance change for that revision**. A title-only correction displays ₹0 for each affected adult because it reverses and reapplies the same allocation. The household balances endpoint gives each adult's cumulative position across events. Refund details list the people or accounts that received money and the beneficiaries whose spending decreased.

Corrections append immutable revisions, reverse the prior revision's original obligations and post the replacement obligations. Ledger postings/effects use the existing exact-reversal writer. Shared corrections always detach private links with the same public wording; this avoids revealing another person's bridge through error behavior. Detachment keeps real private cash and its funding classification. Each adult can inspect and relink their own movement.

Refund returns and consumption reductions each total the refund amount. They cannot exceed the remaining corresponding original payer/share after active refunds. Joint returns credit the original joint account. The service recomputes obligations on the residual purchase and appends the difference on the refund date. Dependent responsibility remains the original snapshot. Returned private money is recorded or linked only by its recipient.

An active refund prevents correction/void of its purchase. Shared refunds must be voided in reverse creation order so each stored allocation delta can be reversed exactly. Voiding reverses effects on their original dates, keeps history, and detaches bridges without moving private cash. Recurrence links must be reset before correction/void. Corrections and refunds retain every confirmed settlement and change the outstanding balance through separate obligation entries.

## Private funding

`PrivateFundingService` is the only public bridge surface. The caller must own the private personal/freelance area and be the declared adult payer or joint contributor. Linking chooses exactly one of `existingEventId` and `newPayment`; there is no client-controlled cash direction. Purchases/contributions use FUNDING_OUT, refunds FUNDING_IN.

New funding creates one private cash movement with no ordinary income/consumption effect. Linking an existing EXPENSE/INCOME appends a reclassification to FUNDING_OUT/FUNDING_IN, reversing/replacing the same cash and removing its previous report effect. It does not create a second debit/credit. Existing unlinked funding can be reused. Linked/refunded/recurring private records cannot bypass their reference policies.

Only one active bridge may reference a private event. At most 20 active links per caller/shared event are accepted, and their total cannot exceed that caller's declared payment. Unlink requires the link ETag. Subsequent classification as an ordinary expense/income is a separate explicit transaction correction, so removing a reference cannot unexpectedly create consumption.

Shared/private writes acquire current workspace authorization in stable workspace order; existing actor serialization, event locks, receipts and SQL uniqueness prevent racing duplicate effects. UI forms retain the exact body/key/version after an unknown save result. Funding source and finance-area selection remain frozen until it resolves. A stale correction keeps the draft until explicit reload.

## Joint funds, allowances, reports and recurrence

- Contributions credit joint cash only. They create no household income, consumption or adult receivable. Optional own funding records the private debit separately.
- A tracked allowance transfers money between two different household accounts. Spending from the pocket later records consumption. An untracked allowance creates one joint-funded shared purchase for the dependent; it counts once when paid.
- Shared consumption drives existing household category/month budgets atomically. Category corrections update the corresponding ledger effects. Private funding does not duplicate private budgets or spending.
- `HouseholdReports` contributes HOUSEHOLD_SHARES to personal-area and overview scopes for current memberships, including dependents whose recorded responsibility belongs to the requester. It stays separate from private ledger totals and does not map household categories into personal category budgets. Account-filtered views exclude this area-level projection.
- `ledger_report_contributions` treats CONTRIBUTION, ALLOWANCE_TRANSFER and FUNDING_IN/OUT as transfer/funding movement rather than ordinary area cash inflow/outflow; account views still show real account cash movements.
- `HouseholdRecurringAdapter` supplies the typed HOUSEHOLD template and actual input. Plans contain expected allocations only. Explicit occurrence posting revalidates current references and writes one shared purchase with source RECURRING; linking an existing eligible purchase moves no money. Actual category must match the applied template, while amount, payers and shares may reflect the real purchase.
- Successful household, ledger and recurrence writes refresh actor-scoped reports and affected area caches, including household, accounts, transactions, budgets and recurring plans. Other actors' private caches are not targeted.

## Files and persistence

| Boundary | Entry points |
| --- | --- |
| Pure math | `modules/household/domain/HouseholdMath` |
| Application | `HouseholdService`, `PrivateFundingService`, `HouseholdStore`, `HouseholdViews` |
| Integration policies | `HouseholdReferences`, `HouseholdRecurringAdapter`, `HouseholdReports` |
| Transport/persistence | `HouseholdController`, `HouseholdOpenApi`, `JdbcHouseholdStore` |
| Ledger ports | `SharedFinancialCommands`, `SharedFinancialDetails`, `LedgerWriter.correctHousehold/voidHousehold` |
| Frontend | `features/household/HouseholdPage`, `SharedEventPage`, `PrivateFunding`, `HouseholdForm`, `SharedExpenseFields`, `AllocationView`, `householdApi`, `householdValues` |
| Routes | `/w/:workspaceId/household`, `/w/:workspaceId/household/events/:id`; existing transaction history and recurrence screens integrate allocations |
| Migration | `V11__household_finances.sql`, after V10 |

V11 owns `household_event_data`, `household_payers`, `household_shares`, `obligation_entries`, `funding_links`, and `funding_link_history`. Same-area foreign keys and revision keys bind allocations to their ledger event. Allocation/history rows are immutable; funding links have versioned detachment with immutable history. Deferred checks validate payer/share totals, zero-sum obligations, adult responsibility, joint-payer/posting agreement and refund sources/remaining limits at commit. Exact obligation reversals must reference the same event, participant and inverse amount. These checks complement application authorization and locking; they do not grant direct SQL access to clients.

`ledger_household_participants` is the scoped transaction-search projection. `SharedFinancialDetails` never exposes funding links. Current refund totals are convenience fields on purchase allocation responses, including historical revision responses; they describe **current active refunds**, not a historical refund snapshot. Names reflect current display names; recorded participant/responsibility IDs remain immutable.

Each shared mutation appends an audit action and `HOUSEHOLD_CHANGED` outbox event in its transaction. The outbox contains event ID/version, not descriptions, money or private links. M17 must fetch current authorized state and preferences before delivery. No notification-delivery claim is made by M11.

## Limits and next-module contracts

M05 limits remain ten active adults, ten active dependent aliases and three current households per adult. Shared input allows at most 30 payers and 20 beneficiaries; joint postings remain within the area's 20-account cap. Existing JSON, amount, event-capacity, range, page and rate limits still apply. This is bounded correctness, not production load qualification.

M12 consumes the immutable obligation ledger and current balance query for settlement, reversal and exit eligibility. Do not infer settlement from joint contributions or private cash. Keep payer/responsibility snapshots stable across departure; current-membership authorization must continue to protect shared/private reads. Register settlement references so later changes retain confirmed settlement history.

M15 should call these commands with deterministic import keys and explicit payer/share enrichment. Linking a pre-existing private event is a classification/reference change, not permission for import undo to erase its cash. M18 must account for every immutable allocation, obligation, refund link, bridge and bridge-history foreign key in the approved purge process. Ordinary unlink/void/departure is not privacy deletion.

Hosted CI acceptance, production migrations, notification delivery, load/lock contention, recovery and public launch remain unverified until their planned modules. No schema was applied to production or unknown user data.

## Contract transition

M11 requires frontend 0.11.0 for complete shared-template support. At M11 the API advertised that development client only. Current supported versions are in the [contract guide](api-contracts.md). [Contract transition rules](api-contracts.md#m11-pre-launch-schema-transition) record all 15 planned schema findings and the exact one-transition CI exception. This is not a claim of backward compatibility with all earlier frontend builds. The [M21 rollback rehearsal](m21-scale.md#independent-component-rollback-and-reactivation) covers local component switches.
