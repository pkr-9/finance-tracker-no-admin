# Domain and Data Design

This is the target logical database and financial model. It implements product rules BR-01 through BR-16. Concrete Flyway SQL must preserve these constraints; the old four-table schema is not this model.

## 1. Ownership and common types

Use UUID identifiers generated on the server. A URL UUID is an identifier, never an authorization credential. Use `user_id` as immutable identity; email/display name may change, and usernames remain immutable in release one. None of these labels owns financial records.

Every domain record belongs to a workspace, an individual user, or a documented platform function. Workspace kinds are `PERSONAL`, `HOUSEHOLD`, `FREELANCE`. Personal/freelance workspaces have exactly one owner and no invited members. Household members have `OWNER` or `MEMBER` roles; exactly one active owner exists. Membership states are `ACTIVE`, `REMOVED`, `LEFT`. Invitations are separate from membership.

| Type | Storage and contract |
| --- | --- |
| Money | PostgreSQL `numeric(19,2)`; Java `BigDecimal`; HTTP decimal string such as `"1200.50"`; INR only |
| Input amount | Positive, at most `999999999.99`, no exponent notation, at most two decimal places; signed fields only where explicitly defined |
| Percentage | `numeric(5,2)`, 0.00 through 100.00; round only at an explicitly stated allocation boundary |
| Financial day | SQL `date`, Java `LocalDate`, HTTP `YYYY-MM-DD`; never converted through UTC midnight |
| Budget month | First day of month in SQL, `YearMonth` in Java, `YYYY-MM` over HTTP |
| Instant | UTC `timestamptz`, HTTP RFC 3339 with offset; user display uses workspace timezone |
| Version | Positive integer, incremented for each resource change; exposed through ETag and DTO `version` |
| Text | Explicit bounds: names 100, titles 200, notes 2,000, invoice references 100 characters; no HTML interpretation |

Amounts supplied as JSON numbers are rejected rather than silently converted. Account balances may be negative. Card accounts use the same signed net-position convention: a purchase decreases the position, a repayment increases it, and the UI shows `amountOwed = max(0, -position)` and any credit separately.

Explicit exceptions to positive movement inputs: opening/reconciliation balances and invoice adjustments are signed; budgets and estimated liability may be zero; cash/withholding components may be zero individually if the receipt has a positive total. Percentages and input limits are validated separately from accumulated report totals. Aggregates retain full database precision rather than being limited to the maximum individual input.

All mutable root resources have `id`, ownership key, `created_at`, `updated_at`, `version`, and actor attribution where applicable. All foreign keys are indexed where used for joins/deletion. Reference data is archived rather than deleted while referenced. Cross-workspace references are forbidden except the explicitly authorized transfer and private-funding bridge tables.

## 2. Logical relationships

```mermaid
erDiagram
    USERS ||--o{ MEMBERSHIPS : participates
    WORKSPACES ||--o{ MEMBERSHIPS : grants
    WORKSPACES ||--o{ ACCOUNTS : contains
    WORKSPACES ||--o{ FINANCIAL_EVENTS : records
    FINANCIAL_EVENTS ||--|{ EVENT_REVISIONS : revises
    EVENT_REVISIONS ||--o{ ACCOUNT_POSTINGS : moves_money
    ACCOUNTS ||--o{ ACCOUNT_POSTINGS : accumulates
    EVENT_REVISIONS ||--o{ REPORT_EFFECTS : classifies
    FINANCIAL_EVENTS ||--o{ HOUSEHOLD_PAYERS : funded_by
    FINANCIAL_EVENTS ||--o{ HOUSEHOLD_SHARES : consumed_by
    FINANCIAL_EVENTS ||--o{ OBLIGATION_ENTRIES : allocates_debt
    WORKSPACES ||--o{ INVOICES : tracks
    INVOICES ||--o{ RECEIPT_ALLOCATIONS : receives
    FINANCIAL_EVENTS ||--o{ RECEIPT_ALLOCATIONS : links_cash
    WORKSPACES ||--o{ IMPORTS : receives
    IMPORTS ||--o{ IMPORT_ROWS : validates
    WORKSPACES ||--o{ RECURRING_RULES : plans
    RECURRING_RULES ||--o{ OCCURRENCES : schedules
```

