# 8. Verification, migration, and release gates

Status: Required implementation evidence. No test result, security certification, live capacity, or migration success is claimed by this document. Product requirement IDs refer to the finalized [product baseline](product-requirements.md).

## 1. Test strategy

| Layer | Tools and scope | Required evidence |
| --- | --- | --- |
| Domain unit tests | JUnit/AssertJ, deterministic clocks, generated boundary cases | Money signs/rounding, split totals, invoice/withholding calculations, date rules, state transitions |
| Database integration | Testcontainers PostgreSQL 17, Flyway, real transactions | Foreign keys, unique constraints, isolation, row locks, retries, idempotency, query predicates, migrations |
| API/security | Spring Security tests plus HTTP integration | Session/cookie/CSRF/CORS, all role/resource combinations, validation/problem contracts, ETags, rate limits |
| Module architecture | ArchUnit | No controller-to-repository bypass, no domain HTTP dependencies, documented cross-module interfaces, no unapproved cycles |
| Frontend behavior | Vitest, Testing Library, MSW | User actions, field errors, loading/empty/partial states, cache invalidation, money/date display, request retry policy |
| Browser integration | Playwright against real API/DB, axe-core plus manual checks | All three segment journeys, keyboard/mobile flows, sign-out/two tabs, real cookie/origin configuration |
| Contract | OpenAPI generation/diff and generated frontend types | Every catalog operation represented, request/response examples, compatibility with current/prior frontend |
| Performance | k6 for API workload; browser timings for end-user latency | Measured p95, supported CSV preview time, bundle budgets, host/database/job capacity |
| Security assessment | Dependency/image/secret scans, OWASP ZAP, manual authorization/abuse tests | No unresolved release-blocking findings; limitations and triage recorded |
| Operations | Restore/deletion drills, alert simulation, deploy/rollback rehearsal | Actual recovery timing, data control totals, verified expiry and independent release behavior |

Prefer behavior and invariant tests over tests that reproduce implementation details. Use synthetic data. Cover all financial/access state transitions; coverage percentages support review but cannot prove correctness. Initial gates: at least 90% branch coverage for money/split/allocation/authorization policies and 80% for changed backend business modules; frontend critical flows require behavior evidence rather than a blanket snapshot percentage. Do not exclude difficult financial branches merely to reach a number.

Tests use exact decimal comparisons. PostgreSQL integration tests cannot be replaced by H2 for locking, constraints, numeric types, or SQL reports. Race tests use coordinated threads/transactions and assert both result codes and final persisted invariants. Failing tests are release blockers unless explicitly identified as unrelated, investigated, and recorded with an owner; disabled tests are not passing evidence.

## 2. Financial acceptance fixtures

These are mandatory executable examples. Amounts are INR. Compare account positions, current reports, history, exports, and relevant member/invoice balances from the same fixture.

