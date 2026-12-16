# Ledger, accounts and categories (M06)

Implementation and local verification complete, 3 November 2026; IN_REVIEW pending hosted CI. See [module status](module-status.md) and [M06 evidence](m06-verification.md). This module adds eight account/category operations. Transaction entry, reconciliation, refunds and reports remain M07/M08 work.

## User behavior and limits

Each area can hold cash, bank, wallet and credit-card accounts. Owners create, rename, archive and restore accounts and categories; household members can read shared accounts and opening history. Neither role grants access to another adult's private area. The frontend always identifies the selected finance area and explains shared visibility.

Account names are trimmed and unique after locale-independent lowercase normalization, including archived names. Category names are unique within their income/expense type. Each area receives one protected Uncategorized category for each type. These defaults cannot be renamed or archived. Custom categories can be renamed/archived/restored without rewriting historical references. The account type, currency and category type cannot be changed through update DTOs.

Limits are 20 accounts and 200 categories per area, **including archived rows**; categories include the two defaults. The category bound is an implementation safeguard for the array API and is displayed in the UI. Archiving preserves history and does not free these slots. The active financial-event cap is 10,000 per area, including opening events. A financial void frees one active event slot; revisions do not consume another slot. Financial history remains stored with its parent.

An opening balance may be zero or signed, up to absolute 999999999.99. Card debt is negative; `owedAmount=max(0,-position)` for cards, while positive card position is credit. Other account types return owedAmount zero. Opening balances never create income or consumption effects. Future actual dates are rejected using the workspace timezone. Dates are strict calendar strings, not UTC-midnight instants.

Opening corrections require a reason, idempotency key and current account ETag. They append a revision and an exact reversal, preserving the original effective date on the reversal. The new opening date cannot be after any recorded non-opening activity, including historical corrected/voided activity. Correct the opening boundary first when adding earlier history. An opening event cannot be voided; correct its amount to zero instead.

Account detail shows the latest 20 opening revisions, newest first, with effective date, recorded time and reason. `moreOpeningHistory` explicitly signals older retained revisions. M07's history API must provide bounded access to complete event history. Lists omit revision detail. Archive controls explain that new entries cannot use archived references; a correction may retain the same archived account/category already used by its immediately preceding revision.

## Schema and invariants

[Flyway V6](../finance-tracker-springboot/src/main/resources/db/migration/V6__ledger.sql) creates accounts, categories, financial_events, event_revisions, account_postings, report_effects, event_links, usage_counters and capacity_reservations. Existing areas receive defaults/counters during migration; a workspace insert trigger supplies them atomically for new areas. No legacy finance rows are converted. Legacy fixture tables and mappings remain M20's responsibility.

Composite `(workspace_id,id)` ownership keys and foreign keys scope accounts, categories, events, revisions and reversals. `current_revision_id` uses an event-scoped deferred foreign key. Amounts are numeric(19,2). The account-position index covers workspace/account/effective date; event, revision, effect and reference indexes support later query modules.

Postings, report effects and revision content reject UPDATE and DELETE at the database level. A reversal points to one original row, has exactly its negative amount and original effective date, and cannot reverse a reversal or another event/account/classification. Reversal references are unique. M18 must add an explicitly privileged purge path; normal application writes must not disable history triggers. TRUNCATE in isolated fixtures is not a production retention mechanism.

Position on date D is the database sum of every posting at or before D. Corrected amounts are never computed by summing revision headers. A correction reverses only the previous revision's non-reversal rows and appends its replacement. A void appends a revision and reversals without new economic effects. Successive corrections therefore neither double-reverse old rows nor leave earlier effects active.

## Internal application contracts

Call the [LedgerWriter](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/application/LedgerWriter.java), [LedgerRead](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/application/LedgerRead.java) and [LedgerCapacity](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/application/LedgerCapacity.java) interfaces; do not depend on JdbcLedger or write posting tables from another feature.

The caller owns the business transaction and, for public POST commands, M02's receipt boundary. Let exceptions propagate so the complete transaction rolls back. Ledger calls require a transaction and reauthorize through M05. Current monetary commands require an owner. Later member-authored household commands need explicit policy/shape extensions, never an authorization bypass. Read position requires current membership.

| Interface | Contract |
| --- | --- |
| `post(commandId,source,drafts,reservationId)` | Creates one event or a paired private-area transfer group; appends revision, postings/effects, audit and outbox; increments capacity and account versions |
| `correct(changes,reason)` | Requires current event versions and the complete operation group; same event kind/workspace; appends exact reversals and new effects atomically |
| `voidGroup(changes,reason)` | Requires current versions and the complete group; rejects openings/already voided events; releases active capacity and invalidates account versions |
| `position(workspace,account,asOf)` | Reauthorizes the area/account, then sums signed effective postings exactly, including corrections/reversals |
| `reserve(workspace,reservation,count,expiry)` | Reserves 1–2,000 event slots for at most 24 hours; durable import UUID is the intended future key; same key/parameters replay safely |
| `release(workspace,reservation)` | Idempotently removes that area's reservation; M15 must call on cancellation/completion |