The model is a personal-finance event/posting model, not a general ledger claiming double-entry accounting or statutory accounts. Signed account postings reconcile account positions. Report effects measure consumption/income. Obligation entries reconcile household member balances. These measures are related but must not be summed together as if interchangeable.

## 3. Identity and collaboration tables

| Table | Required business columns beyond common fields | Constraints and purpose |
| --- | --- | --- |
| `identity_users` | normalized_email, normalized_username, display_name, password_hash, email_verified_at, status, security_version, preferred_timezone, adult_attested_at | M04 identity table; unique normalized email/username; status ACTIVE, PENDING_VERIFICATION, DELETING; the legacy `users` table remains separate until explicit M20 conversion |
| `policy_acceptances` | user_id, terms_version, privacy_notice_version, accepted_at | Records presented versions and adult account acknowledgment without collecting birth date |
| `spring_session` and `spring_session_attributes` | Spring Session JDBC schema plus indexed principal UUID | Flyway owns framework-compatible schema; sessions contain only minimal actor/security data |
| `session_metadata` | session_id, public_session_id, user_id, authenticated_at, absolute_expires_at, reauthenticated_at, user_agent_family, last_seen_at, last_user_activity_at | Public session-list ID differs from cookie secret; links revocation/recent authentication; polling does not extend user idle deadline |
| `one_time_tokens` | user_id, purpose, token_digest, expires_at, consumed_at, requested_at | Verification/recovery tokens stored as digests; consumption is atomic |
| `workspaces` | kind, owner_user_id, name, currency, timezone, status, last_member_activity_at | Partial unique indexes give each user at most one active PERSONAL and one active FREELANCE area |
| `memberships` | workspace_id, user_id, role, status, joined_at, ended_at | Unique workspace/user; one active OWNER per household; owner transfer updates workspace and memberships together |
| `invitations` | workspace_id, invited_email_digest, encrypted_invited_email, token_digest, invited_by, expires_at, state | PENDING, ACCEPTED, REVOKED, EXPIRED; authenticated verified email must match recipient |
| `participants` | workspace_id, user_id nullable, alias, kind, responsible_participant_id nullable, state | ADULT or DEPENDENT; dependent has active responsible adult; deleted users lose identity link and use a former-member label |
| `audit_events` | workspace_id nullable, actor_user_id nullable, action, resource_type/id, occurred_at, safe_change_summary | No passwords, raw files, full notes, or unrelated private account details; meaningful shared history remains available only to authorized members |

Enforce member/account caps while locking the workspace row. Do not rely on a pre-insert count without a lock: concurrent invitations or account creation could exceed the cap. Accepting a fourth household membership returns a documented limit error. Reject removal of the only owner until ownership transfer or closure is performed.

## 4. Financial records

| Table | Required columns | Rules |
| --- | --- | --- |
| `accounts` | workspace_id, name, type, currency, archived_at | Type CASH, BANK, WALLET, CREDIT_CARD; no bank credentials; same-workspace name uniqueness after normalization |
| `categories` | workspace_id, name, applicable_type, archived_at | Applicable INCOME or EXPENSE; normalized unique name/type; renames preserve category identity |
| `financial_events` | workspace_id, kind, state, current_revision_id, creator_user_id, source, import_id nullable, import_row_number nullable, command_id | POSTED or VOIDED; source MANUAL, CSV, RECURRING, MIGRATED; immutable event ID; no foreign key to expiring raw import rows |
| `event_revisions` | event_id, revision_no, effective_date, title, notes, amount, currency, reason, recorded_at, actor_user_id | Immutable; unique event/revision; all business changes create a revision |
| `account_postings` | workspace_id, account_id, event_id, revision_id, signed_amount, effective_date, reversal_of nullable | Immutable; account and event workspace match; reversal amount is exact negative of original |
| `report_effects` | workspace_id, event_id, revision_id, category_id nullable, effect_type, signed_amount, effective_date | INCOME, CONSUMPTION, REIMBURSEMENT_RECOVERY, CAPITAL_COST, TAX_PAYMENT, ADJUSTMENT; projections have explicit inclusion rules |
| `event_links` | source_event_id, target_event_id, link_type, operation_group_id | REFUND_OF, TRANSFER_PAIR, RECEIPT_OF, SETTLEMENT_OF, FUNDING_OF; never provides permission to read linked resource |
| `transfer_groups` | owner_user_id, from_workspace_id, to_workspace_id, from_event_id, to_event_id, state, version | Versioned root for cross-private-area transfer; both events commit/correct/void together; both workspaces owned by same actor |
| `account_reconciliations` | workspace_id, account_id, statement_date, expected_position, calculated_position, adjustment_event_id nullable | Changes require reason and create an ADJUSTMENT event, not a hidden balance override |
| `monthly_budgets` | workspace_id, category_id, month_start, limit_amount, alert_threshold_percent, alerts_enabled, last_spent, version, deleted_at | V9 target table; unique active workspace/category/month; nonnegative limit; default threshold 80%; remaining can be negative |
| `budget_threshold_crossings` | workspace_id, budget_id, month_start, threshold_percent, budget_version, category_id, limit_amount, spent_amount, cause | Immutable V9 payload; unique budget/month/threshold; same transaction as the crossing and outbox record |