| ID | Input/action | Required result |
| --- | --- | --- |
| MONEY-01 | Bank opens at 5,000; salary 20,000; groceries 750.25 | Position 24,249.75; income 20,000; consumption 750.25; opening money excluded from income |
| MONEY-02 | Transfer 2,000 from bank to cash | Bank decreases 2,000; cash increases 2,000; combined position unchanged; zero new income/spending |
| MONEY-03 | Credit-card purchase 1,000, then full bank repayment | Purchase consumption 1,000; card position -1,000 then zero; repayment adds no consumption |
| MONEY-04 | Expense 1,000 in October, refund 250 in November | October spending 1,000; November net spending -250 in that category; linked remaining refundable amount 750 |
| MONEY-05 | Correct expense 100 to 120, then retry correction response | Exactly one active effect of 120; history contains original/reversal/replacement; retry creates nothing extra |
| MONEY-06 | Expense with amount 0, exponent notation, >2 decimal places, foreign currency, or JSON number | Reject with field guidance; no postings, partial side effects, or swallowed rounding |
| SPLIT-01 | A pays 1,000; A/B/C share equally | Shares sum exactly 1,000 (333.34/333.33/333.33 under stable tie rule); obligations sum zero |
| SPLIT-02 | A pays 700, B pays 300; each consumes 500 | A is owed 200; B owes 200; one 1,000 shared purchase |
| SPLIT-03 | Expense 1,200: A pays 600, joint account pays 600; A/B/C consume 400 each | A owed 400; B/C owe 200 each; joint balance falls 600; household consumption 1,200 |
| SPLIT-04 | Dependent consumes 100; nominated adult B is responsible | Obligation belongs to B; dependent has no login/debt counterparty; later reassignment does not rewrite history |
| SPLIT-05 | B proposes paying A 200, then A confirms twice | Proposal has no effect; one confirmation settles 200; second replay adds no effect |
| SPLIT-06 | Two concurrent 150 confirmations against only 200 remaining | At most one succeeds in full; second fails current-balance check; no over-settlement |
| SPLIT-07 | Refund after confirmed settlement | Refund adjusts consumption/obligations transparently; confirmed settlement remains in history; reversal needs both parties |
| SPLIT-08 | Link A's existing personal debit to shared purchase | No second debit; personal consumption counts A's share once, separately from funded cash; other members cannot see the private link |
| SPLIT-09 | Contribute 500 to joint account, spend it later | Contribution is funding only; purchase is consumption once; contribution creates no member receivable |
| SPLIT-10 | Allowance 100 to tracked pocket account, then spend 60 | Allowance is transfer; spending 60 only; untracked-recipient allowance instead records one 100 consumption event |
| INVOICE-01 | Invoice 10,000; cash 9,000 and withholding 1,000 | Outstanding zero; actual cash 9,000; withholding 1,000; no second cash entry |
| INVOICE-02 | Invoice 10,000; cash 4,000 and withholding 500 | Outstanding 5,500; PART_PAID; a future planned payment changes no actual amount |
| INVOICE-03 | Imported receipt 12,000; allocate 9,000 to invoice and 1,000 to reimbursement | Cash remains 12,000 once; 2,000 unallocated; invoice and recovery sections remain separate |
| INVOICE-04 | Withholding-only 500 allocation | Outstanding decreases 500; recorded withholding increases 500; bank position unchanged |
| INVOICE-05 | Concurrent allocations exceed outstanding invoice or receipt cash | Atomic rejection of excess; persisted cash/withholding totals never exceed permitted allocation |
| TAX-01 | Estimate 50,000; recorded withholding 10,000; paid tax 15,000; planned payment 5,000 | Remaining planning amount 25,000; planned payment does not reduce it until actual payment is recorded |
| TAX-02 | Actual recorded credits/payments exceed estimate | Show negative remaining amount as planning excess; no statutory refund promise |
| TIME-01 | Monthly day 31 across January/February/March, leap year | Jan 31, Feb 28/29, Mar 31; no permanent drift to day 28 |
| TIME-02 | Same occurrence posted concurrently and retried after restart | One occurrence-linked actual transaction; expected/actual sections agree |
| TIME-03 | Transaction date near UTC/India midnight | Intended LocalDate unchanged in lists, budgets, exports, and recurrence matching |
| BUDGET-01 | Budget 1,000; spending 800, then 200, then 0.01 | Threshold alert, REACHED at 1,000, EXCEEDED at 1,000.01; one notice per crossing policy |
| BUDGET-02 | Budget added after purchases; refund; zero-limit budget | Existing consumption included immediately; refund reduces net spending; zero limit does not divide by zero |

Also test maximum allowed amounts, accumulated totals beyond a single input limit, percentages with residual paise, mixed-use expense rounding, negative account positions, category archive/rename, reassigned dates/categories, deleted/pseudonymous participants, and an imported transfer whose matching opposite side arrives in a later file.

## 3. Functional requirement traceability

Operation families are defined in [chapter 3](03-api-contract.md); exact UI triggers are in [chapter 4](04-frontend-workflows.md). Each requirement below needs an implementation test/evidence reference before it is marked complete.

