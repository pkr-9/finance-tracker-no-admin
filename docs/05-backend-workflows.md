# 5. Backend workflows

Status: Target execution design. The [data chapter](02-domain-and-data.md) defines financial invariants; the [API chapter](03-api-contract.md) defines public commands. This chapter explains ordering, transaction boundaries, jobs, and recovery.

## 1. Request lifecycle and module contracts

```mermaid
flowchart LR
    E[HTTPS reverse proxy and size limits] --> C[CORS and request ID]
    C --> S[Session, CSRF, rate checks]
    S --> V[Transport validation]
    V --> A[Actor and workspace authorization]
    A --> I[Idempotency and version checks]
    I --> D[Domain rules and database transaction]
    D --> P[Postings, resource, audit, receipt, outbox]
    P --> R[Authorized DTO response]
    P --> J[Durable background delivery]
```

Controllers map transport DTOs and status codes. Application services resolve actor context, authorize the operation, coordinate domain policies, and own transaction boundaries. Domain policies accept typed money/date/IDs and return validated decisions. Infrastructure implements repositories, CSV parsing, email delivery, object storage, clocks, and jobs. Domain code does not read HTTP sessions or trust request-provided owner IDs.

The identity module supplies authenticated immutable user UUID and credential/session state. Workspace policy checks active membership from the database on every domain request. The ledger module owns events, revisions, postings, and report effects. Household/freelance modules call ledger application interfaces within the same local transaction. Reporting queries documented read models and never mutates financial state. Background jobs use the same application policies as interactive writes.

Use a request-scoped clock/actor context, injected `Clock` for tests, and workspace timezone for business-date rules. Disable Open Session in View. Map all required DTO fields while the read transaction is open; avoid N+1 queries through explicit projections/fetch plans. Standardize exception-to-problem conversion in one API error handler. Bound database query and request timeouts; a request cancellation does not prove its transaction rolled back, so the command receipt remains the recovery source.

## 2. Account setup and ordinary financial commands

Creating an account locks workspace usage, verifies capacity, creates the account and an explicit opening event, and increments usage atomically. A zero opening balance may have no monetary posting but still retains the opening boundary. Opening money is excluded from income/spending. A credit-card opening debt is negative signed position. Reconciliation compares the recorded balance at the chosen statement date with the user-declared statement balance; confirmation appends an explained adjustment for the difference.

For a basic transaction:

1. Resolve verified actor and workspace membership; check owner permission for basic cash income/expense.
2. Validate type, currency, amount precision, date, account/category ownership and archive status.
3. Within one transaction, claim the command receipt, lock usage/account as required, and check version/capacity.
4. Create the event and first immutable revision. Create account posting and categorized report effect using the canonical signs.
5. Append a safe audit entry and an outbox event containing resource references. Store the command result reference and update counters.
6. Commit before returning success. Notifications are asynchronous; email failure does not reverse a saved expense.

For an edit, validate the current version, append exact negations of the previous active posting/effect set at their original effective dates, then append the replacement at the new effective date. Preserve revision history and explanation. Do not update old posting amounts in place. A void creates reversals and marks the logical event voided. Linked-resource checks determine whether allocation/funding/schedule records must first be corrected. Refunded purchases cannot be edited below amounts already refunded; linked changes require explicit review.

Transfers create equal and opposite account postings under one command, with no income/consumption effect. The accounts must differ, use INR, and be authorized. A failed second leg rolls back both. Credit-card repayment uses the same mechanism. A fee is a separately categorized expense and never added invisibly to one transfer leg.

Refunds reference the original expense and enforce the remaining refundable amount under a lock. They add cash back and reduce the original consumption/capital/reimbursable classification on the refund's actual date. They do not relabel the refund as salary or rewrite the original month's purchase. Shared refunds adjust participant obligations according to the remaining original shares and contributions. Paired cross-private-area transfers authorize both owners and correct/void both event legs through their versioned group; generic single-leg edits are rejected.

## 3. Household expense and funding workflow

```mermaid
sequenceDiagram
    participant U as Member
    participant H as Household application service
    participant L as Ledger application service
    participant DB as PostgreSQL
    U->>H: Submit shared expense and command key
    H->>DB: Begin; membership, version, participant locks
    H->>H: Validate payer and beneficiary totals; allocate paise
    H->>L: Create shared event, shared-account postings, consumption
    L->>DB: Append event revision and postings
    H->>DB: Append participant obligations, audit, receipt, outbox
    H->>DB: Commit
    H-->>U: Shared detail without private account references
    U->>H: Optional link of own private funding
    H->>DB: New transaction; authorize both workspaces and ownership
    H->>L: Link/reclassify existing payment or create one cash movement
    H->>DB: Commit private bridge and safe shared activity notice
```