Use composite uniqueness `(workspace_id,id)` and composite foreign keys for account/category/event references to prevent a row from selecting another workspace's account by accident. Cross-workspace commands create one authorized event per side and an opaque shared operation-group ID; public responses expose only the caller-authorized side.

The event-kind union is `OPENING`, `INCOME`, `EXPENSE`, `TRANSFER`, `TRANSFER_LEG`, `REFUND`, `ADJUSTMENT`, `HOUSEHOLD_EXPENSE`, `HOUSEHOLD_CONTRIBUTION`, `HOUSEHOLD_ALLOWANCE`, `HOUSEHOLD_FUNDING`, `SETTLEMENT`, `SETTLEMENT_REVERSAL`, `RECEIPT`, `WITHHOLDING_ONLY`, and `TAX_PAYMENT`. Classification determines report effects independently of kind. Settlement/withholding-only events may have zero account postings; a transfer has two within one area or a paired single leg per private area. Public create DTOs accept only their documented kind subset, never an arbitrary event-kind field capable of bypassing a specialized policy.

### Posting and reporting rules

| Event | Account postings | Report behavior |
| --- | --- | --- |
| Opening balance | One signed starting position, including negative card debt | Excluded from income and consumption |
| Income | Positive amount to destination account | Income once |
| Expense | Negative amount from source account | Consumption once, unless explicitly classified as capital/reimbursable/tax in freelance reports |
| Internal transfer/card repayment | Equal negative and positive amounts across the two accounts | No income or consumption; any fee is a separate expense event |
| Refund | Positive amount to receiving account, linked original event | Negative effect against the original category/classification on refund date (consumption, capital cost, or reimbursable cost as applicable); cannot exceed remaining refundable amount |
| Adjustment | Signed amount with explanation | Excluded from ordinary income/consumption; visible in reconciliation/report details |
| Invoice receipt | Positive cash amount; separate non-cash withholding allocation | Cash income once; invoice and withholding are separate analytical totals |
| Household settlement | Personal cash postings only when each party authorizes its own account link | Household obligations change; household consumption does not |

Position at date D equals all signed account postings with effective date at or before D, including opening and reversal/correction postings. Default lists show only the current event revision. Audit history shows every revision. A correction appends reversal postings/effects and corrected postings/effects atomically; original effective dates are preserved for reversal so historical reports are corrected consistently. A new refund is a new economic event dated when received, not a historical edit.

Future-dated actual records are prohibited; use recurring plans instead. Backdated records are allowed and show their effective date separately from the recorded instant. No financial event may be silently changed by a category rename or display preference.

### Report definitions and cross-area movements

Income is actual incoming cash classified as income, including unallocated freelance advances disclosed separately; it excludes opening money, transfers, joint contributions, settlements, reimbursements, and withholding. Consumption is the signed active expense/refund effect included in the selected scope. Freelance business consumption applies the declared business-use fraction; personal-use, equipment, tax, and reimbursable costs remain separately labeled. Add a `REIMBURSABLE_COST` report-effect type for that separate gross-cost section. Gross equipment cost and the business-use fraction are both available; neither is a computed tax deduction.