| Requirement | Responsible modules / API family | Minimum acceptance evidence |
| --- | --- | --- |
| FR-01 | identity / AUTH-REGISTER, AUTH-VERIFY, AUTH-LOGIN | New/duplicate registration, verification expiry, restricted unverified access, successful sign-in |
| FR-02 | identity / AUTH-RECOVER, AUTH-RESET, AUTH-PASSWORD, AUTH-EMAIL-* | Generic responses, token replay/expiry, password/email change revokes all sessions |
| FR-03 | identity + frontend / AUTH-LOGOUT, AUTH-REVOKE, AUTH-REVOKE-OTHERS | Current/other-session revocation; private cache cleared across tabs |
| FR-04 | workspace / WS-* | Personal/freelance/household setup, switching, cap enforcement and isolation |
| FR-05 | identity/workspace / PROFILE-*, WS-UPDATE | INR/date/timezone formatting consistent; historical dates unchanged |
| FR-06 | ledger / ACCOUNT-* | Four account types; archive preserves history and blocks new selection |
| FR-07 | ledger / ACCOUNT-CREATE, RECONCILE-* | Opening excluded from income; explained as-of balance adjustment |
| FR-08 | ledger / TX-* | Create/read/correct/void, version conflict, history and role checks |
| FR-09 | ledger / CATEGORY-* | Rename/archive without lost historical identity or duplicate active names |
| FR-10 | ledger / TRANSFER-*, OWNED-TRANSFER-* | Both legs atomic within/across owned private areas, credit-card payment not duplicated consumption |
| FR-11 | ledger/household / REFUND-CREATE, TX-UPDATE | Partial refund limits, dates, budget and settled-household effects |
| FR-12 | reporting/ledger / TX-LIST | Combined filters, stable pagination, text escaping and workspace ownership |
| FR-13 | dataexchange / IMPORT-CREATE, IMPORT-MAPPING | Template and mapped formats, destination/sign/date interpretation |
| FR-14 | dataexchange / IMPORT-ROWS | Per-row malformed date/amount/currency/mapping guidance; zero precommit money |
| FR-15 | dataexchange / IMPORT-DECISIONS | Repeated file and likely duplicate review; legitimate duplicates permitted explicitly |
| FR-16 | dataexchange / IMPORT-COMMIT, IMPORT-GET | Progress counts, crash/resume, partial failure, replay and cancellation |
| FR-17 | dataexchange/ledger / IMPORT-UNDO-* | Only created/unmodified/unlinked records eligible; skipped/linked originals preserved |
| FR-18 | dataexchange / EXPORT-* | Authorized CSV contents, snapshot, formula protection, expiry/revocation |
| FR-19 | budget / BUDGET-* | Unique category/month, immediate historical consumption, concurrent duplicate prevention |
| FR-20 | budget/notification / BUDGET-LIST, NOTICE-* | Exact reached/exceeded states, threshold deduplication, refund behavior |
| FR-21 | reporting / REPORT-* | Totals match drill-downs and exports; opening/transfer/cash-vs-consumption distinctions |
| FR-22 | reporting/freelance/recurring | Forecasts/receivables/obligations separate from actual cash |
| FR-23 | recurring / RULE-* | Create/edit future/pause/stop with timezone and calendar cases |
| FR-24 | recurring/ledger / OCCURRENCE-* | Create or link actual once, skip, overdue, concurrent posting |
| FR-25 | notification / PREF-*, NOTICE-* | Opt-out, timezone digest, quota fallback and origin explanation |
| FR-26 | workspace / INVITE-*, MEMBER-*, OWNER-TRANSFER | Invite expiry/cancel/accept, cap race, removal, ownership and sole-owner constraints |
| FR-27 | workspace/household / HOUSE-FUNDING-* | Default private; explicit sharing; private links absent from shared surfaces |
| FR-28 | household / HOUSE-EXPENSE-* | Multiple payers/beneficiaries; independent totals; no unauthorized personal debit |
| FR-29 | household / HOUSE-SPLIT-PREVIEW | Equal/exact/percentage, stable residual allocation and server recomputation |
| FR-30 | household / HOUSE-BALANCES, SETTLEMENT-* | Partial/two-party/disputed/reversed settlements and concurrency |
| FR-31 | household/ledger / HOUSE-CONTRIBUTION, HOUSE-ALLOWANCE | Shared funds/dependent tracked-vs-untracked behavior and no double counting |
| FR-32 | household/workspace / HISTORY-LIST, TX-HISTORY | Material edits identify actor/reason and notify; deleted actor pseudonymized |
| FR-33 | freelance / BUSINESS-CLASSIFY | Mixed-use share and private activity exclusion without changing real cash |
| FR-34 | freelance / CLIENT-*, INVOICE-* | Existing invoice tracking, due/overdue/adjustment states; no cash on invoice creation |
| FR-35 | freelance / RECEIPT-* | Multiple/partial invoices, imported receipt linking, unallocated advance |
| FR-36 | freelance / RECEIPT-*, INVOICE-ADJUST | Gross/cash/withholding distinct, dated noncash withholding and explicit adjustments |
| FR-37 | freelance / CLAIM-*, RECEIPT-* | Paid cost retained, expected recovery, partial recovery and waiver |
| FR-38 | freelance / EQUIPMENT-*, BUSINESS-CLASSIFY | Purchase linkage/share/review labels; no automatic deduction or depreciation |
| FR-39 | freelance / TAX-* | User estimate minus actual withholding/payments; planned dates separate |
| FR-40 | reporting/dataexchange / FREELANCE-REPORT, EXPORT-* | Separate cash/receivable/withholding/cost/recovery/equipment columns |
| FR-41 | frontend help | Accurate guidance for every complex workflow and error state; no dead links |
| FR-42 | platform / SUPPORT-CREATE | Working delivery/queue, acknowledgment, abuse limits, published response expectation |
| FR-43 | privacy/dataexchange / EXPORT-ACCOUNT, PRIVACY-DELETE | Export before deletion, immediate revocation, deadline purge, shared handling and restore suppression |
| FR-44 | frontend/platform / SERVICE-INFO | Reachable truthful privacy/terms/limits/notices, no placeholder actions or unsupported claims |

