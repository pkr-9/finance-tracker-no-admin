# Module Implementation Plan

**GitHub Actions is disabled for this repository.** Development is closed on this user-only project. Keep the existing source available. Only make maintenance changes when explicitly requested, and verify them locally. See [source-only pushes](development.md#source-only-pushes) before committing.

Version: 1.0

Date: 30 October 2026

This is the original delivery sequence. For current progress see [module status](module-status.md). M21 has local results and outstanding release evidence. M22 is pending.

This plan turns the finalized [product requirements](product-requirements.md) and [technical specification](technical-specification.md) into bounded development modules. It defines what to reuse, replace, create, verify, and hand over. The companion [Module Status and Handoffs](module-status.md) records what is actually complete and is the starting point for every development session.

Source inspection baseline: Git commit `ee7f0f76508a8d816a8b4ef1cc0af9fc0af48dda`. Existing code is a learning-project starting point, not evidence that a target module is complete. This planning task changes documentation only. It does not run a database migration, install dependencies, provision infrastructure, or release application code.

## 1. How to execute this plan

1. Read the status file's current dispatch, relevant prerequisite handoffs, and this module's entry. Check the working tree and changes since the recorded evidence revision.
2. Read only the named source areas and relevant technical chapters. Expand inspection when a dependency changed or evidence is missing; do not blindly trust stale documentation or repeatedly scan unrelated modules.
3. Implement the module's backend, data, frontend, contract, security, and tests together. Foundation modules provide infrastructure; feature modules end with a usable integrated workflow.
4. Complete its acceptance checks and applicable shared completion conditions. Update generated contracts, module status, and handoff details in the same change.
5. Start a dependent module only when its required contracts are verified. An endpoint mock or a generated page is not a completed prerequisite.

The IDs below identify **delivery modules**, not new deployable services. Several delivery modules contribute to one architecture package. Keep the modular Spring Boot application and independently deployed React frontend selected in the specification. Module numbering is the default execution order; the dependency column states the minimum prerequisite set, including all transitive dependencies. No public launch occurs between incomplete feature modules.

### Shared completion conditions

For every applicable feature, completion requires:

- A reviewed migration and ownership constraints; exact money/date handling; safe correction and concurrency behavior.
- Authorized API operations with validation, Problem Details, ETags/idempotency where specified, and updated OpenAPI/types.
- Working frontend triggers, loading/empty/error/conflict states, cache invalidation, keyboard/mobile behavior, and no unimplemented visible action.
- Tests for the happy path, invalid input, another user's access, retries/concurrent changes, and relevant financial fixtures.
- Sanitized diagnostics, documented configuration, limits, temporary-data/retention behavior, and a purge integration contract.
- A completion handoff with actual paths, exported interfaces, migrations, test commands/results, evidence revision, limitations, and next consumers.

Tests, access control, documentation, and accessibility are implemented with each module. M21 verifies the integrated release; it is not the first time these concerns are addressed. A module's completion covers its stated scope. Later modules that extend it must update its contract/evidence and run affected regressions; the earlier DONE label never certifies future integrations automatically.

## 2. Existing code disposition

Paths in this table exist at the inspection baseline. Paths described later as **target** are to be created or moved during implementation. Backend prefixes below refer to `finance-tracker-springboot/src/main/java/com/tracker/finance/`; frontend prefixes refer to `finance-tracker-react/src/`.

| Existing area | Observed starting point | Planned treatment | Owner modules |
| --- | --- | --- | --- |
| Frontend `package.json`, Vite/TS configuration; backend `pom.xml` | React 19/Vite 6/TS 5; Java 17/Boot 3.3; test/build infrastructure incomplete | Upgrade to selected compatible families; pin tools; introduce executable checks | M01 |
| Frontend `api/axios.ts`, `api/apiSlice.ts`, `store/`, `App.tsx` | Hardcoded API destination, Axios thunks, unused RTK Query integration, browser-stored JWT | Replace with runtime-configured RTK Query and session bootstrap; remove old paths after consumer migration | M03, M04, M20 |
| Backend `core/security/`, `core/config/`, `modules/auth/`, `modules/user/` | Stateless username-subject JWT, disabled CSRF, profile credential changes and immediate user deletion | Move to UUID identity, JDBC sessions, verification/recovery and explicit privacy lifecycle | M02, M04, M18 |
| Backend `modules/transaction/`; frontend `features/transactions/` | Income/expense CRUD, string categories, mutable/deleted rows; no financial accounts/postings | Reuse presentation ideas and characterize behavior; replace persistence/API and money handling | M06, M07 |
| Backend `modules/analytics/`; frontend `features/dashboard/`, `features/analytics/`, report/analytics slices | Monthly totals/next-month forecasts; all-row aggregation; `totalExpenses`/`totalExpense` mismatch; surplus labeled net worth | Replace with scoped SQL reports and separate actual/expected/outstanding views | M08, M10, M14 |
| Backend `modules/budget/`; frontend `features/budgets/` | Basic category/month limits; backend LocalDate vs month input; numeric frontend money | Migrate to category IDs, YearMonth contract, versioned budget progress and threshold events | M09 |
| Backend `modules/recurringexpense/` | Weekly/monthly create/list/delete and forecast; no durable occurrence lifecycle | Replace with rules, expected occurrences, posting/linking/skip/reset and calendar tests | M10 |
| Frontend `components/layout/Layout.tsx`, `Header.tsx`, UI components | Existing styling/navigation; active-layout sign-out disconnected; menu opener in commented header | Reuse suitable visual pieces; implement accessible shell and real session actions | M03, M04 |
| `application.yml`, `db/schema.sql`, Dockerfiles, frontend Nginx/Vercel files | Schema auto-update and SQL logging; existing containers; backend image skips tests | Introduce isolated profiles/Flyway and verified container/release/backup configuration | M01, M02, M19, M20 |
| Household, freelance, CSV/export, durable jobs, privacy lifecycle | No target implementation found in the inspected source tree | Create under the documented module boundaries | M02, M05, M11–M18 |

Keep useful code only after its behavior fits the target contract. Do not wrap the old username-based repositories as if they already enforce workspace isolation. Preserve old schema/behavior fixtures for migration tests even after old runtime code is removed. Actual deployed database contents and provider accounts have not been inspected; their preservation/procurement gates are recorded in the status file.

## 3. Ordered module map

| ID | Delivery module | Required completed modules | Expected handoff |
| --- | --- | --- | --- |
| [M00](#m00--documentation-and-source-baseline) | Documentation and source baseline | None | Approved scope, target contracts, code map, plan and honest status ledger |
| [M01](#m01--reproducible-toolchain-and-verification-foundation) | Reproducible toolchain and verification foundation | [M00](#m00--documentation-and-source-baseline) | Independently buildable apps, isolated fixtures, initial CI and contract checks |
| [M02](#m02--backend-platform-and-durable-infrastructure) | Backend platform and durable infrastructure | [M01](#m01--reproducible-toolchain-and-verification-foundation) | Shared types, errors, migrations, command/job/outbox/provider contracts |
| [M03](#m03--frontend-application-and-api-foundation) | Frontend application and API foundation | M01, M02 | Runtime configuration, one query layer, accessible shell, testable request behavior |
| [M04](#m04--identity-sessions-and-account-security) | Identity, sessions, and account security | M02, M03 | Complete verified-user authentication lifecycle and UUID actor context |
| [M05](#m05--workspaces-roles-and-membership-setup) | Workspaces, roles, and membership setup | [M04](#m04--identity-sessions-and-account-security) | Workspace authorization, invitations, dependents and area switching |
| [M06](#m06--ledger-foundation-accounts-and-categories) | Ledger foundation, accounts, and categories | [M05](#m05--workspaces-roles-and-membership-setup) | Immutable posting engine, account/category contracts and opening balances |
| [M07](#m07--transactions-transfers-refunds-and-reconciliation) | Transactions, transfers, refunds, and reconciliation | [M06](#m06--ledger-foundation-accounts-and-categories) | Correct manual finance workflows and reusable ledger commands |
| [M08](#m08--reports-dashboard-and-scoped-search-views) | Reports, dashboard, and scoped search views | [M07](#m07--transactions-transfers-refunds-and-reconciliation) | Canonical aggregates, drill-downs and report extension contracts |
| [M09](#m09--monthly-budgets) | Monthly budgets | M07, M08 | Exact budget progress and deduplicated threshold events |
| [M10](#m10--recurring-rules-and-expected-occurrences) | Recurring rules and expected occurrences | M07, M08 | Timezone-aware plans, exactly-once business posting/linking and due-item contracts |
| [M11](#m11--shared-expenses-private-funding-and-joint-funds) | Shared expenses, private funding, and joint funds | M05, M07, M08, M09, M10 | Payer/share model, member obligations, private bridges and household report integration |
| [M12](#m12--settlements-household-history-and-departure) | Settlements, household history, and departure | [M11](#m11--shared-expenses-private-funding-and-joint-funds) | Two-party settlements/reversals, audited shared history and safe membership exit |
| [M13](#m13--clients-invoices-receipts-and-withholding) | Clients, invoices, receipts, and withholding | M05, M07, M08 | Receivables and reusable receipt-allocation commands without duplicate cash |
| [M14](#m14--business-classifications-recoveries-equipment-and-tax-worksheet) | Business classifications, recoveries, equipment, and tax worksheet | M09, M10, M13 | Complete freelance measures, claims, equipment and user-entered tax planning |
| [M15](#m15--csv-import-and-correction-workflow) | CSV import and correction workflow | M07, M09, M10, M12, M14 | Bounded preview/review/commit/retry/undo for all three segments |
| [M16](#m16--authorized-exports-and-account-archives) | Authorized exports and account archives | [M15](#m15--csv-import-and-correction-workflow) | Snapshot-consistent CSV/ZIP export, protected download and expiry |
| [M17](#m17--notifications-support-and-public-guidance) | Notifications, support, and public guidance | M04, M05, M09, M10, M12, M14, M15, M16 | User preferences/digests, working support and accurate service guidance |
| [M18](#m18--privacy-deletion-closure-and-retention) | Privacy, deletion, closure, and retention | M12, M16, M17 | Immediate revocation, scheduled purge, shared pseudonymization and restore suppression |
| [M19](#m19--deployment-observability-and-recovery) | Deployment, observability, and recovery | M02, M03, M18 | Tested containers/pipelines, alerts, cost controls and recoverable environment |
| [M20](#m20--legacy-migration-rehearsal-and-runtime-retirement) | Legacy migration rehearsal and runtime retirement | M07, M09, M10, M19 | Verified conversion/exception reports, clean target runtime and cutover package |
| [M21](#m21--integrated-release-qualification) | Integrated release qualification | [M20](#m20--legacy-migration-rehearsal-and-runtime-retirement) | Complete functional/security/accessibility/performance/operations evidence |
| [M22](#m22--controlled-launch-and-operational-handoff) | Controlled launch and operational handoff | [M21](#m21--integrated-release-qualification) | Recorded compatible release, controlled registration and operating responsibility |

CSV parsing/preview scaffolding can be explored once the ledger exists, but the all-segment import module is completed after household/freelance commands stabilize. Otherwise imports could prematurely bypass split rules or create duplicate invoice cash. Essential email and durable jobs start in M02/M04; M17 adds user-facing digests and support, so authentication never waits for the late notification module. Storage encryption and purge interfaces start early; M18 assembles and verifies the full privacy lifecycle.

Milestones are checkpoints, not partial public releases:

- After M05: verified user can securely create/switch an area and invite household adults.
- After M10: solo manual-finance workflows work on synthetic data.
- After M12: household collaboration and settlements work.
- After M14: freelancer cash/receivable/recovery/tax-planning workflows work.
- After M18: all first-release feature and data-control workflows are integrated.
- After M21: release candidate has measured evidence; M22 performs the controlled rollout.

## 4. Detailed module specifications

### M00 — Documentation and source baseline

**Scope:** documentation-only prerequisite, completed by this planning task. Sources: [product baseline](product-requirements.md), [technical index](technical-specification.md), the source-disposition table, and [status ledger](module-status.md).

**Deliver:** stable module IDs, dependency ordering, API ownership, requirement ownership, current-source facts, and handoff rules. Record the inspected revision and distinguish static observations from executed tests. Do not count existing CRUD/screens as target completion.

**Expected outcome and checks:** another session can identify M01 as the next development unit, find relevant files, and understand what remains unverified. Validate links, dependency graph, operation coverage, and requirement coverage. **Handoff:** documentation paths and verified baseline revision; no runnable new application interfaces or migration evidence.

### M01 — Reproducible toolchain and verification foundation

**Read first:** manifests, lockfile, Vite/TS/ESLint settings, both Dockerfiles, backend configuration/schema, and [stack](01-stack-and-architecture.md)/[verification](08-verification-and-migration.md). Prerequisite: M00.

**Update/create, in order:**

1. Record installed tools and run existing frontend build/lint against the current lockfile in an isolated workspace context. Establish backend baseline with a local synthetic database/profile; never let tests contact the hardcoded deployed service or an unknown existing database. Record failures honestly before fixing/upgrading.
2. Capture small legacy characterization fixtures: auth/profile shapes, transaction signs/dates, budget month, recurring dates, and monthly totals. Keep synthetic schema/data fixtures for M20. Record whether actual deployed data exists as an unresolved environment fact until verified safely.
3. Upgrade Java/Maven wrapper and Boot/Security/Jackson/springdoc compatibility, then frontend Node/Vite/plugins and dependencies in separately reviewable steps. Preserve React/TypeScript choices from the approved stack, pin compatible patches/lockfiles, and fix migration compile/serialization errors.
4. Create frontend Vitest/Testing Library/MSW/Playwright setup and backend JUnit/Testcontainers/ArchUnit/coverage setup. Add explicit `typecheck`, unit, integration, and build commands. Create `.github/workflows/frontend-ci.yml`, `backend-ci.yml`, initial contract/security checks, and documentation validation.
5. Establish `contracts/` generation/diff/type-generation tooling. Export only implemented operations in the running API snapshot; maintain the design inventory (now 144 operations) separately from capability claims. Add contract cases as modules land, not fake successful endpoint stubs.

**Expected outcome:** both apps build independently with a reproducible toolchain; CI detects meaningful failures; legacy behavior has a safe reference. **Exit evidence:** clean installs/builds, meaningful initial tests, wrapper/tool versions, CI job results, and no real-data/service dependency. **Handoff:** actual commands, baseline failures resolved/remaining, tool pins, fixture paths, generated-contract process, and local-only configuration. M02/M03 must not rediscover these.

### M02 — Backend platform and durable infrastructure

**Read first:** existing `core/config`, `core/exception`, `application.yml`, `db/schema.sql`; technical chapters [2](02-domain-and-data.md), [3](03-api-contract.md), [5](05-backend-workflows.md), [6](06-security-and-privacy.md). Prerequisite: M01.

**Update/create, in order:**

1. Create the target `shared/{money,time,errors,identifiers}`, `config`, and `modules/platform/{api,application,domain,infrastructure}` structure. Define exact decimal strings, LocalDate/YearMonth, injected clocks, safe Problem Details, request IDs, bounded pagination, validation, and ETag utilities.
2. Add Flyway and local/test/prod profiles, runtime schema validation, SQL/body logging restrictions, and a local Compose stack with PostgreSQL, Mailpit, and S3Mock. Platform migrations create their own tables; identity/workspace foreign keys are added when their owning schemas arrive, before protected financial APIs are enabled. Never baseline an unknown database automatically.
3. Implement reusable command receipts, outbox, job claims/leases, retries, rate counters, and health/metrics primitives with real PostgreSQL crash/replay tests. Platform code receives actor/resource identifiers but does not replace domain authorization.
4. Create email and encrypted private-object ports with local and production adapters, timeouts, quota configuration, authenticated decryption, and safe diagnostics. Define module purge/retention contributor contracts now; full user deletion is M18.
5. Implement SERVICE-INFO with actual environment/version/capability/registration status, not claims that unfinished modules are available. Create initial audit writer and safe job/operator diagnostics.

**Expected outcome:** later features use one tested foundation for money, failure handling, repeatable commands, jobs and providers. **Exit evidence:** exact decimal/date boundaries, no double command effect, lease reclamation, outbox rollback, provider failure isolation, object tamper rejection, profile safety and migration tests. **Handoff:** concrete `CommandExecutor`, `OutboxWriter`, `JobRunner`, `EmailSender`, `PrivateObjectStore`, clock/error/audit/purge contracts (final names recorded after implementation), schema versions, timeouts, secret-file names, test fixtures and extension instructions.

### M03 — Frontend application and API foundation

**Read first:** `App.tsx`, `main.tsx`, `routes/`, `store/`, `api/`, `components/layout/`, shared UI and date/money call sites. Prerequisites: M01/M02; frontend specification [chapter 4](04-frontend-workflows.md).

**Update/create:** move bootstrap/router/store/providers to target `src/app/`; use canonical `src/api/baseApi.ts`, `baseQuery.ts`, `csrf.ts`, `errors.ts`, `generated/schema.ts`; implement runtime-config loading and one RTK Query reducer/middleware. Replace hardcoded origins. Create scoped cache tags, command-key/version helpers, exact-money/date formatting, shared accessible controls, route errors, lazy loading and initial asset-budget reporting. Rework active layout/mobile navigation; bind its authentication actions in M04. Keep only harmless UI preferences persistent.

Use MSW contract fixtures for not-yet-implemented identity/feature routes; mark them as test doubles, not completed APIs. Keep legacy consumers clearly isolated until replaced; no second active authentication/query path may remain in the target app at release. A protected feature whose backend is not implemented is absent from target navigation.

**Expected outcome:** a testable shell reaches configured service information, routes correctly and provides reusable request/form primitives. **Exit evidence:** bad config fails usefully, API errors normalize, amount/date formatting is exact, route splitting works, mobile/keyboard navigation works, and no private cache is persisted. **Handoff:** route registration pattern, `baseApi` injection/invalidations, form error mapping, retry/idempotency policy, component paths, accessibility and bundle-check commands.

### M04 — Identity, sessions, and account security

**Read first:** `modules/auth`, `modules/user`, `core/security`, auth pages/slice/guards and M02/M03 handoffs. Prerequisites: M02/M03; [security](06-security-and-privacy.md). Owns AUTH-* and PROFILE-*.

**Update/create, in order:**

1. Create `modules/identity` user UUID, policy-acceptance, token and session-metadata migrations; add the identity constraints needed by platform records. Preserve legacy password compatibility through explicit migration fixtures.
2. Replace stateless JWT with Spring Session JDBC, secure production cookie, exact CORS, CSRF acquisition/rotation, idle/absolute expiry, verified-email gate, safe rate limits, and current-session revocation. Remove the target runtime's old JWT/browser-token acceptance and every compile-time consumer of the removed auth classes.
3. Implement registration/verification, sign-in/out, recovery/reset, reauthentication, session list/revocation, password/email changes and profile preferences. Use M02 email delivery now, with generic recovery responses, one-use hashed tokens and local delivery tests.
4. Replace legacy auth slice, route guards, recovery URL/token behavior and profile controls with session-based queries. Wire actual layout sign-out and cross-tab cache clearing. Target account deletion stays unavailable until M18; disable the old immediate-delete route in the target API.

**Expected outcome:** a verified adult securely signs in, recovers access, controls sessions and changes credentials; financial ownership is based on immutable UUID. **Exit evidence:** all AUTH/PROFILE contracts, token replay/expiry, CSRF/CORS and login-CSRF, enumeration/rate limits, hash upgrades, stale session rejection, session clearing across tabs, and no JWT/private browser storage. **Handoff:** actor context/security filter policy, cookie/CSRF contract, identity schema, email templates, test users, session teardown and reauth helpers.

### M05 — Workspaces, roles, and membership setup

**Read first:** M04 actor context, M02 audit/email contracts, data chapter ownership/identity tables. Prerequisite: M04. New backend `modules/workspace`, frontend `features/workspaces` and membership/settings views.

**Update/create:** personal/freelance/household schemas, role/participant/dependent models, one-owner constraints and locked resource caps; area creation/list/detail/preferences; membership listing; invitation create/list/revoke/resolve/accept; dependent create/edit/archive; ownership transfer with reauthentication; onboarding and persistent visible scope labels. Add exact workspace predicates and actor-scoped read/write policy tests. Username changes/reuse must not grant access.

Owns WS-LIST/CREATE/GET/UPDATE, MEMBER-LIST, INVITE-*, OWNER-TRANSFER and DEPENDENT-*. Define a financial-exit policy port, but membership removal/leave/departure statements and shared history are delivered by M12; closure is M18. Do not expose unfinished exit/closure controls as successful actions. When M11 introduces financial shares, it must integrate historical responsible-adult snapshots with this module before enabling those writes.

**Expected outcome:** one user can choose multiple independent areas, invite adults, and manage roles/dependent aliases without private-data leakage. **Exit evidence:** two-user/two-household access matrix, invite expiry/replay/email match, owner-transfer atomicity, membership/account cap races, and area-switch cache clearing. **Handoff:** `WorkspaceAccess`/participant lookup interfaces, role matrix, scope/cache conventions, invitation event contracts, financial-exit port and schemas.

### M06 — Ledger foundation, accounts, and categories

**Read first:** existing transaction entity/repository and M02/M05 contracts; [data chapter](02-domain-and-data.md) financial tables/invariants. Prerequisite: M05. New backend `modules/ledger`, frontend `features/accounts`/`categories`.

**Update/create:** normalized financial account/category tables, immutable events/revisions/postings/report effects/links, composite ownership keys, usage counters/reservations, exact sign policy and stable transaction locks. Build a ledger command interface for atomic posting/correction/void groups, not direct repositories for each future feature. Add account creation/list/detail/rename/archive, signed opening positions, opening corrections and category management; account types include cash, bank, wallet and credit card.

Keep actual rows distinct from expected plans. Opening money does not become income. Retain referenced categories/accounts when archived and enforce safe opening-date boundaries. Preserve the source fixtures M20 needs; do not migrate an unknown live database now. Owns ACCOUNT-* and CATEGORY-*; reconciliation UI/API is M07.

**Expected outcome:** downstream features can create or reverse valid monetary effects atomically and query account position without inventing another balance model. **Exit evidence:** opening/card signs, exact reversals, same-workspace foreign keys, locked limits, archived references, correction history and money/date boundary tests. **Handoff:** `LedgerWriter`/position/read interfaces, event-kind rules, posting/reversal semantics, schema/index versions, category defaults and standard finance test fixtures.

### M07 — Transactions, transfers, refunds, and reconciliation

**Read first:** old transaction service/controller/DTOs and transaction forms/slice, M06 ledger contracts; API transaction/account sections. Prerequisite: M06. Owns TX-*, TRANSFER-*, OWNED-TRANSFER-*, REFUND-CREATE and RECONCILE-*.

**Update/create:** manual income/expense forms and APIs using account/category IDs and decimal strings; bounded filtered/cursor transaction lists; detail/history and available actions; explained corrections/void previews; partial refunds on their actual date; same-area transfers/card repayments; atomic personal↔freelance transfers; and statement-date reconciliation. Replace frontend Number/UTC-date conversions and immediate destructive-delete assumptions.

Compose event, postings, audit, command receipt and outbox in one database transaction. Treat unknown save results as retryable with the same key, use If-Match conflicts, and invalidate all affected accounts/reports. Expose reference-check hooks for household/invoice/recurring consumers; those modules must register their blocking/correction rules when introduced. No generic endpoint may bypass a specialized financial command.

**Expected outcome:** all solo manual finance operations are accurate, recoverable and explainable. **Exit evidence:** MONEY-01–06 and card/transfer/refund/reconciliation cases, stale edit, repeated save, rollback between transfer legs, foreign-account reference, filter/page behavior and mobile form failures. **Handoff:** reusable command DTOs/results, linked-resource policy registration, query filters, posting fixtures and UI invalidation tags.

### M08 — Reports, dashboard, and scoped search views

**Read first:** existing analytics service/DTOs, report slice, dashboard/charts, M07 query/ledger contracts. Prerequisite: M07. Owns REPORT-SUMMARY/CATEGORIES/TRENDS/OVERVIEW; freelance-specific report is M14.

**Update/create:** canonical SQL aggregate queries over signed/reversal-aware effects; explicit dates/account scope; income/consumption/cash/position definitions; category and trend reports; drill-down filters; separate-area overview; lazy accessible charts with table equivalents. Replace all-record browser aggregation and the net-worth label for period surplus. Align exact generated DTO names, eliminating the existing expense-total mismatch.

Define documented report contribution interfaces/views for household consumption (M11), settlements (M12), recurring expectations (M10) and freelance measures (M13/M14). Each consumer owns integration/regression evidence when it arrives. Do not fetch missing tables or fake an unimplemented provider; report implemented measures for available workflows until integrated qualification.

**Expected outcome:** totals reconcile to the records behind them and stay distinct from forecasts/receivables. **Exit evidence:** SQL/detail/export-ready query reconciliation, inclusive range/timezone cases, correction/refund effects, empty periods, scoped drill-down and bounded response/bundle size. **Handoff:** report formulas/projections, SQL/view owners, filter contract, extension points, query-plan fixtures and chart/table components.

### M09 — Monthly budgets

**Read first:** existing budget entity/service/form/slice and M07/M08 consumption queries. Prerequisites: M07/M08. Owns BUDGET-*.

**Update/create:** category-ID/month uniqueness, `YYYY-MM` transport, versioned create/update/delete, existing-spending inclusion, remaining/progress/reached/exceeded states, zero-limit behavior, refunds, and threshold-deduplication events in the outbox. Replace frontend numeric money and backend date ambiguity. Use workspace ownership for configuration and member access for shared views.

**Expected outcome:** category caps and progress agree with actual scoped consumption, including late-created budgets and corrections. **Exit evidence:** BUDGET-01/02, duplicate creation race, refund and category changes, permission checks, no divide-by-zero, and one event per threshold policy. **Handoff:** budget schema/query/service, crossing event contract consumed by M17, monthly fixtures and query-cache tags. M11/M14 must verify household/business-classification integration when their effects become available.

### M10 — Recurring rules and expected occurrences

**Read first:** existing recurringexpense/forecast code and M02 job/M07 command/M08 report contracts. Prerequisites: M07/M08. Owns RULE-* and OCCURRENCE-*.

**Update/create:** daily/weekly/monthly/yearly rules, explicit timezone/start/end/interval, pause/resume/stop and missed-date choice; versioned expected occurrences; unique rule/date generation; paid/received posting or linking, skip, reset and overdue views. Build BASIC templates first and a typed household-template adapter contract consumed and verified in M11. Rule creation and forecasts never create actual money automatically.

Replace view-only next-month forecasts with due-item screens and actual/expected report separation. Add calendar clamping, injected clocks, job catch-up/checkpointing and future-only schedule edits. An outcome reset detaches its actual event without deleting cash; further ledger correction is explicit.

**Expected outcome:** a recurring plan can be reviewed and resolved once without duplicate transactions. **Exit evidence:** TIME-01–03, pause/resume, leap/month-end/timezone changes, parallel posting and job restart, linked-event reset and reporting separation. **Handoff:** occurrence posting/link interface, template adapter contract, due-item events for M17, rule/occurrence schema, scheduling and deterministic clock fixtures.

### M11 — Shared expenses, private funding, and joint funds

**Read first:** M05 participants, M07 ledger commands, M08 reports, M09 budgets, M10 templates; household financial rules in [chapter 2](02-domain-and-data.md). Prerequisites: M05/M07/M08/M09/M10. Create `modules/household` and `features/household`. Owns HOUSE-*.

**Update/create, in order:**

1. Create payer/share/obligation tables with exact totals, historical responsible-adult assignment and deterministic paise rounding. Support equal, exact and percentage splits, multiple payers and joint-account funding.
2. Implement authoritative split preview, shared create/correct/refund effects, member balances, authorship/owner-correction rules, and clear sharing disclosure. A declared payer is not authorization to debit their private account.
3. Implement requester-only private funding read/link/unlink, reuse of imported/recorded payments, joint contributions, tracked/untracked dependent allowances and associated ledger guards. Preserve real cash when a private bridge is removed.
4. Add household templates to M10, shared consumption to M08, correct category budget effects to M09, and safe change notifications through the outbox. Wire corresponding frontend invalidation and per-member projections.

**Expected outcome:** one shared purchase has correct payer/beneficiary/obligation views, while each person's other finances remain private. **Exit evidence:** SPLIT-01–04/08–10, mixed joint funding, residual paise, archived participants, refund/correction deltas, no private bridge in shared DTO/report/history, and recurring shared posting once. **Handoff:** split calculator, obligation query/mutation policy, private-link interfaces, report projections, shared DTO redaction, participant/ledger guard registrations and fixtures for M12/M15/M18.

### M12 — Settlements, household history, and departure

**Read first:** M11 obligation/private-bridge contracts and M05 financial-exit port. Prerequisite: M11. Owns SETTLEMENT-*, MEMBER-REMOVE, MEMBER-LEAVE, MEMBER-STATEMENT and HISTORY-LIST.

**Update/create:** proposal/confirmation/dispute/cancellation and separately confirmed reversal records; stable locking and current-outstanding checks; suggestions clearly labeled as recording money moved elsewhere; optional own-private payment linkage; shared event/history views with actor/reason and correction notices. Wire all settlement screens and counterpart-only controls.

Complete membership removal/leave using zero-balance, pending-settlement and dependent-responsibility checks. Provide the requester's authorized departure statement before access ends. Preserve history; owner powers never substitute for another party's confirmation. Keep privacy deletion rules distinct from ordinary departure so M18 cannot trap personal data behind someone else's unpaid balance.

**Expected outcome:** adults settle/reverse accurately, understand shared changes and exit under published rules. **Exit evidence:** SPLIT-05–07, competing confirmations, owner-as-nonparty rejection, funding privacy, change-after-settlement balances, historical statement scope and immediate post-removal access rejection. **Handoff:** settlement state machine, exit eligibility interface, own-statement projection, complete household audit/redaction and purge dependencies.

### M13 — Clients, invoices, receipts, and withholding

**Read first:** M07 cash commands and linked-resource checks, M08 report definitions, freelance data/API sections. Prerequisites: M05/M07/M08. Create `modules/freelance`, `features/freelance`. Owns CLIENT-*, INVOICE-* and RECEIPT-*.

**Update/create:** clients and archive/reference rules; tracked invoice drafts/open/paid/overdue views; explained adjustments/voiding; new-versus-existing receipt commands; partial/multiple invoice allocations; dated withholding, including noncash-only receipts; visible unallocated advances; immutable allocation history and lock-protected cash/outstanding limits. Create clients/invoices/receipt-allocation screens with separate cash/withholding/outstanding fields.

Integrate actual cash and outstanding sections with M08 and prevent generic transaction edits from bypassing linked invoice allocations. A receipt selected from existing transactions changes allocation only. Define the claim-allocation interface for M14; do not expose reimbursement selection until claims exist. Create draft invoice/receipt retention contributions and source events for future reminders.

**Expected outcome:** the freelancer can explain an invoice balance and link actual receipts without duplicate cash or treating withholding as bank income. **Exit evidence:** INVOICE-01/02/04/05, duplicate command replay, invoice/reference uniqueness, adjustment limits, zero-cash withholding, receipt editing/link conflicts and client/workspace authorization. **Handoff:** invoice/receipt allocation services, authoritative outstanding/withholding projections, locking rules, linked-record guards, schema and fixtures consumed by M14/M15.

### M14 — Business classifications, recoveries, equipment, and tax worksheet

**Read first:** M13 receipt allocation, M09 budget definitions, M10 due-item contracts and M08 report extensions. Prerequisites: M09/M10/M13. Owns BUSINESS-CLASSIFY, CLAIM-*, EQUIPMENT-*, TAX-* and FREELANCE-REPORT.

**Update/create, in order:**

1. Add operating/reimbursable/equipment/personal/tax classification, business-use percentages, tax-review labels and auditable effect changes. Cash position remains unchanged by classification.
2. Add claims against actual paid costs, partial recovery, waiver and shared receipt-allocation limits. A rupee cannot be allocated to both invoice revenue and recovery. Cost refunds/corrections must respect claim dependencies.
3. Add equipment purchase linkage/share/disposal metadata and explicit proceeds handling; no automatic statutory depreciation.
4. Add April–March plans with nullable estimate until entered, actual tax-payment link/create/unlink, withholding totals, planned dates and due events. Planned payments do not reduce the actual planning gap.
5. Complete freelance report screens, separate totals/drill-downs, category-budget interactions and receipt integration with claims. Publish clear user-entered assumptions and review labels.

**Expected outcome:** freelancer reports distinguish income, receivables, costs, recoveries, equipment and tax planning. **Exit evidence:** INVOICE-03, TAX-01/02, mixed-use paise rounding, no duplicate recovery/tax cash, receipt/claim concurrency, worksheet year boundaries and missing-estimate behavior. **Handoff:** complete freelance read/export projections, allocation/classification guards, tax/due-item events and retention contributors. No tax-rate or legal-eligibility engine is delivered.

### M15 — CSV import and correction workflow

**Read first:** all financial command handoffs, M02 storage/job platform, technical import workflow and CSV contract. Prerequisites: M07/M09/M10/M12/M14. Create import components under `modules/dataexchange` and `features/imports`. Owns IMPORT-*.

**Update/create, in order:**

1. Implement bounded UTF-8 streaming parsing, encrypted upload, file digest, mapping, normalization and 24-hour raw/preview expiry. Enforce 5 MiB, 2,000 rows, column/cell limits and unambiguous date/sign/currency interpretation.
2. Add paged preview, row errors, duplicate/transfer candidates and explicit import/skip/link decisions. Household costs require payer/share enrichment; invoice receipt enrichment reuses M13 after import. No financial posting occurs before confirmation.
3. Implement versioned confirmation, capacity reservation, deterministic per-row/transfer-group keys, job checkpoints/retries/cancellation, exact per-row results and controlled partial completion. Call existing domain commands, never write directly around their policy.
4. Implement history, crash/reload status, expiry messaging and undo preview/execution. Only eligible unmodified created events can be voided automatically; linked pre-existing events remain untouched.
5. Integrate every affected report/budget/recurrence/household/freelance guard and cache update. Provide a downloadable generic template and examples in user guidance.

**Expected outcome:** each segment can safely import real-format synthetic statements, inspect exactly what changed, and recover from interruption. **Exit evidence:** maximum-size/malformed/multiline/encoding cases, repeated/legitimate duplicate files, transfer sides across files, import authorization changes, crash after row commit, partial cancellation, capacity release, linked-record undo protection, and ≤60-second preview under the agreed load. **Handoff:** mapping/parser schema, deterministic row receipts, job/expiry contracts, template, error codes, progress queries and representative CSV fixtures.

### M16 — Authorized exports and account archives

**Read first:** M15 dataexchange jobs/storage and all report/read-model handoffs. Prerequisite: M15. Extend `modules/dataexchange`; create `features/exports` and settings/data export flow. Owns EXPORT-*.

**Update/create:** selected-period workspace CSV exports, complete authorized account archive with scope manifest/data dictionaries, consistent database snapshots, bounded generation and encrypted files. Implement requester-only status/download with authorization rechecks at request, job execution and download. Escape formula-like text safely, preserve validated monetary fields, and expire files within 24 hours.

Account export requires recent authentication and includes only authorized private/shared scope. A shared export never exposes private funding identifiers. The frontend fetches an authorized download, handles expiry/revocation and releases temporary blob URLs. Export errors do not affect financial records.

**Expected outcome:** users can obtain accurate, understandable records and prepare for deletion. **Exit evidence:** totals against report/detail fixtures, concurrent changes during snapshot, revoked membership before download, tampered/expired object, formula payloads, full-history archive manifest and no public object URL. **Handoff:** export job/read/download contracts, CSV schema/dictionaries, encrypted object lifecycle, full-scope authorization checker and evidence for M18/M19.

### M17 — Notifications, support, and public guidance

**Read first:** M02 delivery/outbox contracts and events from M04/M05/M09/M10/M12/M14/M15/M16. Prerequisites: those modules. Extend `modules/notification` and platform support; create notification/settings/support/help views. Owns NOTICE-*, PREF-* and SUPPORT-CREATE.

**Update/create:** in-app notices/read state, user preferences, deduplicated budget/due/invoice/tax/shared-change notices and one optional daily email digest per user. Recheck membership/preferences before delivery and reserve provider quota for essential recovery/verification mail already implemented in M04. Persist retries/status without claiming provider acceptance means delivery or exactly-once email.

Implement a usable support queue and restricted operator review procedure, published two-business-day routine acknowledgment target, request-ID reporting and no sensitive attachments. Publish accurate import/transfer/split/receipt/help, limits, privacy/terms versions and service notices. Extend SERVICE-INFO from M02 with actual released capabilities/configuration. Do not add product-admin financial browsing or unimplemented footer/menu promises.

**Expected outcome:** users receive understandable, controllable reminders and can report problems through a working channel. **Exit evidence:** preference/timezone/one-digest/aggregate quota tests, revoked-member notice suppression, mail timeout/retry, essential-mail priority, support abuse controls and reachable accurate guidance. **Handoff:** notice event matrix, preference/delivery contracts, provider quota settings, support operations/retention procedure and published-content version paths.

### M18 — Privacy, deletion, closure, and retention

**Read first:** every implemented module's purge contributor, M12 departure rules, M16 archive and M17 public policies. Prerequisites: M12/M16/M17. Create `modules/privacy`, account-deletion and workspace-closure settings. Owns PRIVACY-PREVIEW, PRIVACY-DELETE, PRIVACY-STATUS and WS-CLOSE.

**Update/create:** export-first disclosure, recent authentication, owner-transfer/sole-owner closure resolution, immediate session revocation, durable purge deadlines and independent deletion suppression manifest. Assemble and test each module's purge/anonymization behavior: private areas, tokens/sessions, bridges, files, jobs, notices/support and shared identity references. Shared amounts are preserved only as specified; deletion must not fabricate a settlement or retain private data indefinitely because of debt.

Implement user closure/inactive-household schedules, raw-file/export/log/token/support retention, backup-policy integration and deadline alerts. Review identifying free text as well as actor IDs. Write/verify tombstones before reporting purge completion. Create restore reconciliation that reapplies suppression, expires temporary content, revokes restored sessions/tokens and suppresses stale deliveries; M19 tests it with off-host backups.

**Expected outcome:** published data-control promises have executable workflows and bounded failure recovery. **Exit evidence:** deletion across all three areas, immediate access loss, shared/private redaction, sole-owner and debtor cases, job retry/deadline behavior, expired files, tombstone write failure and a synthetic old-snapshot restore suppression test. **Handoff:** complete retention inventory, purge contributors/orchestrator, manifest format/keys/access, restore-hook invocation and deadline metrics.

### M19 — Deployment, observability, and recovery

**Owner-approved execution scope (December 2026):** prepare and verify locally in containers; the available domain/server/Cloudflare account must remain untouched. Local M19 completion uses synthetic HTTPS, isolated volumes/providers, delivered local alerts and actual restore/rollback drills. Real-domain/provider, host-loss/encryption, remote backup scheduling/manifest replication, cost and external alert gates below remain mandatory pre-launch work in M21/M22; local completion does not satisfy them. See the [M19 handoff](module-status.md#m19--implementation-and-verification-handoff).

**Read first:** existing containers/hosting configuration, M01 CI, M02 config/storage/metrics and M18 restore hook; [operations chapter](07-delivery-and-operations.md). Prerequisites: M02/M03/M18.

**Update/create, in order:**

1. Complete non-root pinned container images, `.dockerignore`, local/prod Compose, encrypted data-volume procedure, proxy/TLS, network isolation, secret mounts and separate migration/runtime roles. Frontend remains separately deployable with public runtime config and valid static routing/cache/security headers.
2. Finish independent release pipelines, contract compatibility, SBOM/dependency/image scanning, artifact promotion and image/config rollback. A backend Docker build skipping tests cannot substitute for a verified CI artifact.
3. Implement dashboards/alerts, external probes, request/job/import/backup/retention metrics, log redaction/rotation, bundle budgets and quota/cost forecasts. Verify alert delivery, not just dashboard existence.
4. Implement encrypted off-host consistent backups, safe restic forget/prune, key recovery, full restoration with M18 suppression and financial control totals. Rehearse host reboot/unlock and actual RPO/RTO.
5. Recheck actual provider SKU/region/fees/quotas against ₹4,000 and record infrastructure/operator access prerequisites. Prepare all manifests and evidence before any spending/production action; unresolved provider/domain/access facts block the relevant deployment step, not independent code work.

**Expected outcome:** a production-like synthetic environment demonstrates independent deployment, fault visibility and recoverability. **Exit evidence:** real-domain cookie/CORS/TLS checks, isolated ports/roles, independent rollback, simulated alert failures, encrypted off-host restore ≤24-hour RPO/≤8-hour RTO, retention and total cost records. **Handoff:** exact environment URLs/config revisions, artifact digests, scripts/runbooks, dashboards/alerts, backup/key locations by reference (no secrets), restore evidence, operator responsibility and release entry points.

### M20 — Legacy migration rehearsal and runtime retirement

**Read first:** M01 legacy fixtures, M07/M09/M10 target semantics, M19 restore/deploy procedures and technical migration chapter. Prerequisites: M07/M09/M10/M19.

**Update/create:** deterministic transformation tooling with ID/category mappings, per-user control totals and exception reports. Preserve UUID ownership where appropriate, create private personal workspaces and an explicitly reconstructed Unassigned legacy account, normalize budget months/categories and preserve recurrence meaning. Never invent bank balances or make private history shared. Rehearse against an isolated restored copy or synthetic legacy fixture; actual-data preservation/reset requires a known documented decision before any destructive action.

Remove remaining legacy controllers/services/DTOs, JWT/Axios/thunk consumers, unused React Query and obsolete config paths only after target replacements pass. Retain migration fixtures, not duplicate exposed runtime APIs. Scan references/imports/routes/dependencies and verify current/prior supported target frontend contracts. Capture write-freeze, final-backup, conversion, verification and rollback-before-new-writes procedures; after new writes, recovery must preserve/reconcile them.

**Expected outcome:** target runtime has one implementation for each capability, and old data can be accounted for through a rehearsed transition. **Exit evidence:** counts/sums/dates/password compatibility, exception quarantine, no cross-user leakage, idempotent conversion/resume where supported, clean target builds and an explicit rollback boundary. **Handoff:** approved migration package/digests, source/target schema assumptions, mapping/exception reports, legacy retirement inventory and cutover commands. Actual production cutover belongs to M22, after qualification.

### M21 — Integrated release qualification

**Read first:** all DONE handoffs and [verification gates](08-verification-and-migration.md). Prerequisite: M20, which transitively requires every feature/foundation module. This module creates release evidence rather than discovering missing core behavior late.

**Update/create:** end-to-end evidence across all 44 functional and 18 non-functional requirements, all 144 planned operations and all roles; integrated financial fixture/regression runs; vulnerability/manual access assessment; mobile/keyboard/assistive checks; maximum CSV, 20 simultaneous-user and 10,000-event workload evidence; route/chunk size and end-user latency measurements; job/provider/disk/DB failure drills; independent deployment/rollback and restoration with deletion suppression; truthful policy/support/limits review and 4-of-5 representative user trials covering all segments.

Record exact commit/artifacts/schema/contracts, hardware/network, sample counts, errors and limitations. When a defect requires changes, reopen the affected module evidence and rerun its consumers; do not waive wrong totals, data loss or unauthorized access to finish this stage. Document external facts such as actual service costs and operator availability, not optimistic placeholders.

**Expected outcome:** a release candidate is either evidence-backed or explicitly blocked with named defects. **Exit evidence:** every specified gate passes and no release-blocking defect remains. **Handoff:** immutable candidate/artifact references, requirement-to-test index, security/performance/restore reports, trial results and go/no-go checklist for M22.

### M22 — Controlled launch and operational handoff

**Read first:** M21 release evidence, M19 deployment/operations, M20 cutover package and ledger external prerequisites. Prerequisite: M21.

**Update/create:** verify final provider/domain/secrets/MFA/backup/support readiness, apply the rehearsed maintenance/cutover process if existing live data must move, promote the exact tested backend/frontend artifacts independently, run post-deploy financial/security smoke tests, and enable controlled registration up to 100 users. Confirm current/prior frontend compatibility, error/latency/backup/retention/quota alerts and user-visible service information.

Record the launch revision, deployment/config/schema versions, responsible operator, rollback/incident contacts, access/recovery references and maintenance cadence. Establish the first-30-day usage baseline without inventing a retention guarantee. Do not mark launch complete before traffic/alerts/backup checks are observed. Later monitoring and maintenance remain recurring operating responsibilities; completion does not mean future operations are finished.

**Expected outcome:** a controlled free public service has verified behavior and an actionable operating handoff within the agreed budget. **Exit evidence:** production smoke results, first successful scheduled backup/alert checks, registered-user gate, actual cost/quota configuration and accessible support/service policies. **Handoff:** release record and ongoing operations checklist; future enhancements start from this measured baseline, with bank synchronization still outside release one.

## 5. API ownership and integration obligations

The complete request/response contract remains in [chapter 3](03-api-contract.md). This table assigns every target operation to one primary implementation module; consumers extend it through documented interfaces and regression tests. A wildcard means exactly the matching operation IDs in that catalog, not permission to invent additional endpoints.

| Primary owner | Operations |
| --- | --- |
| M02 | SERVICE-INFO |
| M04 | AUTH-*, PROFILE-* |
| M05 | WS-LIST, WS-CREATE, WS-GET, WS-UPDATE, MEMBER-LIST, INVITE-*, OWNER-TRANSFER, DEPENDENT-* |
| M06 | ACCOUNT-*, CATEGORY-* |
| M07 | RECONCILE-*, TX-*, REFUND-CREATE, TRANSFER-*, OWNED-TRANSFER-* |
| M08 | REPORT-* |
| M09 | BUDGET-* |
| M10 | RULE-*, OCCURRENCE-* |
| M11 | HOUSE-* |
| M12 | SETTLEMENT-*, MEMBER-REMOVE, MEMBER-LEAVE, MEMBER-STATEMENT, HISTORY-LIST |
| M13 | CLIENT-*, INVOICE-*, RECEIPT-* |
| M14 | BUSINESS-CLASSIFY, CLAIM-*, EQUIPMENT-*, TAX-*, FREELANCE-REPORT |
| M15 | IMPORT-* |
| M16 | EXPORT-* |
| M17 | NOTICE-*, PREF-*, SUPPORT-CREATE |
| M18 | PRIVACY-*, WS-CLOSE |

Explicit cross-module completion work:

| Later module | Earlier contract it must integrate and reverify |
| --- | --- |
| M04/M05 | Identity/workspace constraints and current authorization for platform command/job/audit records |
| M10 | Actual/expected reporting and generic transaction linkage guards |
| M11 | Household recurring templates, personal-share/shared reports, budgets, participant history and private funding guards |
| M12 | Post-settlement corrections/refunds, membership exit, private settlement funding and history redaction |
| M13/M14 | Receipt reuse, invoice/claim/tax link blockers, exact report/classification effects, budget and due-item integration |
| M15 | Every manual command's authorization, financial effects, idempotency and linked-record protections through imports |
| M16 | Every report's definitions/visibility in exported snapshots and account archives |
| M17 | All committed domain events delivered under current membership/preferences and bounded quota |
| M18 | All implemented tables/files/jobs/identities included in purge/retention and restore suppression |
| M19–M22 | Independent release compatibility, safe migration/recovery, measured cost/capacity and complete acceptance evidence |

## 6. Requirement ownership

This is a planning responsibility map, not a claim of passing tests. Detailed acceptance cases remain in technical chapter 8. M21 verifies the combined evidence; M22 verifies live readiness.

| Product requirements | Primary delivery responsibility | Required integrations |
| --- | --- | --- |
| FR-01, FR-02, FR-03 | M04 | M02 email/jobs; M03 shell/cache |
| FR-04 | M05 | M04 identity; M03 route scope |
| FR-05 | M04, M05 | M06–M14 money/date/report consistency |
| FR-06 | M06 | M07 archive/posting behavior |
| FR-07 | M06, M07 | Opening, correction and reconciliation agree |
| FR-08 | M07 | M11–M14 specialized correction guards |
| FR-09 | M06 | M08/M09/M14 category projections |
| FR-10, FR-11, FR-12 | M07 | M08 reports; M11/M12 shared refunds |
| FR-13, FR-14, FR-15, FR-16, FR-17 | M15 | All domain commands and job/storage policies |
| FR-18 | M16 | All authorized report scopes |
| FR-19 | M09 | M07/M08 consumption |
| FR-20 | M09, M17 | Threshold events and preferences/delivery |
| FR-21 | M08 | M10–M14 projections; M16 exports |
| FR-22 | M08, M10, M12, M13, M14 | Actual/expected/outstanding separation |
| FR-23, FR-24 | M10 | M11 household templates; M07 actual linking |
| FR-25 | M17 | M04 essential mail; domain reminder events |
| FR-26 | M05, M12 | Ownership/invitation setup and financial exit |
| FR-27, FR-28, FR-29 | M11 | M05 authorization; M16/M18 privacy surfaces |
| FR-30 | M12 | M11 current obligations/private funding |
| FR-31 | M11 | M06/M07 postings, dependent responsibility |
| FR-32 | M12 | M05/M11 history; M18 pseudonymization |
| FR-33 | M14 | M07/M08 classification/report effects |
| FR-34, FR-35, FR-36 | M13 | M14 claims/tax; M15 imported receipt reuse |
| FR-37, FR-38, FR-39, FR-40 | M14 | M13 allocations; M16 exports; M17 reminders |
| FR-41, FR-42 | M17 | Each feature supplies accurate guidance/error explanations |
| FR-43 | M16, M18 | M12 shared obligations; M19 restoration |
| FR-44 | M17 | M02 actual service info; M19/M22 deployed truth |

| Quality requirements | Implementation responsibility and final gate |
| --- | --- |
| NFR-01 | M02 exact types; M06–M16 financial invariants; M21 cross-surface reconciliation |
| NFR-02 | M04/M05 policy; every feature's resource tests; M21 complete access matrix |
| NFR-03 | M04 authentication lifecycle; M21 browser/security regression |
| NFR-04 | M02 encryption/secret interfaces; M04 sessions; M18 deletion; M19 host/backup proof |
| NFR-05 | M03 interaction patterns and all feature forms; M21 representative trials |
| NFR-06 | M03 accessible shell and each feature; M21 manual/device assessment |
| NFR-07 | M07/M08 bounded queries, each feature budgets; M19 metrics; M21 measured latency |
| NFR-08 | M15 streaming/preview; M21 maximum mixed-load validation |
| NFR-09 | M19 availability/probes/recovery; M22 live observation and ongoing reporting |
| NFR-10 | M18 restore suppression; M19/M21 verified off-host restoration |
| NFR-11 | M02 command/job primitives; every financial module; M21 fault injection |
| NFR-12 | M05/M06 capacity enforcement; M15 import reservations; M21 load; M22 registration gate |
| NFR-13 | M02 instrumentation; M17 support; M19 alerts/runbooks; M22 operator handoff |
| NFR-14 | M01 checks; each module acceptance; M21 release blockers and evidence |
| NFR-15 | M01/M03 separate builds/config; M19 independent deploy/rollback; M20 compatibility |
| NFR-16 | M03 lazy-loading/bundle checks; feature budgets; M21 measured route performance |
| NFR-17 | Every module's purge contract; M15/M16 expiry; M18 orchestration; M19 backup expiry |
| NFR-18 | M02/M17 quotas; M19 actual cost review; M22 controlled capacity and spend |

## 7. Handoff and scope-change rules

The [status file](module-status.md) is a maintained engineering memory, not a second requirements specification. Update it after each accepted module and whenever a prerequisite's contract changes. Preserve evidence for previous work and explicitly supersede stale entries. Record current code paths after moves so later modules do not search old paths.

Never mark a module DONE with missing required tests, a stubbed dependency, unresolved money/privacy/data-loss defects, or a promised future handoff. Record partial progress, completed substeps, exact blockers and the next safe action instead. Provider access or live-data discovery should block only dependent environment actions while independent implementation proceeds.

If implementation reveals an ambiguity in the target specification, resolve it explicitly in the relevant technical chapter, add a decision entry and affected-consumer list, then implement/test it. This plan refines delivery order; it does not authorize expanding into bank sync, multi-currency, automated statutory tax, paid features, or unbudgeted infrastructure.

| Version | Date | Change |
| --- | --- | --- |
| 1.0 | 30 October 2026 | Initial M00–M22 plan, current-source disposition, dependencies, per-module outcomes/gates/handoffs, complete API and requirement ownership |