Personal summaries show own-ledger consumption and the authenticated user's household consumption shares as separate components, with an explicitly labeled sum where requested. Personal category budgets apply only to that area's own ledger categories; household shares remain governed by household category budgets, because category IDs are not implicitly mapped between areas. An account-filtered view shows account cash movements and does not infer consumption shares from who paid. It labels excluded household-share projections. Household reports show one total shared consumption amount; the cross-area overview has no grand total across overlapping scopes.

Period surplus is actual income minus the consumption defined for that report, with capital/tax/reimbursable and other exclusions displayed. Net cash change is a different measure calculated from signed account postings over the period. Cash inflow/outflow across a whole workspace excludes internal transfers and opening/correction-only movements; an individual-account statement shows every movement. Invoice outstanding, withholding, and expected recurring amounts are never added to actual cash.

Transfers between the same user's personal and freelance areas create one event per area, equal/opposite postings and a shared operation group; neither side is income/consumption. Authorize both private owners inside one transaction. Household transfers use explicit contributions/funding/settlement workflows instead. Corrections/voids of a paired transfer update both sides atomically; do not allow voiding one event leg through a generic single-event command.

## 5. Household data and calculations

| Table | Required columns | Rules |
| --- | --- | --- |
| `household_payers` | event_id, revision_id, participant_id nullable, shared_account_id nullable, amount | Exactly one payer source: adult participant or shared account; contributions sum to event total |
| `household_shares` | event_id, revision_id, beneficiary_participant_id, amount, method, percentage nullable | Shares sum exactly to event total; equal/amount/percentage allocation recorded |
| `obligation_entries` | workspace_id, participant_id, event_id, revision_id, signed_amount, reason, reversal_of nullable | Positive means owed to member; negative means member owes; entries sum to zero for each event/revision batch |
| `settlements` | workspace_id, from_participant_id, to_participant_id, amount, payment_date, state, proposed_by, confirmed_by nullable, event_id nullable, rejection_reason nullable | PROPOSED, CONFIRMED, DISPUTED, CANCELLED; only other party confirms; positive amount; immutable confirmed record |
| `settlement_reversals` | workspace_id, settlement_id, requested_by, reason, state, decided_by nullable, reversal_event_id nullable | PROPOSED, CONFIRMED, DISPUTED; other party decides; unique applied reversal per confirmed settlement |
| `funding_links` | household_event_id, payer_row_id nullable, settlement_id nullable, private_workspace_id, private_event_id, owner_user_id, amount | Private owner alone can create/read their bridge; no private account ID or title in shared DTO |
| `household_contributions` | household_event_id, contributor_participant_id, shared_account_id, amount, private_funding_link_id nullable | Adds shared cash but creates no personal receivable; contribution is not consumption |

For a purchase financed only by adults, `member net = amount personally paid - consumption share assigned to that member`. Allocate dependent consumption to its responsible adult for obligation calculations, while retaining the dependent alias only for permitted household reporting.

Joint funds do not create individual credit. For a purchase funded partly by a joint account, allocate only the member-funded fraction of consumption to member obligations, proportionally to each beneficiary's total share. Allocate the remaining consumption to joint funds. Use paise and largest-remainder allocation, with participant UUID order breaking ties, so totals exactly reconcile. Explain this rule in the split preview.

Example: a ₹1,200 purchase is paid ₹600 by A and ₹600 by joint funds, and A/B/C each consume ₹400. The member-funded consumption is ₹200 each. A is due ₹400, B owes ₹200, C owes ₹200. The joint-funded ₹600 creates no member receivable, while household spending is still ₹1,200.

On a confirmed payment from debtor C to creditor A, append `+amount` for C and `-amount` for A. Reject over-settlement relative to the current compatible debtor/creditor balances unless a deliberate separate advance/contribution is recorded. Lock the workspace obligation summary or the affected participants in sorted UUID order before checking. Two pending proposals cannot both consume the same debt after confirmation.

Shared record edits can change consumption and the resulting current obligation after an earlier settlement. They never rewrite the fact that a confirmed payment occurred; append an auditable adjustment and notify affected members. Correction of an erroneous confirmed settlement requires a reversal proposal confirmed by both parties.

### Private funding and duplicate prevention