## 4. Non-functional requirement gates

| Requirement | Gate and evidence |
| --- | --- |
| NFR-01 | All money fixtures/invariants pass across reads, writes, exports, corrections and concurrency |
| NFR-02 | Separate-user/household access matrix covers every read/write/job/download path; zero unauthorized exposure |
| NFR-03 | Session/token/reauth/revocation/rate tests pass with production browser origins/cookies |
| NFR-04 | TLS verification, encrypted volumes/objects/backups, secret scans, log redaction, and key recovery demonstrated |
| NFR-05 | At least four of five representative users complete onboarding and a core task without developer help |
| NFR-06 | Core routes pass keyboard/manual assistive checks plus automated accessibility tests, responsive mobile use, WCAG 2.2 AA review |
| NFR-07 | p95 routine load/search/save ≤3 seconds under the specified device/network/workload; evidence includes sample counts and errors |
| NFR-08 | Maximum supported CSV preview ≤60 seconds under mixed interactive load; exact results and bounded memory |
| NFR-09 | External probes/alerts configured and tested; 99.5% target report includes maintenance and monitoring coverage |
| NFR-10 | Off-host restore drill meets ≤24-hour recovery point and ≤8-hour elapsed recovery, including keys/deletion state |
| NFR-11 | Timeouts, retries, process kill, partial imports, stale edits and concurrent allocations preserve invariants |
| NFR-12 | Launch workload/caps pass; limit errors preserve history/export/correction access; cost-reviewed registration gate |
| NFR-13 | Simulated API/DB/job/backup/retention/cost failure triggers actionable alert and documented operator response |
| NFR-14 | Acceptance evidence exists for all released features; zero unresolved wrong-total/privacy/data-loss defects |
| NFR-15 | Independent frontend/backend deployment and rollback verified against current/prior frontend contract |
| NFR-16 | Gzip JS/CSS/chunk/initial-transfer budgets pass; route load/vitals regressions reviewed with measurements |
| NFR-17 | Expiry jobs and private purge/shared pseudonymization proven, including an old-backup restore after deletion |
| NFR-18 | Actual quoted and forecast monthly total ≤₹4,000, including taxes/domain/reserve; quotas/alerts configured |

## 5. Performance and resilience workload

Seed 100 registered synthetic users, all three area types, ten-adult households, twenty-account areas, and representative large areas with 10,000 active financial events plus correction history. Include skewed data: one busy household, many repeated descriptions, multiple partial invoice allocations, and historical categories. Do not assume every user owns only a few transactions.