Shared expense entry can record what others paid, but cannot debit their personal accounts. Every private bridge is created by that private area's owner after authorization. The shared response must not reveal whether another participant has a tracked personal account or bridge. Removing a bridge retains the real payment and requires an explicit report classification; it cannot silently turn one purchase into double consumption.

The household expense creates one total consumption amount. Payer contributions describe funding. Beneficiary shares describe consumption. Obligations reflect the member-funded portion under the chapter 2 formula; joint-fund contributions do not create member receivables. Dependent shares map to the responsible adult at the time of the expense. Later responsibility changes affect future entries only.

Members can correct their own shared entries; owners can correct shared entries with a reason and notice to affected adults. Edits append the difference in obligations and preserve existing settlements. A resulting negative/positive balance is shown honestly even if it reverses who owes whom. An owner cannot use editing privileges to access private bridge details or confirm settlements as another person.

### Settlement state machine

`PROPOSED → CONFIRMED`, `PROPOSED → DISPUTED`, and `PROPOSED/DISPUTED → CANCELLED` are permitted. Disputed proposals are replaced by a new reviewed proposal rather than silently edited. Confirmation requires the other adult party, current membership, the submitted version, and sufficient current outstanding position. Lock the affected household/participant positions in stable order and recheck the amount so concurrent confirmations cannot over-settle the same debt.

Confirmed settlements append debtor-positive/creditor-negative obligation entries; they create no household expense/income. Cash evidence is optional and linked privately by each party. A reversal is a separate proposed record with its own version; confirmation by the other party appends exact opposite obligation effects and marks the original reversed. A second confirmation or replay returns the already applied outcome. Existing private cash is not deleted automatically by an obligation reversal; users are guided to correct the actual movement if necessary.

Ordinary membership removal/leave requires zero current balance, no pending settlement, and reassigned dependents. Account deletion is a privacy operation with different rules: shared history may retain an unsettled pseudonymous participant, and no private data is retained merely because another person has not settled. The departing account loses access immediately.

## 4. Freelance receipts and classifications

Creating an invoice records a receivable, not cash or earned cash-basis income. Issued invoices become OPEN; paid/part-paid are derived from effective amount and allocations. Date-based overdue is computed separately. Changes to original totals after opening are explained adjustments.

A receipt command has an existing event or a new cash input, never both. Lock the receipt and all affected invoices/claims in stable ID order. Validate workspace, client relationships, cash allocation totals, remaining invoice balances, and withholding precision. An existing imported event is reused; its cash posting remains unchanged. A new receipt creates cash once. Withholding-only settlement creates a noncash financial event with allocation facts and no bank posting.

Invoice outstanding equals effective invoice amount minus allocated cash minus recorded withholding. Unallocated receipt cash remains visible as an advance; it is not secretly assigned to the first invoice. Replacing allocations reverses prior allocation/report effects and applies the new set atomically, with a reason. Invoice status and tax-year withholding totals derive from active allocations. Editing or voiding a linked receipt is blocked until allocation consequences are explicitly resolved.

Reimbursable costs retain their original payment and separately track expected recovery. A recovered amount is classified as reimbursement recovery, not counted again as fee revenue. A receipt's cash cannot be allocated simultaneously as invoice revenue and claim recovery. Waiving a claim changes expected recovery; it does not erase the paid cost. Mixed business/personal expenses apply the declared business-use percentage with explicit paise rounding. Equipment/tax payments remain distinct from operating consumption and do not automatically create tax deductions.

Tax worksheets use the user-entered estimate for April–March, withholding allocated with dates in that period, and linked actual tax payments. Planned payment dates are reminder inputs only. There is no statutory rate lookup or automatic legal eligibility decision in this release.

## 5. CSV ingestion and undo

### Upload and review

The server enforces file size before buffering the entire upload, then checks UTF-8, header structure, delimiter, row count, column count (maximum 50), per-cell length (maximum 2,000 characters), and valid quoted CSV structure. Reject archives, binary office files, NUL bytes, malformed encoding, and oversized fields. MIME/extension alone are not trusted. A CSV cell is data, never a formula or HTML to execute. Use a maintained streaming CSV library rather than splitting lines on commas.

Create an import job and encrypted temporary object with a digest. Raw and normalized row data expire within 24 hours of upload. Queue validation after mapping. Parse dates/signs/decimal separator using the selected interpretation; never guess ambiguous day/month values. Normalize money into exact decimals, assign category candidates, and compare against existing events for duplicate candidates. Every row receives a stable row number, validation status, candidate references, and a user decision. Preview changes no financial postings.