The creator of a household expense may report that another member paid an amount but may not debit that member's private account. Each payer optionally selects or creates their own matching private account movement in a separate authorized command. Linking an already imported movement replaces its generic consumption classification with the linked-funding classification and creates no second account posting. A bridge records that change so unlink/correction is explicit.

Personal spending reports show the user's share of household consumption, not both that share and their cash contribution. Personal account-position reports still show their actual cash movement. Membership-authorized shared data is read through an explicit personal-projection query; it is not copied as another expense event. A removed member receives an authorized departure statement containing only their own historical allocation/obligation amounts before access ends; ongoing household access is not retained.

A cross-area overview returns separate personal, freelance, and household sections; release one does not provide an ambiguous combined grand total. This avoids adding household-wide consumption to personal shares of the same purchase.

## 6. Freelance tables and calculations

| Table | Required columns | Rules |
| --- | --- | --- |
| `clients` | workspace_id, name, email optional, notes optional, archived_at | Private to freelance workspace; collect only needed contact data |
| `invoices` | workspace_id, client_id, reference, issued_date, due_date, total_amount, currency, state | DRAFT, OPEN, PART_PAID, PAID, VOIDED; unique workspace/client/reference; no cash generated by invoice entry |
| `invoice_adjustments` | invoice_id, signed_amount, date, reason, actor | Explicit credit/write-off adjustment; cannot silently over-settle invoice |
| `receipt_allocations` | workspace_id, invoice_id nullable, receipt_event_id, cash_amount, withholding_amount, withholding_reference optional, withholding_date nullable, current_revision_id | One receipt can allocate across invoices; cash allocations cannot exceed its posted cash; unallocated cash remains an advance |
| `receipt_allocation_revisions` | receipt_event_id, revision_no, invoice/claim references, cash/withholding allocation facts, withholding_date, reason, actor, recorded_at | Immutable allocation history; replacement leaves prior facts available, and reports use only active allocations |
| `business_classifications` | workspace_id, event_id, nature, business_use_percent, tax_review_status, client_id nullable | Nature OPERATING, REIMBURSABLE, EQUIPMENT, PERSONAL, TAX; tax review POTENTIAL, NOT_DEDUCTIBLE, NEEDS_REVIEW |
| `reimbursement_claims` | workspace_id, client_id, cost_event_id, expected_amount, state | OPEN, PART_RECOVERED, RECOVERED, WAIVED; original expense retained |
| `reimbursement_allocations` | claim_id, receipt_event_id, amount | Total recovered cannot exceed expected amount without an explicit claim revision |
| `equipment_records` | workspace_id, purchase_event_id, description, acquired_date, business_use_percent, disposed_date nullable | Linked cost only; no statutory depreciation engine |
| `tax_plans` | workspace_id, year_start, estimated_annual_liability nullable, notes | Unique workspace/year; April 1 start; missing estimate gives no computed planning gap; user input, not statutory liability |
| `tax_payments` | workspace_id, plan_id, event_id, amount, paid_date, reference optional | Actual bank/cash movement linked once; not counted as business operating cost |
| `tax_planned_payments` | plan_id, due_date, planned_amount, completed_payment_id nullable | User-selected dates; no hardcoded government due dates |

Invoice outstanding = invoice total + signed invoice adjustments - allocated cash - allocated withholding. Lock invoice rows in sorted order when allocating receipts or adjustments. Reject negative outstanding; place excess cash in an explicitly unallocated advance instead. `PAID` means the recorded invoice is accounted for, not that withholding has been verified by government systems. A receipt allocation cannot be reused across two invoices in a way that exceeds cash actually posted.

Never create a second receipt when a user selects an imported bank credit. A request supplies either a new receipt transaction or an existing receipt ID, not both. Withholding may vary per allocation; retain its reference and date. Unlinking requires a compensating allocation history and an outstanding-status recalculation, not removal of the bank receipt.

Claims reference actual paid costs. Combined expected claims cannot exceed the corresponding cost amount; markup is separately recorded income/invoice value, not reimbursement. Refunding or reducing a cost below already claimed/recovered amounts requires explicit claim/allocation correction first. A new unclassified freelance receipt uses the workspace's default income category; allocation then separates recovery from income without changing cash. Actual withholding dates cannot be future dates.