Run 20 simultaneous active users for at least 30 minutes after warmup, using a realistic mix of roughly 60% dashboard/list/search reads, 25% ordinary writes, 10% household/freelance allocations, and 5% identity/settings work. Run one maximum-size CSV validation/commit in parallel and a scheduled notification batch. Use human think time and report achieved request rate; 20 virtual users are not automatically 20 requests per second. Include a burst and a two-hour soak to expose pool/memory/job buildup.

Measure API server timing separately from browser timing. Browser runs use a representative mid-range Android device (record exact model/OS/browser), 10 Mbps download, 2 Mbps upload, and 150 ms RTT. Test cold first route, warm navigation, list search, and save-to-refreshed-total. Record p50/p95/p99, failures/timeouts, transferred bytes, CPU/RAM/GC, connection waits, query plans, and job lag. A failed request cannot be omitted to improve a percentile.

Inject database restart, API process kill just after commit, storage outage, mail timeout, expired worker lease, disk-pressure condition in an isolated environment, and network loss after save submission. Require recoverable UI state, deterministic job replay, no duplicate financial effect, and preserved authorization. Verify both normal workload and the largest supported record/import limits before public registration.

## 6. Migration from the legacy application

M20 exercised the [synthetic migration](m20-verification.md). See the [migration procedure](legacy-migration.md) for the implemented checks. The following plan still requires a separate live-data decision. First determine whether a real deployed database exists, who owns its data, and whether preservation is needed. A learning-project database may be reset only after an explicit data-preservation decision; do not assume it is disposable.

### Stage A: Inventory and characterization

Capture current schema, row counts/control totals, username/email uniqueness, password-hash formats, date/month representations, JWT behavior, current container settings, and dependency lock state. Characterize existing transaction/budget/recurring behavior with tests before replacing it. Identify secrets in source/history and rotate exposed values; documentation alone does not remediate a leak.

### Stage B: Platform and security foundation

Upgrade Java/Spring/Vite dependencies in isolated changes with compatibility tests. Spring Boot 3→4 and Jackson-generation changes require code/serialization review, not only a version edit. Replace browser-stored JWT authentication with JDBC sessions and the documented same-site custom domains, CSRF/CORS, token recovery, email verification, and immutable UUID identity. Invalidate all legacy JWTs at cutover; remove the legacy bearer authorization path. Preserve supported BCrypt login and upgrade hashes after successful verification.

### Stage C: Schema and financial migration

Create Flyway-managed target schema without silently baselining an unknown production database. Take an encrypted off-host backup and rehearse transformation against a restored copy. Create one private personal workspace per migrated user, normalize category strings through a reviewed mapping, and place existing transactions in an `Unassigned legacy account` with explicit reconstructed-activity labeling. Do not invent historical bank balances, accounts, invoices, or household shares. Require user reconciliation before calling the position a real account balance.

Convert transaction amounts/dates and budget months using explicit rules with an exception report. Preserve legacy IDs in mapping tables and confirm per-user record counts/income/expense/month totals. Quarantine invalid/ambiguous rows for review; never silently drop them or round away evidence. Recurring schedules preserve existing meaning, with a preview of future dates before enabling reminders. Existing private records remain private.

### Stage D: Feature delivery and UI consolidation

Follow the detailed [Implementation Plan](implementation-plan.md): establish identity/workspaces and ledger/accounts/categories/manual transactions/reports, then budgets/recurrence, household collaboration and freelance tracking. Complete all-segment CSV import/export after their domain commands are stable; parser/preview scaffolding may begin earlier without claiming the full import module is complete. Then complete notifications/support, privacy, operations, migration rehearsal and integrated release qualification. Essential email, durable jobs, authorization, exact money, idempotency and version policies start in the foundation modules and are reused throughout. Consolidate frontend fetching into RTK Query, remove unused competing API layers, fix sign-out/mobile controls, and align monthly summary and budget date contracts. Record actual module evidence in [Module Status and Handoffs](module-status.md).

This sequence orders work; it does **not** remove any first-release requirement. Public launch waits until all three supported segments and the security/recovery gates are complete. Private synthetic demonstrations can occur earlier and must be labeled accordingly.

### Stage E: Rehearsal and cutover

Use a bounded write-freeze maintenance window for the first incompatible legacy migration. Export control totals, stop old writers/jobs, take the final backup, run the reviewed transform, validate all mappings and representative sessions/reports, then deploy the new compatible frontend/backend. No unverified dual-write mechanism is introduced.

