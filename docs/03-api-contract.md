# 3. API contract

This chapter defines the design contract and permissions. For the 148 implemented operations, see the [OpenAPI snapshot](../contracts/openapi.json), [operation list](m21-coverage.md#operation-review-queue) and [observed outcomes](m21-api-outcomes.md). See also [architecture](01-stack-and-architecture.md) and [data rules](02-domain-and-data.md).

## 1. Protocol and shared conventions

The public base path is `/api/v1`. Production uses HTTPS JSON with UTF-8. Except for multipart uploads and file downloads, requests/responses use `application/json`; errors use `application/problem+json`. Dates are `YYYY-MM-DD`, months `YYYY-MM`, timestamps UTC RFC 3339, IDs UUID strings, and money decimal strings such as `"1250.50"`. Currency is `INR` only. Never send money as a JSON number. Counts, versions, and percentages expressed as integer basis points may be numbers; percentage form inputs use decimal strings.

No trailing-slash dependency, HTTP GET side effects, or financial operations in query strings. JSON field names are camelCase. Reject unknown request fields and fields that clients cannot control, including owner, creator, calculated balances, status transitions, and workspace IDs conflicting with the path. Nullable fields distinguish explicit clearing from an omitted PATCH field. PATCH is a documented partial DTO, not arbitrary JSON Patch. Empty PATCH requests fail validation.

Return 200 for reads/updates/actions, 201 plus `Location` for created resources, 202 plus a status resource for queued work, and 204 for completed no-body actions. A singleton response is the resource itself; list responses are `{ "items": [...], "nextCursor": null }`. Computed reports have named totals and explicit scope, not the list envelope. Never return persistence entities or lazy relationships directly.

Every response carries an opaque `X-Request-ID`; clients may supply a valid UUID, otherwise the server generates one. Clients can report it to support. Financial/authenticated responses use `Cache-Control: no-store`. Public versioned assets are cacheable at the frontend host. API schema/docs are published as build artifacts; interactive production Swagger UI is disabled.

### Sessions, request headers, and permissions

Browser requests use `credentials: include`. Unsafe requests require `X-CSRF-TOKEN` from AUTH-CSRF, including public registration, login, and recovery. See [security](06-security-and-privacy.md) for exact cookie and origin settings. A successful authentication transition requires a fresh CSRF fetch before another write.

`Idempotency-Key: <UUID>` is mandatory for all authenticated resource-creation and command POST operations below, including job requests; it is not required for auth token operations, previews, or support submissions. The key identifies one user intention. Retrying a timed-out request reuses it and the exact same payload. Reusing it with a different payload/path returns 409 `IDEMPOTENCY_KEY_REUSED`. Store the body digest and result reference atomically with the effect. Replays recheck current authorization before returning anything. A response body cache expires after 24 hours; a minimal durable receipt prevents recreating the same financial effect afterward. Deleted resources return 410 to an authorized owner rather than being recreated by a stale retry.

Mutable resource detail reads return `ETag: "<version>"`; PATCH, DELETE, and transitions on existing roots require `If-Match: "<version>"`. Return 428 if absent and 412 if stale. Lists include each resource's `version`, which can form the same quoted precondition for a small inline edit. Fetch full details for complex edit forms. Preview responses include the resource versions they depend on. Batch import commits use the import root ETag and validate each linked resource separately. Creation uniqueness conflicts use 409. The header, not a client-edited version body field, is the write precondition.

Permission abbreviations in the catalogs:

- **Public**: an unauthenticated browser may use it, subject to CSRF/rate checks where relevant.
- **User**: authenticated active user; some identity endpoints permit unverified users.
- **Verified**: authenticated, email-verified active user.
- **Member**: current membership of the path workspace; personal/freelance membership belongs only to its owner.
- **Owner**: current workspace owner; **Author**: the creator of a shared entry or the owner correcting that shared entry.
- **Party**: authenticated adult participant of the specific settlement. Being owner does not substitute for being a party.
- **Recent**: password reauthentication within five minutes, in addition to the other permission.

A user-supplied workspace ID is a selector, never proof of authorization. Unauthorized resource IDs return 404 to avoid revealing existence. An authorized member attempting an unavailable action receives 403. Household responses contain only shared fields; private financial account and funding-link IDs are never included in shared DTOs.

### Query conventions

Paginated collections accept `limit` (default 50, maximum 100) and `cursor`. The server signs opaque cursors and binds them to workspace, sort, and filter values. A cursor is not authorization. Reusing it with changed filters returns 400 `INVALID_CURSOR`. Stable descending `effectiveDate,id` is the default for transactions; other lists document a stable date/name and ID order. Cursor pagination is not a frozen snapshot: a refresh is required after changes. Exports use a consistent snapshot.

Transaction filters: `from`, `to` (both inclusive, maximum 366 days per list/report request), `accountId`, `categoryId`, `type`, `q` (maximum 100 characters), `participantId` for households, `clientId` for freelance, and `source`. Each filter is validated and bound as a query parameter in SQL. Omit dates for the current calendar month in workspace timezone. An explicit export may cover the complete retained history. Aggregate reports return their actual `from`, `to`, `workspaceId`, `currency`, `generatedAt`, and included account IDs.

## 2. Identity and service catalog

All paths in the following tables are relative to `/api/v1`. `[]` denotes a collection shape, not a literal URL segment.

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| AUTH-CSRF | GET `/auth/csrf` | Public | No body → `{token, headerName:"X-CSRF-TOKEN"}`; creates a pre-auth session if needed |
| AUTH-REGISTER | POST `/auth/register` | Public | `{email, username, displayName, password, adultAttested:true, acceptedTermsVersion, acceptedPrivacyVersion}` → 202 generic acknowledgment; verification email queued |
| AUTH-LOGIN | POST `/auth/login` | Public | `{identifier, password}` → `SessionView`, rotated session cookie; identifier is email or legacy-compatible username |
| AUTH-ME | GET `/auth/session` | User | → `SessionView`; 401 when absent/expired |
| AUTH-LOGOUT | POST `/auth/logout` | User | No body → 204; revoke current session and expire cookie |
| AUTH-RECOVER | POST `/auth/password-recovery` | Public | `{email}` → 202 identical acknowledgment for known/unknown email |
| AUTH-RESET | POST `/auth/password-reset` | Public | `{token, newPassword}` → 204; consume token, revoke all user sessions |
| AUTH-VERIFY | POST `/auth/email-verification` | Public | `{token}` → 204; consume token and mark verified |
| AUTH-RESEND | POST `/auth/email-verification/resend` | Public | `{email}` → 202 generic acknowledgment |
| AUTH-REAUTH | POST `/auth/reauthentication` | User | `{password}` → `{reauthenticatedUntil}`; rate limited |
| AUTH-SESSIONS | GET `/auth/sessions` | User | → paginated `{id, current, createdAt, lastSeenAt, deviceLabel, expiresAt}`; no raw cookie/session secret |
| AUTH-REVOKE | DELETE `/auth/sessions/{sessionId}` | User | Own session only; no resource ETag needed for idempotent revocation → 204 |
| AUTH-REVOKE-OTHERS | POST `/auth/sessions/revoke-others` | User + Recent | No body → `{revokedCount}` |
| AUTH-PASSWORD | POST `/auth/password-change` | User + Recent | `{newPassword}` → 204; revoke all sessions, including current |
| AUTH-EMAIL-START | POST `/auth/email-change` | User + Recent | `{newEmail}` → 202 generic acknowledgment; verify proposed address before replacing identity |
| AUTH-EMAIL-CONFIRM | POST `/auth/email-change/confirm` | Public | `{token}` → 204; atomically change verified address, notify old address, revoke all sessions |
| PROFILE-GET | GET `/profile` | User | → `Profile` and ETag |
| PROFILE-UPDATE | PATCH `/profile` | User | `{displayName?, timezone?}` → `Profile`; username is immutable in release one |
| SERVICE-INFO | GET `/service-info` | Public | → `{apiVersion, backendVersion, environment, supportedFrontendVersions, registrationOpen, capabilities, limits, notice, privacyVersion, termsVersion}`; no internal host details; see implemented M02 [platform handoff](platform.md) |
| SUPPORT-CREATE | POST `/support-requests` | Public/User | `{category, message, contactEmail?, requestId?}` → 202 generic receipt; no attachments or financial payloads |
| PRIVACY-PREVIEW | GET `/account-deletion-preview` | Verified | Areas, ownership-transfer blockers, sole-adult closure and retention periods |
| PRIVACY-STATUS | POST `/account-deletion-status` | Public + Origin/CSRF + rate limit | `{receiptToken}` → request/completion dates without identity data; secret only in request body |
| PRIVACY-DELETE | POST `/account-deletion-requests` | Verified + Recent | `{acknowledgedSharedRetention:true, acknowledgedBackupRetention:true,acknowledgedSoleOwnerClosure?,receiptToken}` → 202 deletion receipt; revoke sessions immediately |

`SessionView = {user:{id,displayName,emailVerified}, authenticatedAt, idleExpiresAt, absoluteExpiresAt, reauthenticatedUntil?}`. It contains no password, credential hash, provider secret, or CSRF token. `Profile = {id,email,username,displayName,timezone,currency:"INR",adultAttestedAt,version}`. Currency/date formatting are read-only launch preferences. A deletion request is blocked with 409 `HOUSEHOLD_OWNERSHIP_REQUIRED` only when ownership must transfer to a remaining active adult. A sole remaining adult can acknowledge household closure within the deletion request, even if historical balances remain; this creates no fictitious settlement. The pre-delete screen provides the applicable resolution and disclosures.

M04 implements all AUTH-* and PROFILE-* operations. Identity lifecycle POSTs and idempotent session revocation are explicitly exempt from command idempotency keys; CSRF and exact Origin still apply. Profile PATCH requires If-Match. Session lists use `{items,nextCursor}` with an actor-bound signed cursor and public session UUIDs. `X-User-Activity: 1` is an optional signal alongside a genuine user action; timestamps and expiry remain server-controlled. Public registration remains closed in production until launch qualification and public policies are ready. See the [identity handoff](identity.md).

## 3. Workspaces and household membership

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| WS-LIST | GET `/workspaces` | Verified | → accessible `Workspace[]` |
| WS-CREATE | POST `/workspaces` | Verified | `{kind,name,timezone}` → `Workspace`; enforce area/membership limits atomically |
| WS-GET | GET `/workspaces/{w}` | Member | → `Workspace` and ETag |
| WS-UPDATE | PATCH `/workspaces/{w}` | Owner | `{name?,timezone?}` → `Workspace`; timezone change explains future scheduling effects |
| WS-CLOSE | POST `/workspaces/{w}/closure` | Owner + Recent | `{reason,acknowledgedRetention:true}` → 202 `ClosureView`; all adult balances must be zero and no pending settlements/invitations; freezes writes, 30-day readable/exportable period, then purge |
| MEMBER-LIST | GET `/workspaces/{w}/members` | Member | → `{adults,dependents,nextCursor:null}`; at most ten active adults and ten active dependent aliases, without private contact details |
| INVITE-CREATE | POST `/workspaces/{w}/invitations` | Owner | `{email}` → `Invitation`; seven-day expiry and available membership slot required |
| INVITE-LIST | GET `/workspaces/{w}/invitations` | Owner | → `{items,nextCursor}` in UUID order, signed actor/workspace-bound cursor; invited email visible to owner only and null after contact retention expires |
| INVITE-REVOKE | DELETE `/workspaces/{w}/invitations/{id}` | Owner | → 204; revoke pending invitation |
| INVITE-RESOLVE | POST `/invitations/resolve` | Verified | `{token}` → `{householdName,inviterDisplayName,expiresAt,sharingSummary}`; read-only preview, no idempotency key required |
| INVITE-ACCEPT | POST `/invitations/acceptance` | Verified | `{token,acknowledgedSharedVisibility:true}` → `Workspace`; verified email must match invitation |
| MEMBER-REMOVE | POST `/workspaces/{w}/members/{userId}/removal` | Owner + Recent | `{reason}` → 204; membership If-Match; zero balance/no pending settlements/resolved dependent responsibility required |
| MEMBER-LEAVE | POST `/workspaces/{w}/departure` | Member | `{reason?}` → 204; same financial checks; owner transfers ownership first |
| MEMBER-STATEMENT | GET `/workspaces/{w}/my-departure-statement` | Member | → requester's historical shares/obligations and pending blockers; export offered before access ends |
| OWNER-TRANSFER | POST `/workspaces/{w}/ownership-transfer` | Owner + Recent | `{newOwnerUserId}` → `Workspace`; new owner must already be an active adult member |
| DEPENDENT-CREATE | POST `/workspaces/{w}/dependents` | Owner | `{alias,responsibleAdultParticipantId}` → `Participant` |
| DEPENDENT-UPDATE | PATCH `/workspaces/{w}/dependents/{id}` | Owner | `{alias?,responsibleAdultParticipantId?}` → `Participant`; responsibility changes affect future entries, historical obligations remain assigned |
| DEPENDENT-ARCHIVE | DELETE `/workspaces/{w}/dependents/{id}` | Owner | → 204; preserve historical allocation identity |
| HISTORY-LIST | GET `/workspaces/{w}/history` | Member | Paginated safe shared audit entries; private workspaces show only their owner's records |

`Workspace = {id,kind:PERSONAL|HOUSEHOLD|FREELANCE,name,currency,timezone,role,status,limits,version}`. `Participant = {id,kind:ADULT|DEPENDENT,displayName,responsibleAdultParticipantId?,active,version}`. `Invitation = {id,email,status,expiresAt,version}` never returns its token. `ClosureView = {workspaceId,status,readableUntil,purgeDueAt}`. Only household workspaces expose membership operations. Closing a personal/freelance workspace requires no unresolved links to active shared records and follows the same disclosure period. There is no arbitrary workspace-owner editing endpoint.

## 4. Accounts, categories, transactions, and reports

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| ACCOUNT-LIST | GET `/workspaces/{w}/accounts` | Member | `includeArchived?` → `Account[]` with current signed position and displayed owed amount |
| ACCOUNT-CREATE | POST `/workspaces/{w}/accounts` | Owner | `{name,type,openingBalance,openingDate}` → `Account`; signed opening balance allowed |
| ACCOUNT-GET | GET `/workspaces/{w}/accounts/{id}` | Member | → `Account` and ETag |
| ACCOUNT-UPDATE | PATCH `/workspaces/{w}/accounts/{id}` | Owner | `{name?,archived?}` → `Account`; type/currency cannot change after postings |
| ACCOUNT-OPENING | POST `/workspaces/{w}/accounts/{id}/opening-correction` | Owner | `{openingDate,openingBalance,reason}` + account If-Match → account and corrected opening event; date cannot move after existing actual postings |
| RECONCILE-PREVIEW | POST `/workspaces/{w}/accounts/{id}/reconciliation-preview` | Owner | `{statementDate,statementBalance}` → `{calculatedBalance,difference,accountVersion}`; no write/key |
| RECONCILE-CREATE | POST `/workspaces/{w}/accounts/{id}/reconciliations` | Owner | `{statementDate,statementBalance,reason}` + account If-Match → reconciliation and adjustment event |
| CATEGORY-LIST | GET `/workspaces/{w}/categories` | Member | `includeArchived?` → `Category[]` |
| CATEGORY-CREATE | POST `/workspaces/{w}/categories` | Owner | `{name,applicableTo:INCOME\|EXPENSE}` → `Category` |
| CATEGORY-UPDATE | PATCH `/workspaces/{w}/categories/{id}` | Owner | `{name?,archived?}` → `Category`; historical type immutable |
| TX-LIST | GET `/workspaces/{w}/transactions` | Member | Shared filters → paginated `TransactionSummary` |
| TX-GET | GET `/workspaces/{w}/transactions/{id}` | Member | → `TransactionDetail` and ETag, with authorized links and available actions |
| TX-CREATE | POST `/workspaces/{w}/transactions` | Owner | `BasicTransactionInput` → `TransactionDetail`; income/expense for personal/freelance, household income only; shared expense uses HOUSE-EXPENSE-CREATE |
| TX-UPDATE | PATCH `/workspaces/{w}/transactions/{id}` | Owner | Basic transaction fields + `reason` → corrected `TransactionDetail`; permits explicit reclassification of an unlinked cash movement; linked/specialized operations reject with 409 `SPECIALIZED_ACTION_REQUIRED` |
| TX-VOID-PREVIEW | POST `/workspaces/{w}/transactions/{id}/void-preview` | Author | No body → `{allowed,blockers,affectedReports,version}`; no write/key |
| TX-VOID | POST `/workspaces/{w}/transactions/{id}/void` | Author | `{reason}` → voided detail; rejects linked invoice/settlement/recurrence dependencies requiring explicit correction; a transfer root reverses both legs atomically; import provenance alone is not a blocker |
| TX-HISTORY | GET `/workspaces/{w}/transactions/{id}/history` | Member | → revisions with safe changes and actor labels |
| REFUND-CREATE | POST `/workspaces/{w}/transactions/{id}/refunds` | Owner/Author | `{date,amount,accountId?,notes?,reason,householdRefund?}` → linked refund; household payload uses original payers/beneficiaries and validated partial allocation |
| TRANSFER-CREATE | POST `/workspaces/{w}/transfers` | Owner | `{fromAccountId,toAccountId,date,amount,notes?}` → paired movement detail; fee is separate expense |
| TRANSFER-UPDATE | PATCH `/workspaces/{w}/transfers/{id}` | Owner | `{fromAccountId?,toAccountId?,date?,amount?,notes?,reason}` → corrected paired movement |
| OWNED-TRANSFER-CREATE | POST `/owned-area-transfers` | Verified, both private owners | `{fromWorkspaceId,fromAccountId,toWorkspaceId,toAccountId,date,amount,notes?}` → operation-group ID and both authorized event details; personal/freelance areas only |
| OWNED-TRANSFER-UPDATE | PATCH `/owned-area-transfers/{id}` | Both private owners | `{date?,amount?,notes?,reason}` → both corrected sides under operation-group If-Match; cannot change owners |
| OWNED-TRANSFER-VOID | POST `/owned-area-transfers/{id}/void` | Both private owners | `{reason}` → both sides voided atomically; group If-Match |
| OWNED-TRANSFER-GET | GET `/owned-area-transfers/{id}` | Both private owners | → group ID/version, both authorized sides and ETag |
| BUDGET-LIST | GET `/workspaces/{w}/budgets?month=YYYY-MM` | Member | → `BudgetProgress[]`; includes current spending even if budget created late |
| BUDGET-CREATE | POST `/workspaces/{w}/budgets` | Owner | `{categoryId,month,limit,alertThresholdPercent?}` → `BudgetProgress` |
| BUDGET-UPDATE | PATCH `/workspaces/{w}/budgets/{id}` | Owner | `{limit?,alertThresholdPercent?,alertsEnabled?}` → `BudgetProgress` |
| BUDGET-DELETE | DELETE `/workspaces/{w}/budgets/{id}` | Owner | → 204; no financial records removed |
| REPORT-SUMMARY | GET `/workspaces/{w}/reports/summary` | Member | Range/account filters → `SummaryReport` |
| REPORT-CATEGORIES | GET `/workspaces/{w}/reports/categories` | Member | Range/account filters → category totals and drill-down filter values |
| REPORT-TRENDS | GET `/workspaces/{w}/reports/trends` | Member | Range/account filters, `bucket=DAY\|MONTH` → chronological bucket totals, including empty periods |
| REPORT-OVERVIEW | GET `/reports/overview` | Verified | Range filters → separate authorized workspace summaries and the user's household-consumption section; no mixed-scope grand total |

`Account = {id,name,type:CASH|BANK|WALLET|CREDIT_CARD,currency,archived,position,owedAmount,asOf,version,openingDate,openingBalance,openingEventId,openingHistory,moreOpeningHistory}` (generated schema name `FinancialAccount`). Account detail includes the latest 20 `OpeningRevision={id,version,date,amount,reason?,recordedAt}` entries; lists return empty history. Earlier revisions remain retained, with complete paginated event history supplied by M07. ACCOUNT-OPENING returns `{account,openingEvent:{workspaceId,eventId,revisionId,version}}` and the account ETag. `Category = {id,name,applicableTo,archived,defaultCategory,version}`. Defaults include a protected Uncategorized category of each applicable type. Account/category arrays are bounded to 20/200 rows per area, including archived records/defaults. Archived accounts/categories remain valid for historical views but cannot receive new entries. A correction may preserve an existing archived reference; selecting a different archived reference is rejected.

`BasicTransactionInput = {type:INCOME|EXPENSE,accountId,categoryId,date,amount,title,notes?}`. Amount is positive; type determines direction. Title is required (1–200 characters), notes maximum 2,000. Date must not be future in workspace timezone. Account/category must belong to the workspace and category type must match. A historical date before account opening requires correcting the opening boundary first; it is not silently accepted.

`TransactionSummary = {id,type,status,date,title,amount,currency,category?,accountDisplay?,source,version}`. `TransactionDetail` adds `workspaceId,notes,postings,reportEffects,createdAt,updatedAt,createdByDisplay,linkedResources,availableActions`; specialized details contain shared split, transfer, or receipt fields only when authorized. `availableActions` helps presentation, but the server always rechecks policy. Private funding details are retrieved separately.

`BudgetProgress = {id,categoryId,categoryName,categoryArchived,month,limit,spent,remaining,percentUsed,state:BELOW|REACHED|EXCEEDED,alertsEnabled,alertThresholdPercent,version}`. Zero limit is allowed: spending zero gives REACHED and no division; positive spending gives EXCEEDED with `percentUsed:null`. Refunds can make net category spending negative; show that value and remaining above the original limit rather than hiding it. Alerts only occur on upward crossings and are deduplicated per budget/month/threshold.

`SummaryReport = {scope,income,cashOutflow,consumption,reimbursementRecovery,capitalPurchases,taxPayments,periodSurplus,accountPositions,expected,outstanding,generatedAt}`. Each quantity has a definition and drill-down filters. Period surplus is income minus consumption and separately disclosed exclusions; it is not the account balance or net worth. Household and freelance reports return additional named sections rather than misleadingly combining obligations, cash, and consumption.

## 5. Household financial operations

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| HOUSE-SPLIT-PREVIEW | POST `/workspaces/{w}/household/split-preview` | Member | `SharedExpenseInput` → exact payer/share/obligation allocation; no write/key |
| HOUSE-EXPENSE-CREATE | POST `/workspaces/{w}/household/expenses` | Member | `SharedExpenseInput` → shared `TransactionDetail` |
| HOUSE-EXPENSE-UPDATE | PATCH `/workspaces/{w}/household/expenses/{id}` | Author | Complete replacement split plus `reason` → corrected shared detail; notify affected members |
| HOUSE-BALANCES | GET `/workspaces/{w}/household/balances` | Member | → participant balances, proposed/disputed settlement totals, settlement suggestions, generatedAt |
| HOUSE-FUNDING-GET | GET `/workspaces/{w}/household/events/{id}/my-funding` | Member | → only requester's private bridge; no bridge existence information for others |
| HOUSE-FUNDING-LINK | POST `/workspaces/{w}/household/events/{id}/my-funding` | Member | `{payerRowId?,privateWorkspaceId,existingEventId? ,newPayment?}` → own `FundingLink`; existing/new mutually exclusive |
| HOUSE-FUNDING-UNLINK | DELETE `/workspaces/{w}/household/events/{id}/my-funding/{linkId}` | Link owner | → 204; preserve cash and its non-consumption funding classification; any later reclassification is an explicit TX-UPDATE |
| HOUSE-CONTRIBUTION | POST `/workspaces/{w}/household/contributions` | Member | `{participantId,sharedAccountId,date,amount,notes?}` → contribution event; member records self only, owner may record another adult with audit/notice; no receivable |
| HOUSE-ALLOWANCE | POST `/workspaces/{w}/household/allowances` | Owner | `{fromAccountId,dependentId,date,amount,toTrackedAccountId?,categoryId?,notes?}` → transfer if tracked destination, otherwise one consumption event with dependent share |
| SETTLEMENT-LIST | GET `/workspaces/{w}/household/settlements` | Member | `status?` → paginated `Settlement` |
| SETTLEMENT-GET | GET `/workspaces/{w}/household/settlements/{id}` | Member | → `Settlement` and ETag |
| SETTLEMENT-CREATE | POST `/workspaces/{w}/household/settlements` | Party | `{fromParticipantId,toParticipantId,date,amount,note?}` → PROPOSED settlement; caller must be one party |
| SETTLEMENT-CONFIRM | POST `/workspaces/{w}/household/settlements/{id}/confirmation` | Other party | No body → CONFIRMED settlement and obligation effects |
| SETTLEMENT-DISPUTE | POST `/workspaces/{w}/household/settlements/{id}/dispute` | Other party | `{reason}` → DISPUTED; no financial effect |
| SETTLEMENT-CANCEL | POST `/workspaces/{w}/household/settlements/{id}/cancellation` | Proposer | `{reason}` → CANCELLED when proposed/disputed; confirmed entries require reversal |
| SETTLEMENT-REVERSE | POST `/workspaces/{w}/household/settlements/{id}/reversal-requests` | Party | `{reason}` → proposed reversal with own ID/ETag; no immediate balance change |
| SETTLEMENT-REVERSE-DECIDE | POST `/workspaces/{w}/household/settlement-reversals/{id}/decision` | Other party | `{decision:CONFIRM\|DISPUTE,reason?}` → reversal status; confirmation atomically reverses original obligation effect |

`SharedExpenseInput = {date,amount,title,notes?,categoryId,payers:[{participantId?,sharedAccountId?,amount}],split:{method:EQUAL|EXACT|PERCENTAGE,shares:[{participantId,amount?,percent?}]}}`. Exactly one participant/shared-account reference per payer. Equal mode requires participant IDs only; exact requires amounts; percentage requires positive percentages totaling 100. Payer total and beneficiary total must each equal the purchase amount. Server returns the integer-paise rounding assignment. Members may record other participants' shared contributions as declared facts with notification; this never debits their private account.

`householdRefund = {payerReturns:[{originalPayerRowId,amount}],shareReductions:[{participantId,amount}]}`. Each list totals refund amount and cannot exceed the remaining corresponding original contribution/share after previous refunds. Joint-account refunds return money to the original shared account. Recompute residual obligations using the original expense allocation policy and append only the delta. The refund uses its own date; the original date/report is not rewritten.

`Settlement = {id,fromParticipant,toParticipant,date,amount,status,proposedBy,confirmedBy?,note?,reason?,reversalStatus?,version}`. Reversal requests are versioned resources with `id,settlementId,requestedBy,status,reason`. Suggested settlements are advisory, not stored debts or automatic bank transfers. Private payment linkage is optional after confirmation and separately authorized.

`FundingLink = {id,householdEventId,privateWorkspaceId,privateEventId,privateAccountDisplay,amount,version}` is visible only to its owner. `newPayment = {accountId,date,amount,title?}` creates the private cash movement; existing event linkage reclassifies the existing movement atomically, without adding another debit. A link cannot claim more than that person's recorded payment. A private settlement receipt may use a credit direction inferred from the authenticated party, never a client-supplied sign.

## 6. Freelance operations

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| CLIENT-LIST | GET `/workspaces/{w}/clients` | Owner | `q?,includeArchived?` → paginated `Client` |
| CLIENT-CREATE | POST `/workspaces/{w}/clients` | Owner | `{name,email?,notes?}` → `Client` |
| CLIENT-UPDATE | PATCH `/workspaces/{w}/clients/{id}` | Owner | `{name?,email?,notes?,archived?}` → `Client` |
| INVOICE-LIST | GET `/workspaces/{w}/invoices` | Owner | `clientId?,status?,from?,to?,overdue?` → paginated `Invoice` |
| INVOICE-CREATE | POST `/workspaces/{w}/invoices` | Owner | `{clientId,reference,issuedDate,dueDate,total,notes?,draft?}` → `Invoice`; tracks an existing invoice, does not email one |
| INVOICE-GET | GET `/workspaces/{w}/invoices/{id}` | Owner | → invoice with adjustments/allocations and ETag |
| INVOICE-UPDATE | PATCH `/workspaces/{w}/invoices/{id}` | Owner | `{reference?,dueDate?,notes?,draft?,reason}` → invoice; original total changes require an adjustment after opening |
| INVOICE-ADJUST | POST `/workspaces/{w}/invoices/{id}/adjustments` | Owner | `{date,amount,reason}` signed adjustment → invoice; cannot reduce effective total below allocations |
| INVOICE-VOID | POST `/workspaces/{w}/invoices/{id}/void` | Owner | `{reason}` → VOIDED; allocations must first be corrected explicitly |
| RECEIPT-CREATE | POST `/workspaces/{w}/receipts` | Owner | `ReceiptInput` → receipt event with allocations; may allocate existing imported receipt |
| RECEIPT-ALLOCATE | POST `/workspaces/{w}/receipts/{eventId}/allocations` | Owner | `{invoiceAllocations,reimbursementAllocations,reason?}` → full replacement allocation set; ETag of receipt required; preserve cash |
| BUSINESS-CLASSIFY | PATCH `/workspaces/{w}/transactions/{id}/business-classification` | Owner | `{nature,businessUsePercent,taxReview,clientId?,reason?}` → updated classification and report effects |
| CLAIM-LIST | GET `/workspaces/{w}/reimbursement-claims` | Owner | `clientId?,status?` → paginated claim with cost/recovery/outstanding |
| CLAIM-CREATE | POST `/workspaces/{w}/reimbursement-claims` | Owner | `{clientId,costEventId,expectedAmount,notes?}` → claim |
| CLAIM-UPDATE | PATCH `/workspaces/{w}/reimbursement-claims/{id}` | Owner | `{expectedAmount?,notes?,waived?,reason}` → claim; cannot reduce below recovered amount |
| EQUIPMENT-LIST | GET `/workspaces/{w}/equipment` | Owner | `includeDisposed?` → paginated equipment records |
| EQUIPMENT-CREATE | POST `/workspaces/{w}/equipment` | Owner | `{purchaseEventId,description,acquisitionDate,businessUsePercent}` → equipment record; no second cash effect |
| EQUIPMENT-UPDATE | PATCH `/workspaces/{w}/equipment/{id}` | Owner | `{description?,businessUsePercent?,disposedDate?,reason?}` → equipment record; disposal proceeds recorded separately |
| TAX-GET | GET `/workspaces/{w}/tax-plans/{year}` | Owner | `year=2026` means Apr 2026–Mar 2027 → `TaxPlan`; missing saved estimate still returns computed withholding/payment totals |
| TAX-SAVE | PUT `/workspaces/{w}/tax-plans/{year}` | Owner | `{estimatedLiability,notes?}` → `TaxPlan`; `If-None-Match:*` for create, If-Match for update |
| TAX-PAYMENT | POST `/workspaces/{w}/tax-plans/{year}/payments` | Owner | `{existingEventId?,newPayment?,reference?}` → linked payment, no duplicated cash; choose exactly one source |
| TAX-PAYMENT-UNLINK | POST `/workspaces/{w}/tax-plans/{year}/payments/{id}/unlink` | Owner | `{reason}` → detached payment, retaining actual cash and TAX classification; explicit later TX-UPDATE can correct/reclassify it |
| TAX-PLAN-DATE | POST `/workspaces/{w}/tax-plans/{year}/planned-payments` | Owner | `{dueDate,amount,notes?}` → planned item; never actual money |
| TAX-PLAN-UPDATE | PATCH `/workspaces/{w}/tax-plans/{year}/planned-payments/{id}` | Owner | `{dueDate?,amount?,notes?,completedPaymentId?}` → planned item |
| TAX-PLAN-DELETE | DELETE `/workspaces/{w}/tax-plans/{year}/planned-payments/{id}` | Owner | → 204; actual payment remains |
| FREELANCE-REPORT | GET `/workspaces/{w}/reports/freelance` | Owner | Range/client filters → cash receipts, withholding, outstanding invoices, costs, recoveries, equipment, tax totals separately |

`Client = {id,name,email?,notes?,archived,version}`. `Invoice = {id,clientId,reference,issuedDate,dueDate,total,adjustmentTotal,cashAllocated,withholdingAllocated,outstanding,status,overdue,notes?,version}`. Overdue is derived from due date and nonzero outstanding, not a mutually exclusive stored status. An invoice's effective total must be positive, due date on/after issued date, and reference unique per client/workspace. A draft may be opened, but an opened/allocated invoice cannot be silently returned to draft; use explained adjustments/voiding. No PDF invoicing, GST calculation, or email sending is implied.

`ReceiptInput = {existingEventId?,newReceipt?,invoiceAllocations:[{invoiceId,cashAmount,withholdingAmount,withholdingDate,reference?}],reimbursementAllocations:[{claimId,cashAmount}]}`. `newReceipt = {accountId,date,cashAmount,title,notes?}`. Exactly one existing/new cash source is required except a withholding-only allocation, where neither is allowed, the total withholding is positive, and a zero-cash receipt event is created without an account posting. A withholding date is required only when its amount is positive. Sum of all cash allocations must not exceed received cash; the remainder is an unallocated advance. No rupee can be assigned to both an invoice and a reimbursement claim. Paid status derives from cash plus recorded withholding, not cash alone. Corrections to withholding retain history and refresh the affected tax year.

Classification `nature = OPERATING|REIMBURSABLE|EQUIPMENT|PERSONAL|TAX`, `businessUsePercent` is between 0 and 100, and `taxReview = POTENTIAL|NOT_DEDUCTIBLE|NEEDS_REVIEW`. This is user classification, not a tax eligibility decision. `TaxPlan` includes `yearStart,yearEnd,estimatedLiability,recordedWithholding,recordedTaxPayments,remainingPlanningAmount,plannedPayments,assumptions,version?`; negative remaining amount is shown as excess, never as a promised refund. A plan can hold payments/reminders before an estimate is entered: estimate and remaining amount are null until TAX-SAVE, not falsely zero. A new tax payment uses `{accountId,date,amount,title?,notes?}` and is classified TAX. Tax payment unlink changes the worksheet link only, allowing later cash correction without hiding the original movement.

## 7. Recurring items and notifications

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| RULE-LIST | GET `/workspaces/{w}/recurring-rules` | Member | → paginated rules |
| RULE-CREATE | POST `/workspaces/{w}/recurring-rules` | Owner | `RecurringInput` → rule; household templates support shared expense input |
| RULE-GET | GET `/workspaces/{w}/recurring-rules/{id}` | Member | → rule and ETag |
| RULE-UPDATE | PATCH `/workspaces/{w}/recurring-rules/{id}` | Owner | `RecurringInput` subset + `{reason?}` → future schedule version; posted occurrences unchanged |
| RULE-STATE | POST `/workspaces/{w}/recurring-rules/{id}/state` | Owner | `{state:ACTIVE\|PAUSED\|STOPPED,missedDatesPolicy?:KEEP_EXPECTED\|SKIP}` → rule; resuming requires explicit missed-date policy |
| OCCURRENCE-LIST | GET `/workspaces/{w}/occurrences` | Member | `from,to,status?,ruleId?,cursor?,limit?` → paginated occurrence views with expected/overdue/posted/skipped states |
| OCCURRENCE-POST | POST `/workspaces/{w}/occurrences/{id}/posting` | Owner | `{existingEventId?,actualInput?}` → occurrence and event; exactly one source, appropriate event schema |
| OCCURRENCE-SKIP | POST `/workspaces/{w}/occurrences/{id}/skip` | Owner | `{reason?}` → skipped occurrence |
| OCCURRENCE-RESET | POST `/workspaces/{w}/occurrences/{id}/outcome-reset` | Owner | `{reason}` → EXPECTED occurrence; detach actual event without deleting cash, or unskip; another explicit ledger command corrects/voids the detached event |
| NOTICE-LIST | GET `/notifications` | Verified | `unreadOnly?` → paginated authorized notices; revoked workspace notices suppressed |
| NOTICE-READ | POST `/notifications/{id}/read` | Verified | No body → read notice; owned notice only |
| PREF-GET | GET `/notification-preferences` | Verified | → preference resource and ETag |
| PREF-UPDATE | PATCH `/notification-preferences` | Verified | `{inAppOptional?,emailDigest?,digestLocalTime?,timezone?}` → preferences; essential security messages remain enabled |

M17's first increment implements PREF-GET and PREF-UPDATE only. See the [notification guide](notifications.md) for persisted defaults, strict local-time/timezone validation, ETag concurrency and security-message independence. NOTICE-* and SUPPORT-CREATE remain planned; saving preferences does not yet send a digest.

`RecurringInput = {name,templateKind:BASIC|HOUSEHOLD,template,frequency:DAILY|WEEKLY|MONTHLY|YEARLY,interval,startDate,endDate?,dayOfMonth?,timezone}`. Interval is 1–12; end date cannot precede start. Monthly day 29–31 clamps to the month's last day and returns to the selected day in a longer month. Annual leap-day schedules clamp to Feb 28 in non-leap years. Templates contain expected amounts, not automatically posted cash. Rule/occurrence DTOs include IDs, status, version, and next date; occurrences identify their applied rule version.

M10 implementation: [recurring handoff](recurring.md). BASIC templates are `{type:INCOME|EXPENSE,accountId,categoryId,amount,title,notes?}` and `actualInput` uses the manual transaction input. M11 supplies HOUSEHOLD templates `{amount,title,notes?,categoryId,payers,split}` and actual `SharedExpenseInput`; unavailable adapters return `TEMPLATE_NOT_AVAILABLE`. Amount is a positive decimal string. Actual type/category must match the applied template, while actual date/amount/account may differ. Linking requires a posted event in the same area with no conflicting reference and no other occurrence link.

Rule lists accept `state?,cursor?,limit?`; occurrence lists add `ruleId?` and include each applied timezone/template/version and current rule state. Default page size is 50, maximum 100. Occurrence ranges are at most 366 inclusive dates. The response exposes `generationPending,horizonDays`; rule views include `scheduleVersion,generatedThrough,generationPending,nextDate`. Limits: 100 plans per area (including stopped), at most 366 days initial backfill, 90-day future materialization, 100-date background checkpoints. IANA timezones are required. `OVERDUE` is derived, never an actual payment.

Future edits start after the later of today in the old and new timezone and preserve past/today and all posted/skipped history. Paused plans cannot post/link; resuming requires an explicit policy for dates strictly between the pause and resume days. Stopped plans cannot resume. All outcome/state commands require both an idempotency key and the rule/occurrence ETag; PATCH requires its rule ETag. Reset preserves cash and immutable history. Expected report sources add `complete` and `coverageNote`, identifying pending/backlog or beyond-horizon totals; actual metrics remain separate.

## 8. Imports and exports

| Operation ID | Method and path | Permission | Request → result |
| --- | --- | --- | --- |
| IMPORT-CREATE | POST `/workspaces/{w}/imports` | Owner | Multipart `file`, `accountId`, optional `delimiter` → 202 `ImportView`; validate size/type and store temporarily |
| IMPORT-LIST | GET `/workspaces/{w}/imports` | Owner | → paginated status summaries without raw rows |
| IMPORT-GET | GET `/workspaces/{w}/imports/{id}` | Owner | → `ImportView` and ETag |
| IMPORT-MAPPING | PUT `/workspaces/{w}/imports/{id}/mapping` | Owner | `{columns:CsvMapping,incomeCategoryId?,expenseCategoryId?}` → 202 VALIDATING; version required, regenerate preview |
| IMPORT-ROWS | GET `/workspaces/{w}/imports/{id}/rows` | Owner | `status?,cursor,limit` → paginated normalized preview, field errors and duplicate candidates |
| IMPORT-DECISIONS | PATCH `/workspaces/{w}/imports/{id}/decisions` | Owner | `{rows:[{rowNumber,decision:IMPORT\|SKIP\|LINK,existingEventId?,existingVersion?,overrides?,clearTransfer?,clearHousehold?}]}` max100 rows/request → import progress/ETag |
| IMPORT-COMMIT | POST `/workspaces/{w}/imports/{id}/commit` | Owner | `{acknowledgedCounts:{import,skip,link}}` → 202 status; require all invalid/ambiguous rows resolved or skipped |
| IMPORT-CANCEL | POST `/workspaces/{w}/imports/{id}/cancellation` | Owner | No body → status; precommit cancel immediate, during commit stop after in-flight row completes |
| IMPORT-UNDO-PREVIEW | POST `/workspaces/{w}/imports/{id}/undo-preview` | Owner | No body; `cursor?,limit?` (50 default, 100 maximum) → eligible/blocked IDs, version and nextCursor; no write/key |
| IMPORT-UNDO | POST `/workspaces/{w}/imports/{id}/undo` | Owner | `{eventIds,reason}` (max 100 IDs) → 202 undo job; recheck each event's eligibility |
| EXPORT-CREATE | POST `/workspaces/{w}/exports` | Member | `{kind:TRANSACTIONS\|HOUSEHOLD\|FREELANCE,filters}` → 202 `ExportView` |
| EXPORT-ACCOUNT | POST `/account-exports` | Verified + Recent | `{acknowledgedSharedScope:true}` → 202 account export manifest; separate authorized CSV files packaged in ZIP |
| EXPORT-GET | GET `/exports/{id}` | Requester | → `ExportView` |
| EXPORT-DOWNLOAD | GET `/exports/{id}/download` | Requester | Authorized streamed CSV/ZIP; 409 if not ready, 410 if expired; no public storage URL |

`ImportView = {id,workspaceId,accountId,status,totalRows,validRows,needsReviewRows,skippedRows,linkedRows,importedRows,failedRows,processedRows,cancelledRows,toImport,toSkip,toLink,expiresAt,previewExpired,duplicateFile,headers,delimiter,mapping,errors,version}`. Completed history keeps only result counts/minimal receipts after raw/normalized preview expiry. Only one committing import per workspace and one uploaded/validating import per user may run. All imports are owner-only at launch; a household owner must enrich outgoing shared costs with payer/share information before commit. Imports do not silently invent participant allocations.

`CsvMapping = {headerRow:true,delimiter:COMMA|SEMICOLON|TAB,dateColumn,dateFormat:YYYY_MM_DD|DD_MM_YYYY|MM_DD_YYYY,descriptionColumn,amountMode:SIGNED|DIRECTION|DEBIT_CREDIT,amountColumn?,directionColumn?,debitColumn?,creditColumn?,categoryColumn?,referenceColumn?,currencyColumn?,decimalSeparator:DOT|COMMA,directionValues?}`. Column selectors are zero-based indexes validated against the uploaded header before queueing validation. The delimiter must equal the upload choice; changing it returns 400 `CSV_DELIMITER_CHANGED` and leaves the existing draft unchanged. Date-format labels map to explicit documented separators in the import UI; no automatic ambiguous date guessing. CSV template uses ISO dates, decimal dot, and separate `type`/positive `amount`. A signed amount maps positive to income and negative to expense; debit/credit mapping labels the perspective of the selected account and is confirmed in preview. Zero movement is rejected. Credit-card source files require explicit sign preview because issuer debit/credit wording can differ.

`overrides` may supply date, type, categoryId, title, amount, a transfer target, or a complete household split. Overrides pass the same schemas as manual commands. LINK explicitly associates an already recorded event with the row and creates no money. A file digest match produces a warning, not silent discard. Possible transfers and credit-card repayments require explicit review; otherwise two imported sides can be miscounted as spending/income. A transfer import creates both sides once and links the matching second row/event. Specialized invoice allocations occur after commit through RECEIPT-ALLOCATE.

M16 implements `ExportView = {id,kind,status:QUEUED|RUNNING|READY|FAILED|EXPIRED,scopes,requestedAt,snapshotAt?,expiresAt,byteCount?,errorCode?}`. Each scope contains `workspaceId`, `kind`, `name` and `membershipVersion`; nullable properties are explicit in the generated schema. Readiness is derived from status, expiry and current authorization. CSVs include currency, event IDs, status, source, filters/timezone and the in-app reading guide; account ZIPs contain a per-file dictionary and scope manifest. Household datasets omit private funding references. Account exports include the requester's own authorized private bridges in a separate account folder. See the [M16 guide](exports.md) for complete schema meanings, limits, lifecycle and authorization rules. Safe CSV encoding prevents spreadsheet formula execution from text values while preserving typed numeric amounts.

## 9. Errors and examples

Errors follow [RFC 9457 Problem Details](https://www.rfc-editor.org/rfc/rfc9457). `detail` is safe user guidance, never an SQL message, stack trace, token, or raw financial payload. Field errors use stable field paths and codes. Authentication enumeration responses intentionally omit account-existence detail.

```json
{
  "type": "urn:pft:problem:validation",
  "title": "Some entries need attention",
  "status": 422,
  "code": "VALIDATION_FAILED",
  "detail": "Payer contributions must equal the expense amount.",
  "instance": "/api/v1/workspaces/00000000-0000-4000-8000-000000000001/household/expenses",
  "requestId": "00000000-0000-4000-8000-000000000002",
  "errors": [{"field": "payers", "code": "SUM_MISMATCH", "message": "Review the contribution amounts."}]
}
```

| Status | Codes and client behavior |
| --- | --- |
| 400 | `MALFORMED_REQUEST`, `INVALID_CURSOR`; fix request, do not retry unchanged |
| 401 | `AUTHENTICATION_REQUIRED`, `SESSION_EXPIRED`; clear private cache and return to sign-in |
| 403 | `EMAIL_NOT_VERIFIED`, `ACTION_FORBIDDEN`, `CSRF_INVALID`, `REAUTHENTICATION_REQUIRED`; show appropriate verification/refresh/reauth flow |
| 404 | `RESOURCE_NOT_FOUND`; also used for inaccessible resource IDs |
| 409 | `DUPLICATE_RESOURCE`, `LINKED_RECORD_CONFLICT`, `LIMIT_REACHED`, `IMPORT_NOT_READY`, `IDEMPOTENCY_KEY_REUSED`, `INSUFFICIENT_OUTSTANDING`, `HOUSEHOLD_OWNERSHIP_REQUIRED`; explain resolution |
| 410 | `RESOURCE_EXPIRED`; temporary files/tokens or authorized deleted command result are no longer available |
| 412 / 428 | `VERSION_CONFLICT` / `PRECONDITION_REQUIRED`; refetch and require explicit review, never silently overwrite |
| 413 / 415 | `UPLOAD_TOO_LARGE` / `UNSUPPORTED_FILE_TYPE`; explain 5 MiB UTF-8 CSV limit |
| 422 | `VALIDATION_FAILED`, `INVALID_SPLIT`, `UNSUPPORTED_CURRENCY`, `TOKEN_INVALID`; field guidance; invalid/expired/consumed recovery tokens share a safe message |
| 429 | `RATE_LIMITED`; include `Retry-After`, retain unsent form in memory |
| 500 / 503 | `INTERNAL_ERROR` / `SERVICE_UNAVAILABLE`; request ID, no sensitive detail; retry writes only with original command key |

Example basic expense body:

```json
{"type":"EXPENSE","accountId":"00000000-0000-4000-8000-000000000010","categoryId":"00000000-0000-4000-8000-000000000011","date":"2026-10-30","amount":"875.25","title":"Groceries"}
```

For an invoice of `10000.00`, a receipt of `9000.00` and recorded withholding of `1000.00` yields outstanding `0.00`, cash `9000.00`, withholding `1000.00`. Replaying the same receipt command creates no additional cash or allocation. For an unreceived invoice, all cash totals remain unchanged.

Every endpoint above must appear in the generated OpenAPI contract with operationId, security requirements, parameters, enums, examples, success/error responses, and nullability. Endpoint additions must update frontend triggers, access tests, and traceability. There is no undocumented admin financial-data endpoint.

## M07 implemented clarifications

The [M07 handoff](transactions.md) and generated OpenAPI define the shipped local transaction shapes. Transaction details use schema name `FinancialTransaction`, include separate postings/reportEffects, same-area linkedResources, availableActions, blockers, refundableAmount and a private transfer group ID where applicable. Same-area transfer creation/correction returns that detail. Owned-area transfers return `{id,version,status,from,to}` with both details. History returns `{items,nextCursor}` and includes historical kind. Transaction lists additionally return the effective `from` and `to` dates.

Refunds are new linked resources: their command key plus locked remaining-amount validation provide concurrency protection without changing the original expense ETag. Active refunds must be voided before correcting or voiding their purchase. An archived original category is retained for refunds. Normal capacity is 10,000 active events; refunds have 1,000 additional closure slots. Participant/client filters fail explicitly until their feature modules implement them. PATCH notes distinguish omission (retain) and null (clear). Reconciliation accepts a signed statement balance, returns a signed exact difference and requires the preview account version on commit. A zero difference records the reconciliation without a financial adjustment.

## M08 implemented report contract

The four REPORT operations now have generated DTOs in `contracts/openapi.json`. See [the reporting handoff](reports.md) for exact formulas, V8 projections and extension rules. Summary adds cashInflow, netCashChange, starting/closing positions, opening/adjustment/transfer metrics and explicit availability. Dates default to the area month (overview: common UTC month); ranges include both endpoints and are bounded to 366 days. Metrics carry exact decimal strings, definitions and scoped drill-downs. TX-LIST accepts `reportMeasure` and returns signed `reportContribution`; cursors bind the measure. Expected/outstanding/household-share sections expose availability and never enter actual cash. Categories/trends/overview do not fetch every transaction into the browser.

## M09 implemented budget contract

All four BUDGET operations are generated in `contracts/openapi.json`. See [the budget handoff](budgets.md) for exact progress/threshold rules, deletion semantics and M17 event delivery obligations. Money and non-null percentUsed are decimal strings; all zero limits have null percentage. Category names/archive flags are current metadata, not identity. The configuration version changes only on owner edits/removal, not on new spending. POST is idempotent; PATCH/DELETE require If-Match. Reads require current membership and a strict YYYY-MM month. Removal retains a tombstone and crossing payloads without touching transactions. V9 uses `monthly_budgets` to avoid conflating the target model with the isolated legacy `budgets` table.

## M11 implemented contract details

Nine HOUSE operations are delivered; see [household handoff](household.md). Correction preview accepts optional `eventId` and requires author/current-owner access; PATCH replaces the complete allocation and requires reason/If-Match. Existing TX refund/void operations delegate shared kinds, so no duplicate endpoints are introduced. Detail/history include nullable `shared`; private funding appears only in the authenticated caller's my-funding response. Current refund tally maps in purchase allocations are current values, not historical snapshots.

Shared corrections/voids consistently detach private links while preserving cash/classification. Active refunds prevent purchase correction/void; refund voids run in reverse creation order. Contribution and tracked-allowance replacement is explicit void plus create. Integer schedule inputs use actual integer JSON, including when creating HOUSEHOLD recurring plans.

## M12 implemented contract

The API exports 95 operations. All eight settlement operations and the history, own-statement, departure and removal endpoints are implemented. The latest reversal has its own version. Pass that version on a reversal decision and the membership version when ending access. The [settlement guide](settlements.md) maps each operation to its actor, version and financial effect.

## M13 implemented contract

Frontend 0.13.0 adds owner-only client, invoice and receipt screens. The running API exposes all eleven planned M13 operations. Two additional reads support navigating advances and old allocations. `GET /workspaces/{w}/receipts` pages receipt positions and `GET /workspaces/{w}/receipts/{eventId}` returns the current position plus paged allocation history. For replacement, use the ETag from that detail response. Supply an idempotency key for receipt creation and replacement. See the [freelance handoff](freelance-receivables.md) and the [exported contract](../contracts/openapi.json).