Tax planning gap = annual estimate - recorded withholding for the selected planning year - recorded actual tax payments for that year. Display positive gap and negative excess separately. Counts are taken from canonical allocations/payment links, not from both transactions and linked objects. Business-use percentages assist classification only; they do not create a tax deduction. Reimbursement recovery is shown separately from service revenue, and gross costs/recoveries remain available for review.

## 7. Scheduling and exchange tables

| Table | Required columns | Rules |
| --- | --- | --- |
| `recurring_rules` | workspace_id, owner_user_id, event_template, frequency, interval, anchor_date, due_day, timezone, start_date, end_date nullable, state | ACTIVE, PAUSED, STOPPED; daily/weekly/monthly/annual; no money posting at rule creation |
| `occurrences` | rule_id, occurrence_date, rule_version, state, event_id nullable | Unique rule/date; EXPECTED, POSTED, SKIPPED; overdue is a date-derived display state |
| `imports` | workspace_id, account_id, owner_user_id, file_digest, encrypted_object_key nullable, size, state, mapping, totals, expires_at | UPLOADED, VALIDATING, REVIEW_REQUIRED, READY, COMMITTING, COMPLETED, PARTIAL, FAILED, CANCELLED, EXPIRED |
| `import_rows` | import_id, row_number, normalized_values, validation_codes, fingerprint, decision, event_id nullable | Unique import/row; bounded to 2,000; sensitive raw/normalized staging content expires within 24 hours |
| `import_row_receipts` | import_id, row_number, fingerprint, resulting_event_id, outcome_code | Minimal durable result for retries/undo; no raw descriptions beyond canonical records |
| `exports` | workspace_id nullable, requester_id, scope_manifest, filters, state, object_key nullable, expires_at | Account archives cover multiple authorized areas; QUEUED, RUNNING, READY, FAILED, EXPIRED; reauthorize full manifest at download |
| `notifications` | recipient_user_id, workspace_id nullable, type, resource_id, read_at, created_at | Fetch rechecks current access; shared notices omit private fields |
| `notification_preferences` | user_id, optional_email_enabled, reminder_time, timezone | One optional digest/day/user; security messages independent of optional preference |
| `delivery_attempts` | notification_id, channel, provider_message_id nullable, state, attempt_count, next_attempt_at | No false claim of delivery before provider acceptance |
| `support_requests` | requester_id nullable, category, message, contact_email optional, state | No attachments in release one; warn against including sensitive financial data |

For duplicate detection, use exact file digest for the same actor/workspace/account and a row fingerprint of normalized date, signed amount, source reference, and description. Similar fingerprints are candidates, not proof: two identical purchases may be legitimate. Repeating an accepted import command cannot duplicate rows; importing a genuinely different file with similar transactions prompts review.

## 8. Platform tables

| Table | Required columns | Rules |
| --- | --- | --- |
| `command_receipts` | actor_user_id, command_id, operation, workspace_id nullable, request_digest, state, resource_type/id, completed_at, response_cache | Unique actor/command; hash mismatch returns conflict; business receipt retained until resource purge, sensitive response cache at most 24 hours |
| `jobs` | type, deduplication_key, payload_reference, state, available_at, lease_owner, lease_expires_at, attempts, last_error_code | No raw CSV/email body in payload; unique deduplication key; retryable leases |
| `outbox_events` | event_type, aggregate_id, aggregate_version, payload_reference, created_at, dispatched_at | Written in same transaction as domain change; deduplicated downstream |
| `rate_limit_windows` | scope_digest, action, window_start, count, expires_at | Atomic bounded counters; hashed email/IP subjects, short retention |
| `deletion_requests` | user_id, state, requested_at, active_purge_due_at, completed_at | REQUESTED, PURGING, COMPLETED, FAILED_RETRYABLE; user session revoked immediately |
| `deletion_manifest` | erased_user_uuid, requested_at, purge_completed_at, expires_at | Encrypted recovery suppression list, separate from routine DB backup; retain at most 42 days after completed purge |
| `usage_counters` | workspace_id, active_event_count, account_count; daily system counters | Lock alongside relevant creation; recalculation detects drift |
| `capacity_reservations` | workspace_id, import_id, reserved_event_count, consumed_count, expires_at | Reserve confirmed import capacity atomically; release on completion/cancellation/expiry; no permanently stranded quota |

