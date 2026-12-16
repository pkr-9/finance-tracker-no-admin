# Transactions, transfers, refunds and reconciliation

M07 implementation reference. Verification is in [M07 evidence](m07-verification.md); dispatch and acceptance remain in [module status](module-status.md). The ledger rules in [M06](ledger.md) continue to apply. This document describes implemented local behavior, not public-launch approval.

## Scope and entry points

Sixteen operations implement TX-*, TRANSFER-*, OWNED-TRANSFER-*, REFUND-CREATE and RECONCILE-*. The generated [OpenAPI](../contracts/openapi.json) and [TypeScript schema](../finance-tracker-react/src/api/generated/schema.ts) are the executable shapes. `FinanceTransactionController` owns HTTP mapping; `FinanceTransactionService` composes authorization, ledger commands and receipts; `TransactionQueries` owns bounded lists/history. They live in the ledger module, separate from the retired legacy transaction package.

Frontend routes are `/w/:workspaceId/transactions`, `/transactions/:id` under that area, `/w/:workspaceId/transfers`, `/w/:workspaceId/owned-transfers/:id`, and `/w/:workspaceId/accounts/:id/reconcile`. Accounts link to filtered transactions and complete opening history. Forms use decimal strings and area calendar dates. Detail includes current movements, effects, links, permitted actions and complete paginated revisions.

## Financial behavior

- Manual income credits an account and contributes positive income. Manual expense debits an account and contributes positive consumption. Private owners can create both; household owners can create joint income. Shared expense allocation remains M11.
- A reasoned correction appends a revision, reverses only the prior active postings/effects on their original dates, then posts replacement effects. Unlinked basic income/expense may be reclassified with a compatible category. Omitted notes are retained; explicit null clears notes.
- Voiding appends a reversal revision and retains history. Its preview is read-only and does not need an idempotency key. Opening events and individual cross-area transfer legs cannot use generic void. Refund and reconciliation adjustment events can be voided with a reason.
- Refunds belong to an active expense, retain its category, credit the chosen account, and subtract consumption on the actual refund date. Refund date cannot precede purchase. Multiple partial refunds cannot exceed the purchase; workspace/event locks serialize the check. Active refunds block correcting/voiding the purchase until those refunds are voided. Archived historical categories are retained; a new refund cannot select an archived account.
- Same-area transfers and credit card repayments debit one account and credit another, without income/consumption effects. Correcting or voiding the transfer always changes both postings.
- Transfers between the same owner's personal and freelance areas create two linked legs atomically. Both areas are authorized and locked in sorted order. A group ETag governs correction and void; independent leg edits are forbidden. Private group identifiers do not appear in household data.
- Statement preview computes the account position through the inclusive statement date. Commit checks the account ETag and adds an adjustment equal to statement minus calculated position. A zero difference stores an explained reconciliation without a zero movement. The statement input has the usual input bound; the derived difference can exceed that bound while retaining exact aggregate precision. Adjustments do not contribute income or consumption.

## Consistency, permissions and limits

POST commands require a UUID idempotency key except previews. An atomic transaction includes the financial event/revisions, account postings, report effects, audit/outbox and receipt. Replays reauthorize and return the recorded resource. PATCH corrections use strong If-Match; stale requests return 412 and missing versions return 428. Refund creation adds a new resource, so it uses locked remaining-amount validation rather than a parent ETag. Void and reconciliation commits require the corresponding root/account ETag.

Normal active-event capacity remains 10,000 per area including opening events. Refunds alone may use an additional 1,000 slots to close existing activity; reaching 11,000 rejects further refund creation. Correcting existing events requires no new capacity; void frees a slot. Owned transfers fail entirely if either area cannot accept its leg.

All access rechecks the active identity/session and area membership in the transaction. Read access to shared activity does not grant configuration/write access. Resource lookup is scoped to its area; foreign IDs return 404. SQL parameters carry user values; query field names and sort are fixed. Operational audit/outbox contain resource identifiers, not amounts, notes or bank data.

V7 adds historical revision kind, `transfer_groups`, immutable `account_reconciliations`, refund constraints and closure capacity. It retains V6 immutable history and exact reversal constraints. No legacy financial records are automatically imported.

## Query and cache contracts

Transaction lists default to the current calendar month in the area's timezone, inclusive dates, descending effective date then UUID. Ranges are capped at 366 days; page size defaults to 50 and is capped at 100. Supported filters: accountId, categoryId, type, source, and literal title search up to 100 characters. Household participant filtering uses M11 responsibility snapshots. In freelance areas the client filter includes current invoice allocations (including withholding-only entries), recovery allocations and explicit cost classifications, including their refunds. The Clients page links to this filter. All IDs in filters are authorized. A cursor binds actor, area, filters and sort and expires after one hour; changing filters starts a new page. This is keyset navigation, not a frozen export snapshot; concurrent edits can change membership of later pages.

History has the same bounded page-size policy and sorts by revision number descending. It covers all retained revisions, including opening events. Corrections can include both original-date reversals and new-date postings within one revision.

All frontend requests use the shared API/session boundary. Mutation invalidation covers Accounts, Categories, Transactions and Reports for every affected area. Cross-area creation/correction/void invalidates both private scopes. Area changes clear drafts and request generations. Unknown POST outcomes freeze the captured body, path, key and version for a safe retry. Explicit edit sessions retain drafts when background cache data changes; a conflict requires reviewing the saved version before restarting the edit. Reconciliation preview is discarded when statement fields change.

## Extension contract for later modules

Implement `FinancialReferencePolicy` in the owning module and register it as a Spring bean. Within the already authorized financial transaction, return stable blocker codes and actionable guidance for CORRECT, VOID and REFUND. The ledger writer calls the same policy before corrections/voids, so another endpoint cannot bypass checks. The existing policy blocks active refunds and conservatively blocks unrecognized financial links. Future household/invoice/recurring modules own the specialized action and regression tests before allowing a linked correction.

Use `LedgerWriter.post` for ordinary initial postings and `postExplained` when the initial financial event requires a reason. Use `correct` or `voidGroup` with the complete atomic group, never update history rows. Callers own the encompassing database transaction and public command receipt. Exact signed report effects and original-date reversals are the M08 report source; do not sum current transaction amounts or exclude reversal rows. Opening, transfer and reconciliation adjustments contribute to positions but not income/consumption. Refund consumption is negative on its own actual date.

M08's focused read set: this document, `TransactionQueries`, `FinanceTransactionService`, `LedgerRead`, V6/V7 schema, `TransactionsIT`, generated schemas and the transaction API tag definitions. Dashboard/report APIs are not implemented by M07.