A file digest or transaction fingerprint is evidence for review, not proof that a repeated expense is invalid. For equal-looking legitimate records, the user can explicitly import both. Existing-record LINK records a relationship without creating cash. Each file targets one account. A selected transfer validates both accounts and records one event with both postings. After that event is saved, the corresponding row from the other account statement can LINK to it without creating another transfer. Household expenses require explicit shared metadata before commit; invoice metadata can be linked afterward.

### Commit and interruption

1. Check import ownership, expiry, version, complete decisions, approved counts, and remaining capacity. Reserve enough event capacity under the workspace lock for the confirmed plan.
2. Mark COMMITTING and enqueue a durable job in the same transaction. A second commit key or replay cannot create a second commit plan for that import version.
3. Process in bounded batches for scheduling efficiency, with **one logical financial command per database transaction**. Each row or paired transfer group has a deterministic command identity derived from import ID and row/group ID.
4. Reauthorize the actor/workspace and validate referenced accounts on each command. Create postings plus durable row receipt atomically. A crash after commit but before progress update is recovered from that receipt.
5. Continue independent rows after a row-level semantic failure; pause the job for database/storage/service failures. Show exact imported/linked/skipped/failed counts. Final state is COMPLETED, PARTIAL, FAILED, or CANCELLED, with partial effects retained and disclosed.
6. Cancellation stops scheduling new commands after the in-flight transaction finishes. It never claims to roll back already imported rows. Release unused capacity reservations.
7. On preview expiry, stop uncommitted work and delete raw/normalized data. A committing import must finish or stop before the 24-hour deadline; the expiry job cancels pending rows and retains committed receipts/results.

Each worker lease is renewed during long processing. A retry can revisit completed rows safely. Partial commit is intentional and visible; pretending a 2,000-row file is all-or-nothing while committing batches is prohibited.

### Undo

Build a cursor-paged eligibility preview from durable created-event references (50 by default, maximum 100). Bound each confirmation to 100 event IDs, so large imports do not require one unbounded request transaction. Only events created by that import, still at their original imported version, and without downstream invoice/settlement/funding/refund/recurrence dependencies may be automatically voided. Linked pre-existing events are excluded. Confirmation snapshots selected IDs and rechecks eligibility per row. Report completed/blocked/failed results explicitly. Undo uses reversals, not hard deletion of financial history. It remains available from minimal receipts after raw CSV expiry.

## 6. Recurrence and reminders

The recurrence worker materializes expected occurrences through the next 90 days and catches up overdue dates. Use a unique rule/date key to prevent duplicates. Monthly/annual clamping follows the API rules, and scheduling uses the rule timezone. Changing workspace/user timezone does not silently change an existing rule; an explicit rule update creates a new version for future dates. Rule edits retain posted/skipped history and reconcile only unposted future occurrences.

Paused schedules create no new reminders or postings; stopped schedules cannot resume. Resuming a paused rule asks the user which missed expected dates to keep or skip rather than creating actual payments automatically. Occurrence posting locks the occurrence and checks its current state, then creates or links exactly one actual event under the same transaction. A skipped occurrence carries no financial effect. Overdue is derived from an expected date before today and no recorded outcome.

Budget alerts use active consumption effects and upward threshold crossings. Deduplicate by budget/month/threshold. Refunds lower current spending but do not erase the earlier alert; avoid repeated email spam when totals cross back and forth. In-app due/overdue notices, invoice reminders, and planned tax-date reminders identify their source and current scope. They never silently create an actual payment.

Optional emails are grouped into at most one daily digest per user in their selected timezone, subject to the provider-wide lower quota. Prefer generic summaries with an authenticated link; omit sensitive amounts/titles from email subjects. Before sending, recheck current membership, preferences, and account status. Security/verification/recovery mail has priority over optional digests. If quota is exhausted, keep in-app notices and defer optional email; do not buy capacity automatically.

## 7. Durable jobs and outbox