Reserve and consume use the same locked workspace/counter boundary as manual creation. Expired reservations stop consuming quota even before metadata cleanup. Consuming a reservation atomically increments active events and its consumed count; failed writes roll both back. M15 owns import records, expiry cleanup and reservation lifecycle orchestration. No import endpoint is exposed by M06.

Locks follow identity/session, sorted workspace UUIDs, then account/event resources; one workspace lock serializes monetary writes within an area. Multi-area commands authorize all areas in sorted order before posting either side. Only the same actor's private personal/freelance areas qualify. Each side has an event with an opaque shared operation_group_id. Correction/void requires exactly the whole group, and the group ID never grants read permission. Database deadlocks remain subject to M02's bounded command retry policy.

The M06 internal kind subset is OPENING, INCOME, EXPENSE, TRANSFER, TRANSFER_LEG and ADJUSTMENT. Income is one positive posting plus one income effect; expense is one negative posting plus one consumption effect; transfer has two equal/opposite account postings and no report effect. A private-area transfer requires two opposite legs with identical amount/date. Opening/adjustment has one signed posting and no ordinary report effect. Future refund, household, receipt, withholding and tax policies must extend the typed rules and tests in their owning modules. Public create DTOs never accept an arbitrary event kind.

Financial revisions retain actor, title, notes, reason, recorded instant and effective date with the parent; operational audit/outbox contain only safe actions and UUID references. Monetary changes update account versions, including accounts removed from a replacement revision, so a previously loaded opening/reconciliation draft becomes stale. Version increments are monotonic and may exceed one per group.

## HTTP and frontend

Implemented operations: ACCOUNT-LIST, ACCOUNT-CREATE, ACCOUNT-GET, ACCOUNT-UPDATE, ACCOUNT-OPENING, CATEGORY-LIST, CATEGORY-CREATE and CATEGORY-UPDATE. The implemented contract totals 41 v1 operations. Account/category lists are bounded arrays with optional includeArchived. The generated account schema is named FinancialAccount to distinguish it from the login account.

POST commands require UUID Idempotency-Key. The exact body/method/path/If-Match fingerprint is retained in the M02 receipt; a changed request with the same key conflicts. Authorization is repeated on replay and resource reads. PATCH and opening corrections require strong ETags; missing/stale versions return 428/412. Opening correction returns `{account,openingEvent:{workspaceId,eventId,revisionId,version}}` plus the account ETag. Unknown DTO fields and numeric JSON money are rejected. Account-list positions are fetched in one scoped aggregate query rather than a query per account.

Routes are `/w/:workspaceId/accounts`, `/w/:workspaceId/accounts/:id` and `/w/:workspaceId/categories`. Area access is checked before protected queries; a switch clears previous cache, requests and drafts through M05's presentation epoch. Query keys and tags include actor/workspace. Successful writes invalidate account/category and future transaction/report tags. Owner controls are hidden for members/read-only areas, while the server independently enforces authorization.

FinanceForm captures the command body, key and ETag once. Uncertain POST results freeze fields and retry that same intent; rejected edits remain available. Stale edits retain the draft and provide an explicit reload with a replacement warning. Money remains decimal text through form, command and formatting; account IDs never enter persistent browser storage. Frontend 0.6.0 is supported alongside 0.5.0 and 0.4.0, with ACCOUNTS and CATEGORIES capabilities. No transaction/report capability is advertised yet.

## M07 focused read set

Read this handoff, M06 evidence/status, M07 plan, monetary invariants/API sections, V6, LedgerWriter/Read/Capacity, LedgerRules and the relevant AccountService opening logic. LedgerIT supplies HTTP fixtures and a **test-only hidden probe** for internal commands. LedgerRulesTest covers signs and atomic group shapes. Frontend consumers should reuse the single API, scoped tags, money/date helpers and immutable command intents.

M07 must supply linked-resource policies, transfer/refund relationships and full event history; complete actual transaction and reconciliation DTOs/UI; preserve immutable opening references; and test posting effects and report effects independently. M08 owns reporting definitions. M11/M13/M14 must add specialized validated event shapes. M15 owns durable import reservations and drift reconciliation; M18 owns authorized purge; M20 owns legacy adoption. Continue from these boundaries instead of reanalyzing unrelated legacy files.

## Repeating the local live check

Use the pinned tools and run `infra/init-local.ps1`, then `docker compose -f infra/compose.dev.yml up -d --wait`. Create a separate local PostgreSQL database `finance_m06_smoke` using the synthetic `finance_local` role; preserve all existing databases. Start the verified packaged backend with profile `local`, the absolute local secret directory and explicit datasource `jdbc:postgresql://127.0.0.1:54329/finance_m06_smoke`. Wait for SERVICE-INFO to report the local environment and ACCOUNTS capability. Serve the production frontend at `http://localhost:5173`.

From the frontend directory, set `PFT_LOCAL_LEDGER_SMOKE=1` and run `node scripts/ledger-live-smoke.mjs`, with the installed Playwright browser path. It creates one synthetic verified adult, exercises the ledger screens through the real API, and writes ignored `.artifacts/m06-live-smoke.json` and `m06-live-account.png`. Repeated runs use normal local registration/mail quotas. Stop only the task-owned frontend/backend processes and Compose services afterward; preserve volumes. Never run the script against real users or a remote deployment.