Job processing is at-least-once. Financial effects are once per business key because of unique constraints and atomic command handling. No claim of exactly-once external email delivery is made.

## 9. Transaction, query, and indexing policy

Use READ COMMITTED by default plus explicit row locks for scarce resources and allocation limits. Acquire account, invoice, participant, and workspace locks in stable UUID order. All create/edit/void posting effects, balances, audit, command receipt, and outbox entries commit or roll back together. Never send email or upload a large file while holding a financial database transaction.

Use optimistic versions for editing existing resources. A stale `If-Match` returns 412 with a safe refresh path. On a deadlock, retry at most twice inside the idempotent command boundary with jitter. Do not blindly retry a whole non-idempotent request.

Indexes must include:

- `financial_events(workspace_id, created_at DESC, id DESC)` and revision/effective-date lookup for transaction filtering.
- `account_postings(workspace_id, account_id, effective_date, id)` for balances and statements.
- `report_effects(workspace_id, effective_date, category_id, effect_type)` for month/range aggregates.
- `memberships(user_id, status, workspace_id)` and active-household owner uniqueness.
- `monthly_budgets(workspace_id, category_id, month_start)` unique where `deleted_at IS NULL`; active `(workspace_id, month_start)` listing index. The isolated legacy `budgets` table remains for M20 conversion.
- `budget_threshold_crossings(budget_id, month_start, threshold_percent)` unique; see the [M09 handoff](budgets.md) for upward-crossing, tombstone and M17/M18 obligations.
- `invoices(workspace_id, due_date, id)` and allocation `invoice_id`/receipt-event indexes.
- `obligation_entries(workspace_id, participant_id, created_at)`.
- `jobs(state, available_at)` with a partial index for claimable jobs; occurrence unique rule/date.
- `imports(owner_user_id, workspace_id, file_digest)` and unique import/row receipts.

List endpoints use bounded cursor pagination with stable tie-breakers. Default page size 50, maximum 100. Search is workspace-filtered and parameterized; escape wildcard characters in literal substring searches. Inspect query plans at the release dataset before adding optional text indexes. Reports aggregate in SQL rather than loading every transaction into Java or the browser.

No shared application cache of financial query results is required at launch. If later added, keys must include actor visibility context, workspace, version, and filters; membership revocation must invalidate access immediately.

## 10. Migration and retention constraints

Flyway creates and evolves the schema; production Hibernate uses `validate`, with SQL/value logging disabled. Never silently adopt an unknown production schema with an automatic baseline. Inspect existing constraints and back up before an explicit migration.

Legacy users receive private personal workspaces. Existing category strings are normalized with a review report for collisions. Existing transactions map to an `Unassigned legacy account`; its opening balance is zero and its position is explicitly described as reconstructed recorded activity until the user reconciles it. Preserve original IDs in migration mapping tables, not guessed account histories. Budgets map to normalized categories/months, and recurring rules preserve their original schedule meaning. No private records are made household-shared during migration.

Private purge removes records and links owned by the deleted user. Shared amounts needed by others remain with pseudonymous participant identity; private funding bridges are removed. Financial correction history is retained with the parent data rather than copied into indefinite diagnostic logs. Deletion, backup, and temporary-file expiry follow the [security chapter](06-security-and-privacy.md).

## M10 implemented storage

See the [recurring handoff](recurring.md) for V10 rule/revision/occurrence/pause/outcome tables, unique rule/date and event constraints, immutable revisions and owner-transfer behavior.

## M11 implemented persistence

V11 adds immutable household event metadata, payer/share snapshots, obligation entries and funding-link history, with versioned private-link detachment. Same-area foreign keys, exact reversal guards and deferred allocation/joint-posting/refund checks protect commits. `ledger_household_participants` powers participant search. See [household handoff](household.md) for actual schemas, residual refund rules, responsibility snapshots and M12/M15/M18 contracts.

## M12 implemented persistence

Flyway V12 stores proposals and reversal requests separately. Confirmation produces two opposite obligation entries for the adults involved. The database checks the amount, parties, financial event and absence of cash and consumption entries at commit. The scoped history view includes material financial revisions, shared decisions and membership changes. The departure projection uses the responsible adult recorded on each historical share. See the [settlement guide](settlements.md).