Spring scheduling wakes a PostgreSQL-backed dispatcher. Claim ready rows with a short transaction using `FOR UPDATE SKIP LOCKED`, set a lease owner/expiry, then release the claim transaction before processing. PostgreSQL documents SKIP LOCKED as suitable for avoiding contention in queue-like consumers; it is not used to obtain a consistent financial report. See [PostgreSQL SELECT locking documentation](https://www.postgresql.org/docs/17/sql-select.html).

Initial worker budget: one import/export heavy job at a time per instance and two lightweight delivery jobs. Use a separate small connection pool allocation or explicit concurrency limiter so jobs cannot exhaust interactive connections. Leases last two minutes, renew every 30 seconds, and expired leases can be reclaimed. Tasks checkpoint before their lease ends. Heavy operations have a bounded job deadline and graceful interruption.

Outbox rows commit with the business write. A dispatcher translates them into deduplicated jobs/notices and marks delivery progress. Handlers are at-least-once: unique business command keys make money effects once-only. External email is not claimed exactly-once; a timeout may mean the provider accepted the email. Use provider idempotency where available, store provider IDs, reconcile uncertain outcomes, and avoid unbounded resend loops.

Retry transient work after approximately 1, 5, 15, and 60 minutes with jitter, maximum five total attempts. Permanent validation/authorization failures become terminal with safe error codes. Failed critical jobs generate an operator alert and remain reviewable. An operator retry creates an audit record and retains the same business identity. No web endpoint permits arbitrary job payload/code execution.

## 8. Reports, exports, and retention jobs

Reports query active/reversal-aware effects with mandatory workspace predicates. Define balance-as-of, actual consumption period, outstanding receivables, and expected events separately. Use the same query definitions for charts, drill-downs, and exports; rounding occurs only at defined allocation boundaries. Aggregate net signed effects in SQL. A correction's reversal and replacement must never both be counted as current positive spending.

An export job validates authorization at request time, again at execution, and again at download. M16 uses one read-only REPEATABLE READ snapshot with a four-minute deadline, JDBC batches of 200 rows, a 32 MiB artifact cap, 128 MiB uncompressed ZIP cap and 1,000,000-row aggregate cap. For an account archive, read all included authorized areas under that snapshot, create a scope manifest, then close the transaction before uploading the encrypted result. Every captured membership version and the requester's security version are rechecked after storage IO. Changed scope invalidates the entire download. Do not expose a public object URL. See the [export handoff](exports.md) for implementation and retention responsibilities.

Text cells that could execute as spreadsheet formulas are prefixed with an apostrophe according to the export policy, with RFC-compatible CSV quoting; inspect leading whitespace/control characters before `=`, `+`, `-`, or `@`, not only the first raw byte. Validated numeric amounts remain numeric decimal strings in their columns. Include a data dictionary explaining this protective encoding. Delete temporary export objects within 24 hours after creation, and use unique private keys that reveal no email/transaction title.

Deletion processing revokes sessions immediately, schedules private data purge, severs private bridges, and replaces shared identity with a non-identifying former-member label. It does not fabricate settlements. Expiry workers clean raw imports, exports, security logs, command response caches, and inactive closed households. Jobs retry with deadlines and alert before retention deadlines are missed. The [security chapter](06-security-and-privacy.md) specifies the complete retention and restore rules.

## 9. Failure isolation and operating limits

- Email/object storage failure must not make an already committed ordinary expense disappear. Upload/exports show a failed/pending state independently.
- Database unavailability fails reads/writes safely with 503 and disables readiness. There is no in-memory fallback ledger.
- Disk pressure stops new imports/exports before threatening PostgreSQL; read/export recovery routes retain priority where resources permit.
- Capacity limits reject new affected resources with clear 409 guidance, while existing records, corrections, and deletion/export access remain available. Corrections do not consume a new active-event slot; refunds/settlements needed to close existing obligations have a bounded reserved capacity rather than trapping users at the normal limit.
- A finance write is successful only after database commit. Logs, notifications, and rendered optimistic state are not evidence of success.
- Domain job lag, partial imports, and dead-letter jobs are visible to operations through metrics and safe identifiers. Raw financial payloads never become diagnostic convenience fields.

## M10 implemented recurrence workflow

The [recurring handoff](recurring.md) specifies bounded checkpoint generation, current-owner authorization, lease fencing, applied timezones, explicit posting/link/reset and the OCCURRENCE_DUE contract for M17.

## M11 delivered shared-finance workflow

[HouseholdService](household.md) validates membership/authorship and allocations, delegates cash/report writes to LedgerWriter, saves immutable allocation/obligation history, updates budgets through the existing ledger observer and appends audit/outbox in one transaction. PrivateFundingService separately verifies ownership of the private area and declared own payer. Existing payment linking reclassifies cash without a second debit. Refunds recompute residual obligations; correction and void preserve private cash. HOUSEHOLD_CHANGED contains an event reference only and requires M17 delivery authorization.

## M12 delivered settlement and exit workflows

SettlementService serializes confirmations against current balances under the workspace lock. Only the other party may confirm or dispute. An agreed reversal appends opposite entries and detaches funding links while preserving private cash. WorkspaceService runs the financial exit policy and ends membership inside one transaction. Further household reads recheck membership. See the [settlement guide](settlements.md) for state transitions and blockers.