Before accepting new writes, rollback can return to the old system and its preserved database. After new writes exist, blindly restoring the old snapshot would lose data; prefer a forward repair or an explicit reconciled export/replay plan. Never describe application-image rollback as automatic schema/data rollback. Retain only migration artifacts needed for review within the documented data-retention/access rules.

## 7. Launch checklist and evidence record

Public launch is blocked until all of the following are recorded:

1. Product v1.0 scope and technical contracts implemented; every requirement row has an evidence link and owner.
2. Functional, financial, authorization, concurrency, contract, browser, and accessibility checks pass; no unresolved wrong-total/privacy/data-loss defects.
3. Actual provider SKU/quotas/taxes and forecast fit the operating envelope; registration/capacity limits are live and visible.
4. Production secrets, TLS, DNS, cookie/CORS/CSRF, host firewall, encrypted storage, operator MFA, and recovery credentials verified.
5. Maximum workload/import and bundle/performance gates pass on recorded hardware/network; no unsupported scalability claim.
6. Deploy/rollback/migration, backups, restore with deletion suppression, alert delivery, and retention cleanup rehearsed successfully.
7. Privacy/terms/retention/support content reflects actual processing locations/providers, collection, support availability, and product limitations.
8. Representative trials meet 4/5 success across all three groups; service notices/support work; staged registration starts at the agreed 100-user cap.

Each release evidence entry contains date, commit/artifact IDs, schema/contract versions, environment/hardware, fixture/workload, exact command or manual procedure, result, report link, known limitations, and reviewer. Evidence must be synthetic/sanitized. This technical documentation is the design baseline; the evidence record is what establishes readiness.

## 8. Documentation maintenance

Keep product requirement IDs stable. Changes to money semantics, privacy, API contracts, quotas, hosting cost, or user-visible scope update the relevant chapter and decision history in the same change. Generate executable OpenAPI/types/SQL/tests during implementation and review discrepancies rather than treating generated output as permission to drift from the product rules.

Do not mark a feature implemented because its route or DTO exists. Trace each capability through UI action, API permission/validation, domain effect, persistence, error handling, test, deployment, and operational behavior. Future bank synchronization must enter through the same financial ingestion/idempotency/authorization boundaries and receive its own consent, reconciliation, provider-cost, and security design before being added.

## 9. M10 local evidence mapping

See [M10 verification evidence](m10-verification.md) and the [recurrence handoff](recurring.md) for executed results and their limits. FR-23/FR-24 BASIC plans and outcomes, the expected recurrence portion of FR-22, TIME-01 anchored calendar behavior and TIME-02 posting/replay/job recovery have local automated evidence. Applied-timezone edits, derived overdue dates and ledger LocalDate preservation cover the recurrence portion of TIME-03; export verification remains with M16. The typed household adapter is an M11 integration contract, not a delivered shared-expense implementation. Due-item outbox events do not establish M17 notification delivery. Hosted CI, production scheduling/load/recovery and full release qualification remain outstanding.

## 10. M11 local evidence mapping

[Household evidence](m11-verification.md) records executed SPLIT-01–04 and SPLIT-08–10 checks, mixed joint funding, immutable responsibility, residual refund arithmetic, private bridge redaction, funding classification, budgets/reports and explicit shared recurring posting. M12 covers SPLIT-05–07 below. No production load or launch acceptance is implied.

## 11. M12 local evidence mapping

SPLIT-05–07 cover confirmation and retry, competing payments and a refund following settlement. Additional checks cover a nonparty owner's permissions, private funding, statement pagination, historical shares and permission loss on exit. See the [M12 verification record](m12-verification.md).

## 12. M16 export evidence mapping

The [M16 verification record](m16-verification.md) covers FR-18 exports, the export/report consistency portion of FR-21, the freelance export portion of FR-40 and the account-archive portion of FR-43. NFR-01/02/03/04/05/06/07/12/14 receive scoped evidence for exact totals, authorization, recent authentication, encrypted temporary storage, bounded retries/generation, accessible UI and tested file limits. These are module-specific checks, not closure of every cross-system non-functional requirement. M18 still owns deletion and restore suppression; M19/M21/M22 own production operations, mixed-load qualification and launch evidence.
