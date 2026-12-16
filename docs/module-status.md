# Module Status and Handoffs

Version: 1.20.1

Last updated: 13 December 2026

Purpose: the first reference for continuing development. Read this file before analyzing project files, then use the relevant entry in the [Implementation Plan](implementation-plan.md). Product behavior remains authoritative in the [product requirements](product-requirements.md) and [technical specification](technical-specification.md).

**Repository update preference (26 November 2026):** after successfully completing each module, commit and push its implementation, tests and documentation to GitHub. Preserve all existing work, keep unrelated local files separate, and use a review branch/PR when appropriate. The user has authorized keeping the repository updated and merging compatible dependency PRs after verification; do not bypass failed checks, force-push shared history or bundle unverified major toolchain migrations into module completion.

## 1. Current dispatch

**Restart behavior, 15 December 2026.** [V21](ubuntu-vps-deployment.md#restarts-and-restores) supersedes the M18 startup policy below. Ordinary API restarts preserve live access. The database restore procedure invalidates it once per recovery. Existing deployments require the V21 migration and updated backup procedure.

**Deployment guide, 15 December 2026.** The [Ubuntu VPS instructions](ubuntu-vps-deployment.md) describe a restricted first installation using both release images. Production [registration](ubuntu-vps-deployment.md#enable-or-disable-user-registration) now uses `REGISTRATION_OPEN` and defaults to closed. The 100-account limit and the M21 release decision remain in place. No hosted deployment was performed.

| Item | Current recorded fact |
| --- | --- |
| Latest implemented delivery module | M20 — legacy migration rehearsal and runtime retirement, **local synthetic scope** |
| Completed implementation modules | M01–M20 implemented and verified within their recorded scope. M19 hosted qualification is explicitly deferred; historical M01–M14 review records remain unchanged. |
| Active implementation module | M21 — integrated release qualification (IN_PROGRESS) |
| Next module | M22 — controlled launch and operational handoff, blocked pending M21 acceptance |
| M21 prerequisites | M20 handoff and the transitive completed feature/operations handoffs. Start with the [M20 handoff](#m20--implementation-and-verification-handoff) and [M21 plan](implementation-plan.md#m21--integrated-release-qualification). |
| Original planning baseline | `ee7f0f76508a8d816a8b4ef1cc0af9fc0af48dda` |
| Accepted application baseline | M20 implementation `3e65d3af9f0ca088821ecb0004bc8b30f3c107a0`, based on M19 merge `f52410e33820908cbf1321a1ebb9ee01fc2e92eb`. [PR #33](https://github.com/pkr-9/personal-finance-tracker/pull/33) records final exact-head checks and repository closeout. |
| Verification performed for planning | Targeted source, documentation, dependency, API and requirement checks |
| Application verification | [Current M21 candidate](m21-scale.md#search-correction-candidate) `501578c` passed 398 backend tests, 15 coverage gates, 77 frontend unit tests, 196 browser tests, 52 operations tests and the 27,981-action local workload. The [M20 baseline](m20-verification.md) records migration and replay. |
| Live data / deployed environment | Local synthetic test data only. No public deployment verified. |
| Production readiness | Local M19/M20 acceptance is complete. Hosted/off-host transport and recovery, actual cost/provider qualification, real-data/eligibility decisions and public cutover remain mandatory M21/M22 gates. |

**Next concrete action.** Read the [release review](m21-release-review.md) and [M21 record](#m21--integrated-release-qualification). The corrected local workload is complete. Keep the six unrelated files, private contexts, keys, packages and manifests separate. Preserve the verified images. The local-container-only direction still applies.

**Documentation handoff, 13 December.** Start at the [index](README.md), [shareable overview](project-overview.md) or [implemented system](system-walkthrough.md). All Markdown now lives directly in `docs/`. The [dependency review](dependency-review-2026-12-13.md) records open PRs separately from the local M21 results in `c606fb8`. No new release qualification is claimed for this reorganization.

## 2. Module register

Status is about the target module's acceptance conditions. Existing similarly named files do not change these statuses. Required modules are the direct dependencies; their own dependencies also apply.

| ID | Module | Status | Required modules | Evidence / next action |
| --- | --- | --- | --- | --- |
| [M00](implementation-plan.md#m00--documentation-and-source-baseline) | Documentation and source baseline | DONE | None | See completed handoff below; documentation only |
| [M01](implementation-plan.md#m01--reproducible-toolchain-and-verification-foundation) | Reproducible toolchain and verification foundation | IN_REVIEW | [M00](implementation-plan.md#m00--documentation-and-source-baseline) | Implementation/local checks pass; hosted workflow results remain unrun. See review handoff/evidence |
| [M02](implementation-plan.md#m02--backend-platform-and-durable-infrastructure) | Backend platform and durable infrastructure | IN_REVIEW | [M01](implementation-plan.md#m01--reproducible-toolchain-and-verification-foundation) | Implementation and local acceptance pass; final source handoff recorded below; hosted review remains open |
| [M03](implementation-plan.md#m03--frontend-application-and-api-foundation) | Frontend application and API foundation | IN_REVIEW | M01, M02 | Implementation/local acceptance pass; consume handoff and evidence below; hosted CI pending |
| [M04](implementation-plan.md#m04--identity-sessions-and-account-security) | Identity, sessions, and account security | IN_REVIEW | M02, M03 | Implementation and local checks pass; consume identity handoff and evidence; hosted CI pending |
| [M05](implementation-plan.md#m05--workspaces-roles-and-membership-setup) | Workspaces, roles, and membership setup | IN_REVIEW | [M04](implementation-plan.md#m04--identity-sessions-and-account-security) | Implementation and local checks pass; consume workspace handoff and evidence; hosted CI pending |
| [M06](implementation-plan.md#m06--ledger-foundation-accounts-and-categories) | Ledger foundation, accounts, and categories | IN_REVIEW | [M05](implementation-plan.md#m05--workspaces-roles-and-membership-setup) | Implementation/local verification complete; consume ledger handoff/evidence; hosted CI pending |
| [M07](implementation-plan.md#m07--transactions-transfers-refunds-and-reconciliation) | Transactions, transfers, refunds, and reconciliation | IN_REVIEW | [M06](implementation-plan.md#m06--ledger-foundation-accounts-and-categories) | Implementation/local verification complete; consume transaction handoff/evidence; hosted CI pending |
| [M08](implementation-plan.md#m08--reports-dashboard-and-scoped-search-views) | Reports, dashboard, and scoped search views | IN_REVIEW | [M07](implementation-plan.md#m07--transactions-transfers-refunds-and-reconciliation) | Implementation/local verification complete; consume report handoff/evidence; hosted CI pending |
| [M09](implementation-plan.md#m09--monthly-budgets) | Monthly budgets | IN_REVIEW | M07, M08 | Implementation/local verification complete; consume budget handoff/evidence; hosted CI pending |
| [M10](implementation-plan.md#m10--recurring-rules-and-expected-occurrences) | Recurring rules and expected occurrences | IN_REVIEW | M07, M08 | Implementation/local verification complete; consume recurrence handoff/evidence; hosted CI pending |
| [M11](implementation-plan.md#m11--shared-expenses-private-funding-and-joint-funds) | Shared expenses, private funding, and joint funds | IN_REVIEW | M05, M07, M08, M09, M10 | Local implementation verified. Hosted CI/review pending. See [household contracts](household.md) and [evidence](m11-verification.md) |
| [M12](implementation-plan.md#m12--settlements-household-history-and-departure) | Settlements, household history, and departure | IN_REVIEW | [M11](implementation-plan.md#m11--shared-expenses-private-funding-and-joint-funds) | Local acceptance checks passed. Hosted CI/review pending. See the [settlement handoff](settlements.md) and [verification record](m12-verification.md). |
| [M13](implementation-plan.md#m13--clients-invoices-receipts-and-withholding) | Clients, invoices, receipts, and withholding | IN_REVIEW | M05, M07, M08 | Local packaged client, invoice and receipt workflow passed. See the [handoff](freelance-receivables.md) and [verification](m13-verification.md). |
| [M14](implementation-plan.md#m14--business-classifications-recoveries-equipment-and-tax-worksheet) | Business classifications, recoveries, equipment, and tax worksheet | IN_REVIEW | M09, M10, M13 | Local acceptance passed; hosted CI/review pending. See [handoff](freelance-business.md) and [evidence](m14-verification.md) |
| [M15](implementation-plan.md#m15--csv-import-and-correction-workflow) | CSV import and correction workflow | DONE | M07, M09, M10, M12, M14 | Local and hosted acceptance passed; merged through PR #16. See [guide](imports.md), [verification](m15-verification.md) and [repository update](repository-sync-2026-11-27.md) |
| [M16](implementation-plan.md#m16--authorized-exports-and-account-archives) | Authorized exports and account archives | DONE | [M15](implementation-plan.md#m15--csv-import-and-correction-workflow) | Local and hosted acceptance passed; [PR #18](https://github.com/pkr-9/personal-finance-tracker/pull/18), [guide](exports.md), [evidence](m16-verification.md) |
| [M17](implementation-plan.md#m17--notifications-support-and-public-guidance) | Notifications, support, and public guidance | DONE | M04, M05, M09, M10, M12, M14, M15, M16 | Local and hosted acceptance passed; [PR #29](https://github.com/pkr-9/personal-finance-tracker/pull/29), [guide](notifications.md), [evidence](m17-verification.md), [handoff](#m17--implementation-and-verification-handoff) |
| [M18](implementation-plan.md#m18--privacy-deletion-closure-and-retention) | Privacy, deletion, closure, and retention | DONE | M12, M16, M17 | Local, hosted and actual snapshot-recovery acceptance passed; [PR #30](https://github.com/pkr-9/personal-finance-tracker/pull/30), [guide](privacy-retention.md), [evidence](m18-verification.md), [handoff](#m18--implementation-and-verification-handoff) |
| [M19](implementation-plan.md#m19--deployment-observability-and-recovery) | Deployment, observability, and recovery | DONE (local scope) | M02, M03, M18 | [Handoff](#m19--implementation-and-verification-handoff), [runbook](deployment-operations.md), [evidence](m19-verification.md), [PR #32](https://github.com/pkr-9/personal-finance-tracker/pull/32); hosted launch gates deferred by owner |
| [M20](implementation-plan.md#m20--legacy-migration-rehearsal-and-runtime-retirement) | Legacy migration rehearsal and runtime retirement | DONE | M07, M09, M10, M19 | Verified deterministic conversion, quarantine/controls, atomic replay, packaged rehearsal, runtime retirement and explicit cutover boundary; see handoff/evidence |
| [M21](implementation-plan.md#m21--integrated-release-qualification) | Integrated release qualification | IN_PROGRESS | [M20](implementation-plan.md#m20--legacy-migration-rehearsal-and-runtime-retirement) | [Release decision](m21-release-review.md), [local results](m21-scale.md#final-local-workload-on-13-december) and [qualification index](m21-coverage.md). Public release remains on hold. |
| [M22](implementation-plan.md#m22--controlled-launch-and-operational-handoff) | Controlled launch and operational handoff | NOT_STARTED | [M21](implementation-plan.md#m21--integrated-release-qualification) | Promote tested release only after environment/live-data gates |

### Status meanings

| Status | Meaning |
| --- | --- |
| NOT_STARTED | No accepted target implementation; earlier legacy code may exist |
| READY | Required handoffs verified and no known blocker prevents starting the module |
| IN_PROGRESS | Work started; record completed substeps and the next action |
| BLOCKED | A specific missing prerequisite/access/decision prevents the remaining work; record evidence and what can still proceed |
| IN_REVIEW | Implementation prepared, but required acceptance/review evidence is incomplete |
| DONE | All scoped acceptance conditions passed and a usable completion handoff is recorded |
| NEEDS_REVALIDATION | A change to code, schema, contract or environment invalidates prior evidence; affected consumers cannot assume it still passes |

Do not substitute a percentage for evidence. When a module has several substeps, list their statuses inside its work record and keep the parent incomplete until every required substep is accepted. A DONE module can need revalidation later; preserve its previous handoff as superseded evidence instead of erasing history.

## 3. Minimal context protocol for the next session

1. Read Current dispatch and the next module's register row. Read its detailed plan entry and the completed handoffs for direct prerequisites; follow transitive handoffs only if a referenced contract is needed.

2. Run `git status --short` and inspect the current revision. Compare relevant paths against the handoff's verified revision using `git diff <verified-revision> -- <relevant-paths>`. Inspect untracked files reported by status separately. Preserve unrelated user changes.

3. If prerequisite interfaces/schema/configuration did not change and their evidence is complete, use that handoff. Read the implementation entry points and affected tests, not every directory again.

4. If paths are missing, interfaces changed, evidence is absent, or a relevant regression fails, mark the affected prerequisite NEEDS_REVALIDATION and perform a focused review. Expand to broader analysis only for a demonstrated cross-cutting issue or an unknown baseline.

5. Record module start, chosen substep and next action here. At interruption/end, leave exact remaining work and latest test outcomes so another session can continue without reconstructing the whole conversation.

6. On completion, update the module row, add the full handoff, update contract/requirement coverage and list newly ready consumers. Use actual paths/revisions and executed results; label planned commands and unrun tests explicitly.

### M01 read set

Start with these existing artifacts and the M00 handoff:

- [Frontend manifest](../finance-tracker-react/package.json), [lockfile](../finance-tracker-react/package-lock.json), [Vite config](../finance-tracker-react/vite.config.ts), TS/ESLint configuration in the same folder.

- [Backend manifest](../finance-tracker-springboot/pom.xml), [application configuration](../finance-tracker-springboot/src/main/resources/application.yml), [legacy schema](../finance-tracker-springboot/src/test/resources/fixtures/legacy/schema.sql). Inspect secret names/connection destinations safely; never copy secret values into this ledger.

- [Frontend container](../finance-tracker-react/Dockerfile) and [backend container](../finance-tracker-springboot/Dockerfile).

- [Selected stack and target structure](01-stack-and-architecture.md), [verification/migration policy](08-verification-and-migration.md), and M01's plan entry.

Capture characterization tests only around the source entry points in the baseline map below. Existing `node_modules/` or `target/` artifacts are not proof of a reproducible build. There was no Maven wrapper, `.github` workflow directory, frontend test script, or application test file found in the baseline inventory; recheck these specific paths if another change lands before M01 starts.

## 4. Baseline facts and migration risks

These are static observations at the inspection revision, not executed production findings. They prevent repeated discovery and identify the appropriate module owner. Refresh a row only if its referenced source changes or a focused test adds evidence.

| ID | Verified source fact | Relevant entry point(s) | Target owner |
| --- | --- | --- | --- |
| B01 | Frontend scripts are dev/build/lint/preview; backend declares test dependencies and JaCoCo but no test suite/wrapper was found | `finance-tracker-react/package.json`; `finance-tracker-springboot/pom.xml`; source inventory | M01 |
| B02 | Frontend stores JWT in localStorage; API origin is hardcoded; active Redux store uses thunks rather than the separate apiSlice | `src/store/slices/authSlice.ts`, `src/api/axios.ts`, `src/api/apiSlice.ts`, `src/store/index.ts` in frontend | M03, M04 |
| B03 | Backend JWT subject is username; SecurityConfig uses STATELESS and disables CSRF | Backend `core/security/jwt/JwtProvider.java`, `core/config/SecurityConfig.java` | M04 |
| B04 | User service can change username/password and directly deletes the user; recovery screens call paths with no matching recovery controller in the source inventory | Backend `modules/user/service/impl/UserServiceImpl.java`; frontend auth pages | M04, M18 |
| B05 | Transaction service checks username ownership, updates rows and physically deletes records; backend uses BigDecimal but frontend transaction type uses number and category string | Backend `modules/transaction/service/impl/TransactionServiceImpl.java`; frontend `features/transactions/types.ts`/forms | M06, M07 |
| B06 | Budget request uses YearMonth; persistence/response use LocalDate month; frontend form uses month input and Number conversion, closes on submission before authoritative success | Backend budget DTO/entity; frontend `features/budgets/components/BudgetForm.tsx` | M09 |
| B07 | Monthly analytics loads transactions and aggregates in Java; backend totalExpenses differs from frontend totalExpense; dashboard uses netWorth for income minus expense | Backend analytics service/DTO; frontend `store/slices/reportSlice.ts`, dashboard/charts | M08 |
| B08 | Recurring service supports create/list/delete with weekly/monthly rules; analytics forecasts next month; no durable occurrences were found | Backend `modules/recurringexpense`, `modules/analytics/service/impl/AnalyticsServiceImpl.java` | M10 |
| B09 | Active Layout sign-out button has no handler and mobile opener is inside commented header; Header has separate behavior | Frontend `components/layout/Layout.tsx`, `Header.tsx`, `routes/routes.tsx` | M03, M04 |
| B10 | Backend enables show-sql and ddl-auto update; backend Dockerfile packages with -DskipTests; frontend image uses Node 20 | Application configuration and Dockerfiles | M01, M02, M19 |
| B11 | No workspace/household/invoice/CSV/export/job/privacy target module implementation was found | Current application source tree compared to technical architecture | M02, M05, M11–M18 |
| B12 | Only repository source/configuration was inspected; current remote deployment, actual database records, costs and cloud access remain unknown | No live provider/API/database inspection performed | M01 inventory, M19, M20, M22 |

Target requirements replace some existing behavior intentionally: immediate hard deletion becomes explained correction/purge, username ownership becomes UUID ownership, browser JWT becomes revocable sessions, free-text categories become stable IDs, and numeric money becomes exact strings. Characterization fixtures preserve knowledge of the old system; they must not force the new system to retain a known unsafe or incorrect behavior.

## 5. Completed handoffs

### M00 — Completed documentation and source baseline

- **Status/date:** DONE, 30 October 2026; documentation-only module.

- **Source revision:** `ee7f0f76508a8d816a8b4ef1cc0af9fc0af48dda`; planning files created afterward in the working tree. Record their eventual commit when available; do not invent one.

- **Delivered:** [finalized product baseline](product-requirements.md), [eight-chapter technical baseline](technical-specification.md), [ordered implementation plan](implementation-plan.md), this register and source/prerequisite map.

- **Reusable decisions:** three user segments; manual/CSV first release; future bank sync; INR/English/India focus; approximate ₹4,000 operating envelope; modular monolith + independent SPA; PostgreSQL source of truth; UUID ownership; secure opaque sessions; exact money/postings; explicit privacy and recovery rules.

- **Coverage:** 22 implementation modules after M00; 142 target operations assigned to primary owners; all 44 functional and 18 non-functional requirements assigned for delivery/verification.

- **Evidence:** static targeted review of manifests, source inventory, auth/security, transaction/user/analytics/recurring services, active frontend store/API/routes/layout/forms and Dockerfiles; documentation consistency checks. Application tests/builds were not executed in this task.

- **Documentation validation result:** PASS on 30 October 2026: M00–M22 detail/register consistency; matching plan/status dependencies; no dependency cycles; M22 transitively depends on every preceding module; 142 operations each have exactly one primary owner; all 44 FR and 18 NFR IDs covered; local document links/anchors, table widths and code fences checked. This result validates planning artifacts, not application behavior.

- **Available application contracts/migrations:** none accepted under the target plan yet. Named target interfaces in the plan are proposed contracts, not classes already present.

- **Known limitations:** no verified live database/deployment/toolchain capacity; no application module is DONE; no provider purchase or production migration authorized by a status label.

- **Next consumer:** M01. Use its read set above; establish runnable isolated tests/builds and record actual outcomes before downstream development.

There are no completed application-module handoffs yet. Add them below as modules pass their gates; do not prefill future work as if completed.

### M01 — Implementation and local verification complete; hosted review pending

- **Status/date:** IN_REVIEW, 30 October 2026. All authored local acceptance checks pass. The remaining acceptance condition is actual hosted CI results; no commit, push or deployment was requested or performed.

- **Working-tree identity:** `node scripts/source-fingerprint.mjs` reports `5de214e050a7119c3123f05be38b3cc0981c01ced355925a04d93496bc0d1016` across 169 source/configuration files. It excludes local secrets, build/cache directories and this documentation. This is the archived M01 boundary before M02 changes; current source intentionally differs. Compare it before assuming the recorded evidence applies; replace this identity with the reviewed commit once available.

- **Delivered entry points:** [tool pins](../toolchain.json), independent application manifests/lockfile/wrapper/Dockerfiles, [developer commands](development.md), [four workflows](../.github/workflows/frontend-ci.yml), [implemented/target contracts](api-contracts.md), [documentation checks](../scripts/verify-docs.mjs), [dependency audit](../scripts/audit-backend.mjs), and [verification evidence](m01-verification.md).

- **Repository correction:** replaced two unresolved Git submodule entries with the existing application source files. Gitlink removals are staged and original application files have intent-to-add entries; new files remain visible as untracked. Preserve all of these when preparing the eventual commit. Neither application depends on the other to build.

- **Toolchain:** Node 24.22.2/npm 11.19.1; Java 21 (verified Temurin 21.0.13+9); Maven wrapper 3.9.16/3.3.4 with SHA-256; Boot 4.1.2/Security 7.1.2; Jackson 3.1.7 for MVC, with Boot-managed Jackson 2.21.7 retained for legacy JJWT 0.13.0; springdoc 3.2.0; PostgreSQL 17.11 pinned by image digest. Vite 8.3.5, React 19.3.1, TypeScript 5.9.3, ESLint 10.13.0, Recharts 3.10.1; exact remaining versions are in the manifests/lockfile.

- **Reusable test seams:** `Clock` bean in `core/config/ApplicationConfig.java`, consumed by legacy analytics; fixed clocks in tests. `LegacyApiIT` loads only `application-test.yml`, uses a fresh digest-pinned PostgreSQL container, and exports `target/generated-openapi.json`. Unit tests use JUnit/Mockito, ownership checks and two initial ArchUnit rules. Frontend `src/test/` supplies strict MSW lifecycle and Testing Library; Playwright blocks non-local destinations and mocks legacy APIs.

- **Contracts:** [OpenAPI](../contracts/openapi.json) describes **21 implemented legacy operations**, not `/api/v1` capability completion. [Target inventory](../contracts/planned-operations.json) retains **142 planned operations** with exactly one module owner each. Generated frontend declarations are `src/api/generated/legacy-schema.d.ts`; generation and comparison instructions are in the [contract guide](api-contracts.md). No new target operation or functional requirement is claimed complete in M01.

- **Schema/data:** no runtime migration or live-data access. Preserved [synthetic fixtures](legacy-fixtures.md) cover source schema, exact control totals, dates/months and recurrence boundaries for M20. Seed truncation is container-only. Budget request month was verified as YearMonth, correcting baseline B06; response/storage remain LocalDate.

- **Configuration changes:** `VITE_API_URL` now selects the legacy API origin and defaults to localhost; use an explicit public origin for separately hosted frontend builds. M03 still owns runtime config/RTK Query. Backend normal datasource/DDL/logging settings remain legacy and must be replaced by M02. Public fixture credentials/keys are test-only.

- **Actual results:** clean frontend install + lint/typecheck + 14 unit/component tests + 4 browser cases + production build pass; backend clean verify passes 16 unit/architecture and 7 PostgreSQL cases with coverage gates. Six tooling tests, generated contract/type drift checks, oasdiff positive/negative cases, actionlint and local documentation checks pass. Both Docker contexts build independently; frontend SPA fallback and non-root backend Java/JAR checks pass. npm audit reports zero findings; OSV reports zero known vulnerabilities for 107 non-test Maven dependencies; Trivy secret scan passes. See evidence for measurement scope and diagnostic failures.

- **Coverage/size:** scoped frontend files have 100% lines/branches; scoped backend classes have 100% lines, transaction ownership 100% branches, analytics 91.67% branches. Production JS is 903.52 kB raw / 265.44 kB gzip. The large-chunk warning remains an M03/M21 target gap, not a passed launch budget.

- **Security-check decision:** Trivy vulnerability DB downloads failed from both mirror and official registry. The active backend dependency gate uses the OSV batch API and fails on any reported advisory, incomplete result or network error. It is tested and ran successfully. Trivy remains the secret scanner. No image-vulnerability assessment or full application security qualification is claimed; those remain M19/M21.

- **Known legacy behavior:** transaction fetch rejection can leave loading true (M03); browser JWT/incomplete recovery/layout sign-out (M04); numeric money/mutable records (M07); monthly expense-name mismatch and net-worth wording (M08); budget create-spent gap (M09). Do not treat characterization fixtures as target behavior requirements.

- **Next acceptance action:** run the four hosted workflows after a reviewed commit/push, record URLs/revision, then set M01 DONE. M02 local development was explicitly authorized meanwhile; do not move its status backward. Do not relabel the locally validated workflow commands as a hosted run.

- **Minimal M02 read set:** M02 plan entry; backend `pom.xml`, `core/config/ApplicationConfig.java`, `application.yml`, `core/exception/`; `LegacyApiIT`, `application-test.yml` and [fixture guide](legacy-fixtures.md), [developer commands](development.md); target technical chapters 2/3/5/6. Consume the verified wrapper/Testcontainers/contract seams. M02 creates shared/platform code, Flyway and local infrastructure; it does not need a fresh review of frontend pages or every legacy controller.

### M02 - Backend platform and durable infrastructure

- **Status/date:** IN_REVIEW, 31 October 2026; implementation and local acceptance complete. Hosted CI remains unrun. The user explicitly authorized M02 local development while M01 hosted review remained open.
- **Consumer guide:** [platform handoff](platform.md), [verification record](m02-verification.md). These are the focused prerequisite references for subsequent work.
- **Delivered:** exact money/calendar/UUID/ETag/cursor primitives; safe v1 errors/request IDs/body bounds; Flyway V1-V3 and local/prod safety profiles; PostgreSQL receipts, outbox, fenced leases/retries, counters/audit; bounded workers; email/storage ports with adapters; encrypted temporary objects/expiry; local Compose; separate migration entry point; truthful SERVICE-INFO.
- **Ports:** `modules/platform/application/{CommandExecutor,OutboxWriter,AuditWriter,JobStore,JobHandler,JobRunner,RateLimiter,EmailSender,PrivateObjectStore,RetentionContributor}`. JDBC/provider implementations are in `infrastructure`; configuration wires them. Feature code depends on the ports. Shared types are in `shared/{money,time,identifiers,errors}`.
- **Invariants:** authorization runs on command replay; digest exact request bytes; effects/receipt/audit/outbox commit together; provider I/O occurs after commit; job checkpoints verify lease fencing; files authenticate before release; diagnostics contain no financial payload. Re-read authorized resources on replay. See platform guide for limits, key files and purge responsibilities.
- **Schema:** V1 bootstraps legacy compatibility only on a fresh database, V2 owns platform tables, V3 owns private-object metadata. Unknown populated schemas are refused. Identity/workspace FKs remain M04/M05 prerequisites; real existing-data conversion is M20. No live database was touched.
- **HTTP:** `GET /api/v1/service-info` is the sole v1 operation; 21 legacy operations remain in generated OpenAPI. Registration is false, capability list SERVICE_INFO, frontend compatibility empty until M03 verifies its version. Target Problem Details and exact-origin CORS expose X-Request-ID/ETag/Location/Retry-After.
- **Verification:** clean backend verify passed **70 tests** with no failures/skips; platform coverage **92.10% lines / 88.24% branches**, money **100% branches**, enforced gates pass. Runtime startup/API/readiness/metrics, database outage/recovery and one-shot migration entry point pass. OpenAPI/type generation and nonbreaking comparison pass; frontend lint/typecheck, 14 unit/component tests and build pass. OSV reports zero findings across 178 dependencies; final Trivy secret scan reports zero findings. Six tooling tests, actionlint, documentation checks and whitespace checks pass. Full commands/results are in the evidence record. M01 frontend browser evidence remains historical; no M02 browser behavior changed.
- **Limitations:** hosted CI and live providers/deployment remain unverified; identity/authorization and financial v1 APIs are later modules. M19 supplies bucket lifecycle, DB role grants and alerts. Retention contracts do not constitute complete account deletion.
- **Minimal M03 read set:** this entry; platform guide's API/shared-contract sections; `contracts/openapi.json`; frontend `src/{App.tsx,main.tsx,api,store,routes,components/layout}`, package/Vite config and test setup; M03 plan and frontend technical chapter. Do not re-audit all legacy backend services/controllers.
- **Source identity:** `7ddca1a0618c62308b755483c550d3d121fafe0647f91fe5eec223860759a538` across 222 source/configuration files; no commit created. `infra/` is now included in the fingerprint.
- **Next action:** consume this handoff for M03. Record the reviewed revision and actual hosted runs before changing M01/M02 to DONE. Do not rerun unrelated discovery or substitute a local test log for a hosted workflow.

### M03 — Frontend application and API foundation

- **Status/date:** IN_REVIEW, 2 November 2026; implementation and local acceptance complete. Hosted CI remains unrun. The user authorized continuing from the M02 local handoff.
- **Consumer guide/evidence:** [frontend integration guide](frontend.md), [verification record](m03-verification.md). Use these and the focused paths below, not a fresh legacy-page audit.
- **Delivered:** public responsive overview/status/guidance routes; approved runtime origin/version validation; one RTK Query store/API; bounded reads, explicit write policies, immutable command snapshots/ETags; safe errors and form mapping; in-memory CSRF and session clearing across tabs; exact decimal/calendar helpers; accessible controls/mobile modal; lazy routes and enforced asset budgets.
- **Active paths:** frontend `src/app/{bootstrap,config,store,router,Shell}`, `src/api/{baseApi,baseQuery,csrf,commands,errors,runtime,session,tags}`, `src/shared/`, `src/features/service/`; canonical generated types `src/api/generated/schema.ts`. Retired frontend code is `src/legacy/`; its old browser suite is `legacy-tests/` and inactive.
- **Interfaces:** feature modules inject into baseApi; query arguments and tags must include actor/workspace scope. createCommand snapshots path/body/UUID/version once; commandRequest reuses that intent. Never replay an uncertain write with a new key. Version conflicts require refresh/review. formErrors maps only explicitly allowed fields.
- **Session contract:** dispatch sessionCleared on logout/loss; use sessionEstablished() for verified initial/passive bootstrap and sessionEstablished(true) for explicit login/actor replacement. Do not dispatch on routine same-actor polling. Passive bootstrap does not rebroadcast another tab’s notification. Both discard previous cache/forms and CSRF and abort running requests; generation guards reject late responses. Repeated 401s trigger one reset until a new session is established. Broadcast payload is a fixed non-sensitive string. M04 must supply actual identity state/guards and bind these actions at the right transition.
- **API/schema boundary:** no new target operations or migrations. SERVICE-INFO now advertises frontend 0.3.0 and still disables registration. Future CSRF/command paths exist only as test doubles. The active UI does not call legacy auth/finance APIs.
- **Configuration:** runtime-config.json exposes only apiBaseUrl, frontendVersion, environmentLabel. The approved API origin is also in HTML metadata. Local configuration requires loopback; production/staging require HTTPS. configure:runtime sets a built artifact's public destination without changing its JS. Deployment/CORS/security-header verification remains with M19.
- **Verification:** 60 unit/component tests, one runtime-packaging test, 16 desktop/mobile browser tests, lint/typecheck/build and asset gates pass. Scoped coverage is 98.66% lines / 89.96% branches. Backend 70-test clean verify passes; real local frontend/backend SERVICE-INFO connectivity, credentialed CORS, no-store and request IDs pass. Contract/type generation, root tooling tests, actionlint and secret scan pass. The Linux image builds with a clean npm ci; its packaged routes/cache headers/missing-file behavior pass. Evidence records exact scope and final source identity.
- **Asset handoff:** initial JS 127.00 KiB gzip, CSS 2.03 KiB gzip, initial resources 129.76 KiB; service/help route additions each under 2 KiB. CI runs check:bundle and publishes its report. No legacy/Axios/Recharts/retired-query-library modules are shipped.
- **Requirements:** M03's foundation portions of NFR-05/06/15/16 are locally exercised; complete accessibility, performance, independent-host operation and functional journeys remain their feature/M19/M21 owners. No authentication or financial FR is marked complete.
- **Open follow-up:** npm audit reports 14 moderate development-tool dependency entries from one minimatch advisory, no high/critical. This satisfies the existing CI severity threshold, not a zero-findings audit. Track compatible tooling updates under M01 maintenance before M19/M21; do not force an unvalidated major override or suppress the advisory.
- **Source identity:** `e409d63be7e1f2bb216798ace46036275eedc0e269effe6da878fb31d416aa44`, 262 source/configuration files; no commit or remote publication.
- **Minimal M04 read set:** this handoff and M02's identity/provider/shared-error seams; frontend guide's session/request sections; `src/app/store.ts`, `src/api/{session,csrf,baseQuery,errors}.ts`, router and UI controls; backend current security/auth/user entry points; M04 plan and security/API chapters. Implement real session/CSRF/verification/recovery endpoints and protected UI; remove each replaced legacy auth consumer only after its regression coverage is transferred.
- **Next action:** start M04 from this focused handoff. Reviewed commit/hosted workflow URLs remain required before DONE.

### M04 — Identity, sessions, and account security

- **Status/date:** IN_REVIEW, 3 November 2026. Implementation and local verification are complete; results are recorded in [M04 evidence](m04-verification.md). Hosted CI remains outstanding.
- **Working-tree identity:** `7b5d94dc52971f65800670b370f3f1e0d840137366f0922045b4f18b97e33ed1` across 281 source/configuration files. Starting commit: `c9644a7`. Documentation, local secrets, build outputs and caches are excluded. Confirm the fingerprint before inheriting this handoff.
- **Delivered:** [identity handoff](identity.md), backend `modules/identity`, frontend `features/identity`, V4 schema, 16 AUTH and two PROFILE operations, actor-scoped generated query types, secure-cookie/CSRF controls, verification/recovery, profile ETags, credential changes, session/device controls and actual sign-out. Service compatibility is 0.4.0 with IDENTITY/PROFILE capabilities. Production registration stays closed pending policy/launch gates.
- **Schema boundary:** `identity_users` is distinct from preserved legacy `users`. V4 also owns policy acceptance, token digests, encrypted mail, login counters and session metadata/framework tables, with identity FKs on platform actors/object owners. Legacy UUID/hash compatibility is tested through explicit fixtures; real adoption and collision review belong to M20. Workspace FKs belong to M05.
- **Authorization contract:** inside the business transaction, use `ActorContext.requireUser()`, `requireVerified()` or `requireRecent()`. They recheck UUID identity, status/security version and session lifetime, locking identity before session metadata. M05 must then check workspace membership and resource ownership. Reauthorize idempotency replay; possession of an actor/workspace UUID is never sufficient access.
- **Session/frontend contract:** opaque HttpOnly cookie, in-memory CSRF, exact Origin on unsafe requests, 30-minute idle/seven-day absolute expiry, five-minute reauthentication and all-session revocation on credential changes. Session listing uses public UUID aliases. Use `sessionEstablished()` for initial/passive bootstrap, `sessionEstablished(true)` for explicit sign-in, and `sessionCleared` for loss/logout. Routine refresh must not reset forms or broadcast. Scope cached query keys by actor UUID and propagate workspace changes through the existing teardown lifecycle.
- **Reusable delivery seam:** identity links are fragment-based and require explicit POST consumption. The token table stores digests; a separately encrypted, expiring mail envelope permits after-commit delivery through M02 jobs. Provider I/O remains outside the business transaction. Invite delivery in M05 should preserve these transaction/lease and secret-handling rules.
- **Retirement:** legacy JWT code and immediate account-delete endpoint are removed; all pre-v1 routes are denied. Legacy financial fixtures/services remain isolated for conversion. The exact 15-path compatibility allowance includes the old root welcome route; v1 compatibility is still enforced. Account deletion is M18 work.
- **Local verification:** 94 backend tests (44 unit/architecture and 50 integration), all coverage gates; frontend 64 unit/component tests plus one packaging test, 28 browser tests and asset gates; real browser/API/Mailpit registration through recovery/reset and cross-tab sign-out; seven root tooling tests; exported/generated contract consistency, actionlint, documentation and retained-contract compatibility. OSV: zero findings across 180 backend components after the Bouncy Castle 1.86 update. Secret scan: zero findings. npm: zero high/critical, 14 known moderate development-tool findings retained as a release follow-up. See evidence for exact coverage scope and measurements.
- **Minimal M05 read set:** this entry, [identity handoff](identity.md), M05 plan and ownership/data/API sections; backend `ActorContext`, `IdentityService` authorization methods, V4 migration and M02 transaction/audit/mail ports; frontend `ProtectedPage`, `SessionBootstrap`, `identityApi`, `store` and scoped tags; generated schemas. Do not reread unrelated legacy finance modules to start workspace authorization.
- **Next action:** M05 may use the local handoff. Reviewed commit/hosted workflow URLs remain required before DONE. Public policies, production mail/capacity, real legacy conversion and public launch remain later-module gates. Test servers and local services were stopped; volumes were preserved.

### M05 — Workspaces, roles, and membership setup

- **Status/date:** IN_REVIEW, 3 November 2026. Implementation and local verification complete; hosted CI/review evidence remains outstanding. See [workspace handoff](workspaces.md) and [verification](m05-verification.md).
- **Working-tree identity:** `3660eedc676af3d3fe33dad3d145810ff3ad8e69be36805b4aac444543071678` across 303 source/configuration files, starting from `5b74106`. Documentation/secrets/cache/build outputs are excluded. Compare the fingerprint before inheriting this evidence; no commit or deployment was made in M05.
- **Delivered:** backend `modules/workspace`, frontend `features/workspaces`, V5 migration and 14 new operations (33 v1 operations total). One personal/one freelance area, three households per adult, ten adults/ten active dependent aliases per household; owner/member controls, settings, encrypted invitations, explicit acceptance, responsible-adult aliases/archive and recent-auth ownership transfer. SERVICE-INFO supports 0.5.0 and 0.4.0 with WORKSPACES.
- **Database contract:** V5 owns workspaces, memberships, participants, invitations and invitation-mail metadata; command receipts now have workspace FKs. Private-area unique indexes, single active owner index, deferred owner-membership FK/constraint triggers and composite participant ownership keys protect the model. Existing legacy financial tables remain conversion fixtures, not adopted data.
- **Authorization / locking:** use `WorkspaceAccess.requireMember`, `requireWritable` or `requireOwner` inside the business transaction. Each rechecks the M04 verified actor, locks identity → workspace, and checks current membership/status. M06 must use the writable grant and that workspace lock before checking the twenty-account cap. Resource IDs must be scoped to the authorized workspace; membership does not authorize another member's private area. `ParticipantLookup.requireActive` checks active same-area participants.
- **Commands / delivery:** M02 `CommandExecutor` authorizes new and replayed commands; `RequestCommand` binds key/digest to exact body/method/path/If-Match. Invitation secrets remain in digests/encrypted envelopes; jobs contain UUID references, and provider calls occur after commit. Acceptance serializes the actor's three-household cap across different households and consumes the invitation atomically. Transfer updates the owner and both memberships together, requiring a fresh ETag and recent authentication.
- **Frontend contract:** `/areas` and `/onboarding` choose/setup areas; `/w/:workspaceId/settings` exposes authorized controls; `/join-household` explicitly previews/accepts a fragment link. `workspaceChanged` aborts requests, discards caches/CSRF, unmounts forms and retains identity without broadcasting logout. Query keys/tags include actor/workspace UUIDs. Initial session bootstrap alone preserves the public fragment component; later identity transitions clear it. Owner transfer clears owner-only cache. Uncertain command POSTs retain the exact body/key for retry.
- **Local verification:** 114 backend tests including 18 workspace integrations; workspace/RequestCommand coverage 98.32% lines and 90.32% branches; 66 frontend tests plus one packaging test; 38 desktop/mobile browser tests; real two-account API/browser/Mailpit workflow. Contract compatibility, generated types, seven tooling tests, docs, actionlint, asset gates and secret scan pass. OSV: zero findings across 180 components; npm: zero high/critical and 14 retained moderate development-tool findings. All test-owned servers/local services stopped; volumes preserved.
- **Deferred boundaries:** M06 owns actual accounts/categories and financial cap enforcement. M11 snapshots dependent responsibility into financial entries. `FinancialExitPolicy` is defined without a permissive implementation; M12 owns departures/removals/history. M18 owns closure/purge. Production policies, launch capacity and real legacy adoption remain later gates.
- **Minimal M06 read set:** this entry and [workspace guide](workspaces.md), M06 plan, financial invariants/data/API sections; V5 and the application ports `WorkspaceAccess`, `ParticipantLookup`, `FinancialExitPolicy`; `WorkspaceService.access`, M02 command/outbox/audit/exact-money interfaces; frontend workspace state/API tags and command forms. Inspect old ledger entity/service fixtures only where M06's plan requires compatibility context.
- **Next action:** implement M06 ledger/account/category foundations using the verified UUID workspace boundary. Hosted workflow URLs and a reviewed revision remain required before DONE.

### M06 — Ledger foundation, accounts, and categories

- **Status/date:** IN_REVIEW, 3 November 2026; implementation and local verification complete, hosted CI/review pending. See [ledger guide](ledger.md) and [evidence](m06-verification.md).
- **Verified working tree:** `557da02cd040382d41a2aa888c294b24067f008ab1ae43534acf1a43eec89cab`, 322 source/configuration files. M05 working-tree changes were preserved; HEAD remains `5b74106`. This was the combined regression evidence at M06 completion; the M07 handoff below supersedes it for continuation. No commit/push/deployment was performed.
- **Delivered:** backend `modules/ledger`, V6, eight account/category operations (41 total v1), frontend `features/accounts` and `features/categories`, frontend 0.6.0 with ACCOUNTS/CATEGORIES capabilities. Cash/bank/wallet/card accounts, exact signed openings and correction history, category defaults, rename/archive/restore and owner/member screens are available locally.
- **Schema:** V6 accounts/categories/events/revisions/postings/effects/links/counters/reservations. Workspace insert trigger seeds two Uncategorized defaults and a counter; existing workspaces are backfilled. Composite ownership FKs and exact reversal guards reject cross-area references and invalid negation. Revision/posting/effect rows are append-only, including DB UPDATE/DELETE guards. Legacy source/fixtures are retained for M20; no unknown live data was adopted.
- **Ports / transaction boundary:** consume `LedgerWriter`, `LedgerRead`, `LedgerCapacity`; never depend on JdbcLedger or directly write posting tables. Caller supplies the atomic transaction and M02 command receipt; exceptions must propagate for rollback. Calls reauthorize through M05. Monetary calls currently require owner access. Lock identity/session, then sorted workspaces, then domain rows. Future member-authored household policies require explicit tested extension.
- **Money / corrections:** opening and adjustment are signed and excluded from ordinary report effects. Income/expense have direction-checked postings and matching report effects. Transfers have equal/opposite postings without consumption. Cross-private-area legs share an operation group and can only correct/void together. A correction reverses only its previous revision's original effects, at the original effective dates; a void appends history without replacement effects. Account versions change for old/new affected accounts.
- **Limits / dates / references:** 20 accounts and 200 categories per area, including archived/default rows; 10,000 active events including openings. Workspace/counter locks protect creation and capacity reservation consumption. Reservations cover up to 2,000 events for at most 24 hours; expiry releases effective quota, M15 owns lifecycle cleanup. Opening dates cannot follow any recorded actual activity; actual dates cannot be future in area timezone. Archived references may be retained in corrections but cannot be newly selected. Default categories remain usable.
- **HTTP / UI:** POST uses exact immutable idempotency intent; opening correction additionally requires the account ETag. PATCH uses ETags. Array lists are bounded; account list is one aggregate query; detail returns latest 20 opening revisions plus `moreOpeningHistory`. Scoped API keys/tags, workspace teardown, explicit reload and unchanged-body/key uncertain-save retry are reused. Private/shared scope, signed card debt/credit, archive consequences and limits are visible. No arbitrary-kind finance endpoint or premature transaction/report capability exists.
- **Verification:** final 133 backend tests (54 unit/architecture, 79 integration; 11 LedgerIT), 100% ledger lines/91.69% branches; 66 frontend tests plus packaging; 50 desktop/mobile browser tests; real synthetic packaged API/PostgreSQL/Mailpit workflow and visual review pass. API compatibility, generated types, tooling/docs/asset gates and secret scan pass. OSV 180 components: zero findings; npm zero high/critical and 14 inherited moderate tooling findings. Test servers/Compose stopped, volumes preserved.
- **Minimal M07 read set:** this entry, ledger guide/evidence, M07 plan, monetary invariants and account/transaction API sections; V6, `LedgerWriter`/`LedgerRead`/`LedgerCapacity`, `LedgerRules`, opening logic in `AccountService`, `LedgerIT`/`LedgerRulesTest`; frontend ledger API, FinanceArea/FinanceForm and shared decimal/date/command helpers. Review old transaction CRUD only for M07 compatibility behavior.
- **Deferred boundaries / next action:** implement M07 manual transactions, transfers, refunds, reconciliation, linked-resource policy hooks and complete bounded event history through ledger ports. M08 owns reports; M11/M13/M14 extend specialized kinds; M15 owns import reservation lifecycle; M18 must design privileged purge for immutable history; M20 owns migration. Hosted workflow URLs and reviewed revision remain required before DONE.

### M07 — Transactions, transfers, refunds and reconciliation

- **Status/date:** IN_REVIEW, 4 November 2026; implementation and local verification complete, hosted CI/review pending. See [transaction guide](transactions.md) and [evidence](m07-verification.md).
- **Verified working tree:** `aba75abe7b89d6f1ef85628114e4e46e13ae6b7ed51849c54bb460d6d57e3f2e`, 340 source/configuration files. M05/M06 changes preserved; HEAD remains `5b74106`. This is the latest combined local regression evidence. No commit/push/deployment performed.
- **Delivered:** 16 new operations, 57 total v1; frontend 0.7.0 with TRANSACTIONS, TRANSFERS and RECONCILIATION capabilities. Manual income/expense, bounded filtered lists/history, reasoned correction/void preview, actual-date partial refunds, same-area/card transfers, atomic owned personal↔freelance transfers and statement reconciliation are available locally.
- **Source entry points:** `modules/ledger/application/FinanceTransactionService`, `TransactionQueries`, `TransactionViews`, `FinancialReferences`/`FinancialReferencePolicy`; `api/FinanceTransactionController`; V7; frontend `features/transactions`, shared FinanceArea/FinanceForm and ledger API invalidation. No new dependency or generic arbitrary-kind financial endpoint was introduced.
- **Schema and invariants:** V7 retains kind on every revision, adds owned transfer groups and immutable reconciliation snapshots, validates refund links/totals, and provides 1,000 refund-only closure slots beyond the normal 10,000 active-event cap. Refunds retain purchase category, reduce consumption on their actual date and block invalidating the purchase while active. Transfers have no report effects; both private legs change atomically. Reconciliation adjustments affect positions only. Zero differences create an explained snapshot without an event.
- **API/concurrency:** command POSTs use receipts; previews are unkeyed. Correct/void use event/group ETags; reconciliation uses the account ETag. Refund creation locks remaining refundable amount without changing the parent ETag. Unlinked basic movements may reclassify with a matching category. Omitted notes retain the saved value; null clears it. Private IDs and filter references are authorized inside the transaction. Future specialized links fail closed.
- **Queries/UI:** date-descending UUID keyset lists, default current area calendar month, inclusive maximum 366-day range, 50 default/100 maximum rows; account/category/type/source/title filters and signed actor/area/filter cursors. Participant/client filters await their modules and fail explicitly. History is complete and paginated. Edit drafts survive background updates; uncertain POSTs reuse the captured intent. Statement controls freeze during uncertain reconciliation, and changing inputs discards previews. Both scopes invalidate after owned transfers.
- **Reusable extension points:** implement `FinancialReferencePolicy` for linked CORRECT/VOID/REFUND decisions in each owning module. LedgerWriter enforces the same policy within correction/void. Use `postExplained` for an initial reasoned financial event; preserve complete group writes, exact signed effects and original-date reversals. Do not directly modify immutable history.
- **Verification:** 145 backend tests (54 unit/architecture, 91 integration, including 12 TransactionsIT scenarios); ledger lines 100%, branches 92.31%, all gates pass. Frontend 66 tests plus packaging; 64 desktop/mobile browser runs; real packaged API/PostgreSQL/Mailpit workflow and visual inspection pass. Contracts, generated types, bundle, tooling/docs, UTF-8 and whitespace checks pass. OSV 180 components: zero findings; secret scan zero; npm zero high/critical and 14 inherited moderate tooling findings. Initial frontend worker timeouts were resolved by a complete one-worker rerun without test/threshold changes. Task-owned test servers and Compose services stopped; volumes preserved.
- **M08 minimum read set:** this entry, transaction guide/evidence and M08 plan; V6/V7 account_postings/report_effects/event_revisions, LedgerRead, FinanceTransactionService, TransactionQueries and TransactionsIT; generated DTOs and transaction API/cache tags. Review old analytics only where M08 requires compatibility context.
- **Next action / boundaries:** implement canonical scoped report aggregates and drill-downs in M08. Sum signed effects including reversals, never current transaction amounts. Exclude opening/transfer/reconciliation from income/consumption; apply refunds on their own dates. Shared/member-authored finance is M11, freelancer specializations M13/M14, CSV M15, exports M16, privileged history/snapshot purge M18, real migration M20 and launch qualification M21/M22. Hosted review remains required before DONE.

## 6. Completion and interruption record templates

Copy this template for a module once work starts. Keep it concise but sufficient to use its output without broad code rediscovery. Paths and interface names must describe the accepted implementation, not only the plan.

```markdown

### Mxx — Module name

- Status / owner / updated date:

- Accepted scope and completed substeps:

- Prerequisite handoffs verified at:

- Verified commit / artifact revision:

- Uncommitted changes included in evidence, if any:

- Changed or created entry-point files:

- Exported interfaces and important signatures:

- API operation IDs, DTO/type locations and error behavior:

- Migrations/schema version, ownership constraints and data compatibility:

- Frontend routes, query tags, invalidation and shared components:

- Configuration names, defaults and secret references (never secret values):

- Financial/access/retention invariants consumers must preserve:

- Commands actually run, environment, date and pass/fail/report locations:

- Requirement IDs verified and those awaiting later integration:

- Observability, purge and restore integration points:

- Known limitations / blockers / deferred work with owning module:

- Consumer integrations required and focused regression commands:

- Next module(s) ready and their minimal read set:

- Next concrete action if interrupted:

```

For completed modules, link sanitized test reports from the [documentation index](README.md) or reference the CI artifacts. Keep scripts and tests in their source locations. Exclude real statements, user financial data, recovery keys, tokens, provider passwords and sensitive request logs from evidence.

For a blocked module, also record the observed failure, why it blocks completion, the exact external input needed, which independent tasks remain possible, and a safe resumption check. A pending prerequisite is NOT_STARTED, not automatically an incident/blocker. Missing optional tooling is not proof that the whole project cannot progress.

## 7. Environment gates and unresolved operational facts

These are verification/access facts to establish during execution, not reopened product-scope decisions. They do not require another general project analysis.

| Gate | What is currently unknown | Must be established by | Independent work allowed |
| --- | --- | --- | --- |
| ENV-01 | RESOLVED locally: pinned runtimes, Docker, passing builds/tests and startup/recovery evidence; hosted results pending | M01, M02 | Local prerequisites documented through M11 for M12. Hosted acceptance remains open |
| ENV-02 | Whether a live/legacy database exists and must be preserved; source schema/data quality | M01 inventory; resolved before M20 actual-data rehearsal or M22 cutover | Synthetic fixture development, target schema and feature work; no destructive unknown-database action |
| ENV-03 | Owned domain, provider accounts/access, exact SKU/region/taxes/quotas fitting budget | M19, before provisioning/launch | Local containers, deploy scripts, quota/cost model and synthetic checks |
| ENV-04 | Operator MFA/recovery access, off-host backup keys and ability to restore without original host | M19/M21 | Test with isolated synthetic keys/data; never claim production recovery before verification |
| ENV-05 | Representative trial participants, actual device/network/load results and support readiness | M21 | Automated scenario preparation and feature-specific usability checks |

M01 now has executed local evidence, including baseline failures and their fixes. Hosted CI, live-data existence and production readiness remain distinct from those local results. New failures must be recorded against the affected module rather than silently inheriting a previous pass.

## 8. Contract changes and decisions log

| Date | Change | Affected modules | Required follow-through |
| --- | --- | --- | --- |
| 30 October 2026 | Adopt M00–M22 as the execution order; separate target design from completion evidence | All | Keep module register and handoffs current |
| 30 October 2026 | Complete all-segment CSV/export after shared/freelance commands; allow earlier parser scaffolding without completion claims | M11–M16 | Import uses stable domain commands; no bypass of ownership/split/allocation rules |
| 30 October 2026 | Essential delivery infrastructure precedes identity; optional digests/support arrive later | M02, M04, M17 | Recovery/verification cannot depend on late notification screens |
| 30 October 2026 | Canonical frontend API location is `src/api/`, alongside `src/app/` bootstrap | M03 and feature consumers | Align chapter 4 with the architecture tree; record moved paths at implementation |

| 2 November 2026 | M03 activates the isolated v1 frontend; SERVICE-INFO supports 0.3.0; canonical generated types move to src/api/generated/schema.ts | M03, M04 and later UI modules | Consume frontend handoff; bind real identity/session actions in M04; preserve asset/privacy gates |
| 3 November 2026 | M04 activates UUID identity/cookie sessions and 18 AUTH/PROFILE operations; supports frontend 0.4.0; retires the explicit pre-v1 boundary; V4 adds identity FKs | M04, M05, M18–M22 | Use ActorContext plus workspace policy; preserve session teardown; legacy adoption is M20; production registration/policies remain launch-gated |
| 3 November 2026 | M05 adds 14 workspace/membership operations, V5 ownership constraints, reserved invitation places and scoped UI teardown; frontend 0.5.0 | M05, M06, M11, M12, M18 | Use workspace authorization and locks before domain commands; preserve historical responsibility in M11; exit/closure remain separate modules |
| 3 November 2026 | M06 adds eight account/category operations, V6 immutable financial history, atomic ledger groups and capacity reservations; frontend 0.6.0 | M06, M07, M15, M18 | Consume typed ledger ports, preserve exact reversal dates and full operation groups; retain archived references and explicit opening boundaries; immutable history needs privileged purge design in M18 |

| 4 November 2026 | M07 adds 16 financial operations, V7 revision kinds/refund guards/reconciliation snapshots, reference policies and frontend 0.7.0 | M07–M16, M18 | Consume signed effects and full-group commands; preserve refund remaining-amount locks and explicit linked-resource rules; use complete history for explanations |

| 12 November 2026 | M10 adds nine recurrence operations, V10 applied schedule/outcome history, EXPECTED coverage metadata and frontend 0.10.0 | M11, M14–M20 | Consume typed templates, explicit ledger outcomes and due events; preserve current-owner authorization, history, partial-total disclosure and reset-without-cash-deletion semantics |

| 14 November 2026 | M11 adds nine household operations and the HOUSEHOLD recurrence variant. The compatible development frontend is 0.11.0 | M12, M15–M19, M21–M22 | Use signed obligation entries, preserve per-adult funding privacy, and review the 15 documented pre-launch schema changes |

When a completed contract changes, append the decision, name consumers, refresh the source/evidence revision and mark affected evidence for revalidation. This ledger accelerates navigation; the current implementation and passing tests remain necessary evidence.

## 9. Update checklist

- Keep Current dispatch, module register and completion handoffs consistent.

- Record only evidence actually collected, including failed/not-run checks.

- Refresh named source paths after moves; retain the old-to-new mapping until consumers migrate.

- Record migration/schema/contract versions and configuration changes that consumers need.

- Revalidate affected dependencies when their implementation changes; do not rerun every unrelated suite by habit.

- Link each completed feature to requirement and API ownership, and record later integrations still owned elsewhere.

- Update the next concrete action before ending an interrupted development session.

- At release, record environment/artifact verification separately from code completion.

| Version | Date | Change |
| --- | --- | --- |
| 1.0 | 30 October 2026 | Initial honest module register, M00 handoff, source baseline, minimal-context protocol, evidence templates and environment gates |
| 1.1 | 30 October 2026 | M01 implementation/local verification handoff, source fingerprint, resolved tool environment and remaining hosted-CI review |
| 1.2 | 31 October 2026 | M02 implementation, local acceptance evidence, platform contracts and focused M03 handoff |

| 1.7 | 4 November 2026 | M07 implementation/local verification, transaction extension contracts and focused M08 handoff |

## M08 — completed implementation and local-verification handoff

Status: **IN_REVIEW**. Local implementation is complete; hosted CI/review is not recorded. At this M08 handoff, M09 was NOT_STARTED; see Current dispatch for the latest state.

| Handoff item | Verified fact / consumer instruction |
| --- | --- |
| Scope | REPORT-SUMMARY, REPORT-CATEGORIES, REPORT-TRENDS and REPORT-OVERVIEW; scoped dashboard, separate-area overview, exact category/trend tables, optional chart and transaction drill-down |
| Requirements | Reporting/filtering/financial-correctness requirements within currently implemented ledger workflows; future recurring, shared-consumption and freelance projections remain with their owning modules |
| Entry points | `modules/reporting/application/ReportService`, `ReportExtensions`, `ReportContribution`, reporting API controller; ledger `LedgerReportRead` and `JdbcLedgerReports`; frontend `features/reports` |
| Database | Flyway V8; account-attributed report effects and exact reversal attribution; canonical `ledger_report_effects`, `ledger_report_movements`, `ledger_report_contributions` views |
| Financial invariants | Net reversals before classifying cash signs; spending uses actual-date signed effects; income minus consumption is period surplus; opening/adjustment/transfer movements remain separate; starting position plus net change equals closing position |
| Cash scope | Whole-area inflow/outflow excludes openings, adjustments and transfers; account scope includes all its movements. Recorded card charges/refunds are disclosed; select bank/cash account for bank/cash-only movements |
| Dates and scope | Maximum 366 inclusive days; area timezone month defaults, common UTC month for overview; historical archived metadata; no cross-area grand total; members may read shared areas, never another adult's private accounts |
| API contract | 61 implemented v1 operations; decimal-string metrics with definitions/availability/drill-downs; `reportMeasure` on TX-LIST and signed `reportContribution`; scope-bound cursors, 100-row maximum |
| Frontend | Version 0.8.0; `/overview`, `/w/:workspaceId/dashboard`, `/w/:workspaceId/reports`; URL dates/account/category/measure, reload/back/pagination, exact tables and separately loaded chart |
| Cache | Actor/workspace report tags; owned transfer invalidates both scopes and overview; area metadata invalidates labels; session/area changes clear private queries; permission errors hide cached totals |
| Extension seams | M10 EXPECTED, M11 HOUSEHOLD_SHARES, M12/M13 OUTSTANDING, M14 actual-measure capabilities. No providers installed; providers require authorization, caller transaction, bounded results and dependent-cache invalidation |
| M09 prerequisite | Read signed category/month CONSUMPTION from the canonical ledger projection. Keep budgets separate; test late-created budgets, refunds, category corrections and thresholds. No browser-side all-record aggregation |
| Backend evidence | 163 unique tests: 62 unit/architecture plus 101 integration. Full run passed all non-report suites; corrected report rerun and Maven verify gates pass. Reporting 77/78 lines, 53/53 branches; ledger 480/480 lines, 510/553 branches |
| Frontend evidence | 70 unit tests / 14 files pass with one isolated thread worker after local fork-startup timeouts; lint, TypeScript, packaging and asset gates pass. 76 desktop/mobile tests plus 12 final report checks pass |
| Live evidence | Packaged API/PostgreSQL/Mailpit workflow passes with synthetic data, exact reports, refunds/transfers, signed drill reload, tables/chart and separate overview; final desktop/mobile screenshots visually reviewed |
| Query/asset bounds | 10,000-event fixture, 366 daily buckets, bounded payload, 100-row drill page and export-ready sum reconciliation; indexed selective plan retained in `target/report-query-plan.json`; initial JS 135,741 gzip bytes, largest lazy route 20,564 bytes |
| Security checks | OSV 180 backend components/zero findings; npm zero high/critical with 14 inherited moderate tooling findings; Trivy zero secrets; no new dependency |
| Source identity | `fec0a7580fb0e2552e4a1e1abc80e7ca575bb35e947210efbf4bf2d357cf31ed` (363 source/configuration files). HEAD remains `5b74106`; no commit/push/deployment performed |
| Documentation | [Reporting guide](reports.md), [verification evidence](m08-verification.md), generated API/types, frontend/platform guides and API contract updated |
| Cleanup | Task API/frontend processes were already absent on final resumption. Docker engine was unavailable at final cleanup, so Compose stop could not contact it. Existing/synthetic volumes were preserved; no services were restarted for cleanup |
| Remaining acceptance | Reviewed commit and hosted workflow URLs; production/load/recovery/migration/public-launch qualification remain future modules. M08 local completion does not imply a public release |

Change history addition: **v1.8, 4 November 2026** — M08 implementation/local verification, canonical report and extension contracts, completed evidence and focused M09 handoff.


## M09 — completed implementation and local-verification handoff

Status: **IN_REVIEW**. Implementation and local acceptance checks are complete. Hosted CI/review is not recorded. At this M09 handoff, M10 was NOT_STARTED; see Current dispatch for the latest state.

| Handoff item | Verified fact / consumer instruction |
| --- | --- |
| Scope | BUDGET-LIST/CREATE/UPDATE/DELETE; lazy monthly budget page, exact progress, owner editing/removal, signed transaction drill-down and durable threshold events |
| Requirements | FR-19; progress/settings/event portion of FR-20; M17 owns delivery. Financial correctness, authorization, retries, accessibility and independent frontend/API deployment are locally verified |
| Entry points | `budget/api/MonthlyBudgetController`, `budget/application/MonthlyBudgetService`, `BudgetThresholds`, `BudgetStore`, `budget/domain/BudgetMath`, `budget/infrastructure/JdbcBudgetStore`; frontend `features/budgets` |
| Database | Flyway V9 adds `monthly_budgets` and immutable `budget_threshold_crossings`; active workspace/category/month uniqueness, first-day month, exact money and composite workspace FKs; legacy `budgets` remains isolated for M20 |
| Financial contract | Canonical AREA/CONSUMPTION sums; existing spending on create; actual-date refunds, corrections, voids and reclassification; zero limit yields null percentage; state uses exact amounts independently of percentage rounding |
| Concurrency | Workspace locks, idempotent creation and ETag edits/removal; spending does not advance configuration versions. Ledger writer invokes observers after the complete operation; failures roll back financial records, receipts, checkpoints and threshold/outbox together |
| Threshold policy | Configured integer 1–100/default80; enabled by default. Upward transitions only; zero-limit eligibility requires positive spending. Unique budget/month/threshold prevents repeats after refunds/re-crossing; no implicit additional 100% threshold |
| Outbox | `BUDGET_THRESHOLD_CROSSED`: budget aggregate ID, configuration version, crossing UUID payload. Immutable snapshot includes exact limit/spent/category/month/threshold/cause. M17 must recheck current membership, nondeleted/enabled budget and preferences before delivery |
| Removal/retention | Soft removal advances version and hides the budget; transactions and crossing history remain. Old POST receipt returns 404 after removal; new explicit creation gets a new ID. M18 owns table/reference/immutable-trigger purge integration |
| API | 65 implemented v1 operations; strict YYYY-MM; decimal-string money/nullable percentUsed; current category name/archive flag; owner writes, verified member reads; archived existing budgets remain editable |
| Frontend | Version 0.9.0; `/w/:workspaceId/budgets?month=YYYY-MM`; currentData/error guards, area timezone defaults, exact totals, native month field, mobile layout, stale-draft reload, frozen uncertain-request retry and confirmed ETag deletion |
| Cache | Actor/workspace/month queries; budget changes invalidate area budgets; ledger/category changes invalidate budgets in all affected areas; existing session/area teardown remains mandatory |
| Later modules | M10 actual posting uses ledger writer, expected occurrences stay separate; M11/M14 integrate canonical consumption and affected-period notification; M15 reuses domain commands; M16 exports same signed definitions; M17 delivery; M18 purge; M19/M21 load/operations |
| Backend evidence | Full verify BUILD SUCCESS, 182 tests: 68 unit/architecture + 114 integration; 13 BudgetsIT. Target budget coverage 62/62 lines and 52/54 branches; ledger 490/490 lines and 518/563 branches; all gates pass |
| Frontend evidence | 74 unit tests/16 files, lint/build, packaging and assets pass. 90 desktop/mobile regressions plus final 14 budget checks pass; axe, mobile overflow and packaged live workflow pass |
| Bounds/assets | 199-budget month fixture, response below 150,000 characters; one grouped consumption result per month. Initial JS 135,926 gzip bytes; budget route additional resources 19,566 bytes. Production p95/lock-contention tests remain M21 |
| Security | OSV 180 backend components/zero findings; npm zero high/critical with 10 inherited moderate development-tool findings; Trivy zero secrets; no added dependency |
| Source identity | `ca7538e367519536dc85ea12b9e03728e3a6f3f10ec96c3e2e94554e23b1b7a4` (385 source/configuration files). HEAD remains `5b74106`; no commit/push/deployment |
| Documentation | [Budget guide](budgets.md), [verification evidence](m09-verification.md), generated API/types, frontend/platform and technical API/data guides |
| Cleanup | Verified task API/frontend processes and Compose providers stopped; existing and synthetic volumes preserved; Docker available. Local logs/screenshots retained under `.artifacts/m09-*` |
| Remaining acceptance | Reviewed commit and hosted CI URLs; delivery/retention and production/load/recovery/migration/launch gates remain with their owning modules |

Change history addition: **v1.9, 5 November 2026** — M09 implementation/local verification, atomic threshold observer and retained-payload contracts, completed evidence and focused M10 handoff. Failed/interrupted preliminary checks are explained in the evidence; only the successful final runs establish local completion.


## M10 — completed implementation and local-verification handoff

Status: **IN_REVIEW**. Implementation and local verification are complete; hosted CI/review remains outstanding. M11 was the next module at the time of this handoff.

| Handoff item | Verified fact / consumer instruction |
| --- | --- |
| Scope | Nine RULE-*/OCCURRENCE-* operations; daily/weekly/monthly/yearly plans, versioned expected dates, explicit payment/link/skip/reset, pause/resume/stop and separate expected reports |
| Requirements | FR-23/FR-24 BASIC recurrence and expected portion of FR-22; TIME-01/02 calendar/concurrency/recovery and recurrence/date portion of TIME-03. Shared templates belong to M11, export date verification to M16 and notification delivery to M17 |
| Entry points | `recurring/domain/RecurrenceCalendar`; `recurring/application/RecurringService`, `RecurringGenerator`, `RecurringJobs`, `RecurringStore`, `RecurringReports`, `RecurringReferences`, `RecurringTemplateAdapter`; `recurring/infrastructure/JdbcRecurringStore`; `recurring/api/RecurringController`; frontend `features/recurring` |
| Database | Flyway V10 adds rules, immutable revisions/outcomes/resumed-pause windows and versioned occurrences; unique rule/date and actual-event links, composite workspace FKs. Legacy tables remain isolated for M20 |
| Financial invariants | Expected dates never change cash or budgets. Explicit BASIC posting delegates to the ledger writer and atomic budget observers; linking creates no new financial effect. Reset detaches without deleting money; correction/void requires reset; partial refunds remain allowed while linked |
| Applied revisions | Calendar/template/timezone snapshots survive edits. New revisions apply strictly after today in both old/new timezones; past/today and all resolved dates remain. Unresolved future dates are canceled and regenerated safely; same-day edits can close empty revision windows |
| State policy | Pause suppresses generation/due events/posting. Resume requires KEEP_EXPECTED or SKIP for dates strictly between pause and resume, including delayed catch-up. Stop is permanent and cancels only future unresolved dates; reset can reopen a retained stopped date without restarting generation |
| Dates and bounds | Anchored monthly clamping restores the original day; annual leap-day recovery; IANA timezones; years 0001–9999; intervals 1–12. Maximum 100 rules/area including stopped, initial backfill 366 days, future horizon 90 days, 366-day query range, 100-row page maximum |
| Authorization and commands | Verified owner writes/member reads, private-area isolation, CSRF/Origin/session protections; creation uses a command key, outcome/state commands add If-Match, PATCH uses If-Match. Replays reauthorize; stale versions return 412; financial writes/outcomes/receipts/outbox are atomic |
| Ownership transfer | Rule creator ID is historical. Worker eligibility and mutation rights use the current workspace owner; generation locks identity, workspace and rule and checks active verified ownership/membership |
| Durable jobs | LIGHT `RECURRING_GENERATE`, 100-date/100-notice checkpoints; bounded 50-rule discovery/default 60 seconds; every checkpoint verifies lease ownership. Unique dates and committed checkpoints tolerate retries/reclaims; resets enqueue by command identity |
| Due events | `OCCURRENCE_DUE`: occurrence UUID aggregate/payload, version 1; `notified_at` and outbox commit together. M17 rechecks current membership/status/preferences before delivery; reset does not emit another due event |
| Reports | EXPECTED provider excludes paused/canceled/resolved dates and never enters actual/budget totals. `complete`/`coverageNote` describe pending generation/horizon limits, including historical revisions/account filters; item definitions also disclose partial totals to older frontends |
| M11 adapter seam | Implement `RecurringTemplateAdapter<T,A>` with concrete validated HOUSEHOLD template/actual classes and summary/validate/post/link. BASIC shared income is available; shared expenses require M11. Extend transport schemas, exact allocations, privacy boundaries, ledger guards and cache invalidation together |
| API/frontend compatibility | 74 implemented operations; generated OpenAPI/types include nullable values/cursors; no breaking change from M09. Frontend 0.10.0 plus supported earlier versions; no added dependency; independent API-origin packaging retained |
| Frontend | Lazy `/w/:workspaceId/recurring` and detail routes; 20-row pages, owner/member controls, mobile/keyboard support, explicit stop/missed-date/reset actions. Draft snapshots survive refresh; uncertain retries reuse body/key/version; 412 requires explicit reload |
| Cache/privacy | Actor/workspace-scoped Rules, Reports, Accounts, Transactions and Budgets invalidation; ledger writes also invalidate Rules; denied reads hide cached data; established session/area teardown remains mandatory |
| Backend evidence | Full verify: 206 tests (76 unit/architecture + 130 integration), including 16 RecurringIT and five calendar tests. All coverage gates pass. Final nullable-contract and partial-disclosure follow-ups are recorded separately in the evidence |
| Frontend/live evidence | 78 unit tests/18 files, 102 desktop/mobile regressions plus 28 final focused checks; lint/build/packaging/assets pass. Real packaged API/PostgreSQL/Mailpit workflow proves exact payment/budget/report effects, reset/link preservation and no private browser storage; screenshots reviewed |
| Assets/security | Initial JS 136,450 gzip bytes; largest lazy route 23,983 bytes. OSV 180 components/zero findings; npm 10 moderate development-only tooling findings, zero high/critical; Trivy zero source secrets |
| Source identity | `529d43dc86f78a023c0a9b5cf55bd67f0b63301cfcdd8c8c2392784cebf48240` (414 source/configuration files). HEAD `1903eb1`; M10 is uncommitted. No commit/push/deployment performed |
| Documentation | [Recurrence guide](recurring.md), [verification evidence](m10-verification.md), generated API/types, product behavior, frontend/platform/report guides and technical data/API/workflows/verification |
| Cleanup | Verified task API/frontend processes and Compose providers stopped; pre-existing and synthetic volumes preserved. Docker remains available. Logs/screenshots retained under `.artifacts/m10-*` |
| Remaining acceptance | Reviewed commit/hosted CI URLs; M11 shared adapter, M17 delivery, M18 retention/purge, M19/M21 scheduler metrics/load/recovery, M20 legacy migration and later public-launch gates remain with their owners |

For M11, read its plan entry, prerequisite handoffs and the household financial rules in [chapter 2](02-domain-and-data.md). Start source inspection at M05 participant authorization, M07 ledger extension ports, M08 report contributions, M09 budget observers and the M10 typed adapter. Reuse existing command/lock/money/privacy boundaries; a declared payer never authorizes a debit from another adult's private account. Focused recurrence regression: Maven `verify -Dtest=RecurrenceCalendarTest,ArchitectureTest -Dit.test=RecurringIT,ReportsIT`; expand when household changes affect other prerequisite contracts.

Change history addition: **v1.10, 12 November 2026** — M10 implementation/local verification, immutable applied schedules, durable due-item generation, explicit actual outcomes, partial expected-report coverage and focused M11 handoff. Preliminary interrupted/failed checks and final follow-up scope are preserved in the evidence.

## M11 — Shared expenses, private funding, and joint funds

**IN_REVIEW** as of 16 November 2026. M12 is ready for local development. Hosted workflow results and a reviewed revision are outstanding.

| Area | Handoff for M12 |
| --- | --- |
| Verified source | `12280ca4a5a871fea83d00eed540960bba96dc6aef0bc8a51e2d7c78119145d2` over 445 source/configuration files. Reproduce with `node scripts/source-fingerprint.mjs`. HEAD is `1903eb1`, with M10 and M11 in the working tree |
| Financial data | V11 stores versioned payer and beneficiary allocations, responsible-adult snapshots and signed obligation entries. Use `HouseholdStore.balances` for cumulative member positions. A revision's net change can be zero after a correction |
| Application entry points | `HouseholdMath`, `HouseholdService`, `PrivateFundingService`, `HouseholdReferences`, `HouseholdRecurringAdapter` and `HouseholdReports`. The ledger exposes `SharedFinancialCommands` and `SharedFinancialDetails` |
| Shared and private effects | Only the member-funded portion creates obligations. A joint contribution or private funding link alone cannot settle an obligation. Reclassifying an existing private payment preserves cash. Shared corrections detach links consistently. Only the adult who owns a private link may read or unlink it |
| Consumers | Reports, monthly budgets, transaction and revision views, and explicit recurring posting use the shared allocation. Frontend `features/household` provides split review, account funding, refunds and versioned retries. Nine HOUSE operations bring the API to 83 |
| Evidence | SPLIT-01–04 and SPLIT-08–10 have local evidence, including permissions, refund/correction deltas, no duplicate cash, dependent responsibility and a packaged two-adult workflow. See the [verification record](m11-verification.md) |
| Next development | M12 owns SPLIT-05–07, two-party settlement and reversal, departure checks and member statements. Reauthorize both parties, use the current outstanding balance, retain each original responsibility snapshot and keep private links out of shared responses |
| Later consumers | M15 reuses the shared commands for CSV imports, M17 consumes the outbox, and M18 covers the new tables during privacy deletion. Release qualification and rollout remain with M19–M22 |

The [household guide](household.md) lists the exact routes, tables, lock/authorization boundaries and fixtures. The [pre-launch contract transition](api-contracts.md#m11-pre-launch-schema-transition) explains the frontend 0.11.0 requirement and the precise CI exception for this transition.

## M12 — implementation and local verification handoff

Status is **IN_REVIEW** pending hosted CI and review. The working tree on `03094af` has fingerprint `ebb695c7a2c6788b1471e8d67e87dd378147dfbc4dcecc2fab5e266db0a61afd` across 459 source and configuration files. Recompute it with `node scripts/source-fingerprint.mjs` before relying on this revision.

| Handoff item | Verified behavior and downstream use |
| --- | --- |
| Scope | FR-30 and FR-32. Eight settlement operations plus history, own departure statement, leave and remove. The household hub links to the list, detail, history and departure screens. |
| Financial writes | `SettlementService` locks the workspace and rechecks both balances. Only the counterparty confirms a proposal or a reversal. Each confirmed decision appends opposite obligations. Private funding remains optional and visible only to its owner. |
| History and exit | `HouseholdHistoryService` implements `FinancialExitPolicy`. `WorkspaceService` checks membership version, outstanding obligations, pending decisions, dependent responsibility and ownership before ending access. The statement includes historical shares and signed obligation changes for its requester. |
| Persistence and reporting | Flyway V12 adds proposals, reversal requests and shared change history. `SettlementReports` supplies the requester's as-of household position under OUTSTANDING. M13 can add a distinct receivables source there and reuse the M07 cash and reference guards. |
| Later consumers | M15 should reuse settlement commands and private funding reference checks for imports. M16 can use the authorized statement and history projections. M17 must reauthorize notification recipients. M18 owns privacy deletion and retention. |
| Evidence | SPLIT-05–07, competing confirmations, owner-as-nonparty denial, funding privacy, refund and reversal effects, post-exit denial and a real two-adult download/leave workflow passed. See the [settlement guide](settlements.md) and [test results](m12-verification.md). |

## M13 — Clients, invoices, receipts and withholding

**IN_REVIEW** on 17 November 2026. Local acceptance passed on the working tree based on `5496c41`. The source fingerprint is `abb8278df560c3cc47be38fb34d6bb29bf27d5a0e73e9f5bd07fb593ce65e065` over 484 source and configuration files. Hosted CI and review are pending.

| Handoff item | Interface or verified behavior |
| --- | --- |
| Financial commands | `InvoiceService` owns tracked invoices, lifecycle changes and client references. `ReceiptService` registers new cash, existing income or withholding-only events and replaces their complete allocation sets. Use the receipt ETag and command key on replacement. |
| Money and storage | `InvoiceAmounts` checks cash and receivable limits. V13 persists immutable revision rows. A workspace write lock serializes competing allocations. `FreelanceReferences` prevents a generic edit or void from bypassing an active allocation. |
| Reads and ownership | Only a freelance owner can read their clients, invoices, receipt positions or allocation history. The ledger accepts a scoped client filter. `InvoiceReports` contributes receivables through the report end date and withholding in the requested period. |
| M14 entry point | Implement `ReceiptClaimAllocations` under the existing transaction and cash limit. Verify remaining recovery, classification effects, budget totals and the tax worksheet's treatment of dated withholding. Start from the [receivables guide](freelance-receivables.md). |
| M15, M17, M18 | First register an imported income with `existingEventId`, then replace allocations on that receipt. Keep reminder payloads identifier-only. Run `FreelanceRetention` before deleting the owner's ledger or workspace. |
| Release artifacts | Frontend 0.13.0, 108 OpenAPI operations, Flyway V13, no new runtime dependencies. The API also advertises frontend 0.12.0. The [verification record](m13-verification.md) lists executed checks and remaining release gates. |

## M14 — Business classifications, recoveries, equipment and tax worksheet

**IN_REVIEW** as of 24 November 2026. Implementation and local acceptance are complete; hosted CI and review remain outstanding. M15 was READY at this handoff; see Current dispatch for the latest state.

| Handoff item | Verified behavior / consumer instruction |
| --- | --- |
| Scope | FR-33 and FR-37–FR-40; business classifications and mixed use, client reimbursement claims and receipt recoveries, equipment records, April–March tax worksheets, separate freelance reports and due-event production. No statutory tax or depreciation engine. |
| Source identity | `ac647ff96c5b44b71e39fa53074e46d261fda48e6c0b4e9dcfb4f288ceb7e658` over 505 source/configuration files. HEAD `f6959e7`; final migration/test/documentation changes remain uncommitted. Unrelated `.classpath` and `.project` edits were preserved. |
| Entry points | `BusinessController`, `BusinessService`, `TaxService`, `BusinessMath`, `BusinessStore`, `JdbcBusinessStore`, `TaxDueNotices`; frontend `features/freelance` business, claim, equipment and tax pages. See the [business guide](freelance-business.md) for routes and boundaries. |
| Financial effects | Classification changes no cash. Operating consumption uses the exact business share. Cumulative refund rounding prevents fractional refunds manufacturing paise; backdated refunds refresh every affected budget month. Reimbursable costs, recovery, equipment and tax cash remain distinct measures. |
| Receipt and claim limits | `BusinessService` implements `ReceiptClaimAllocations` inside the receipt transaction. Invoice cash plus claim recovery cannot exceed actual receipt cash; withholding is noncash. Claims cannot reserve more than net paid cost or recover more than expected. Waiver releases only the unpaid reservation. Retain all allocations during replacement. |
| Tax and equipment | Missing estimate and gap are null; zero is valid. Actual dated withholding and active payments reduce the gap; planned dates do not. Unlink preserves cash and TAX classification and reopens completed planned items. Equipment disposal is editable metadata; sale proceeds need a separate income entry. |
| Security and commands | Private freelance-owner access, writable-area checks, composite workspace references, immutable history, serialized allocations, durable idempotency and conditional versions. Estimate creation requires `If-None-Match: *`; edits/deletes use `If-Match`. Generic ledger corrections respect linked-record guards. |
| Database and compatibility | Flyway V14 adds business records and projections. V14.1 replaces the refund view with a workspace-partitioned window and preserves V14's checksum. Frontend 0.14.0 is the sole advertised compatible version because older receipt editors cannot preserve recovery rows. 125 implemented API operations; 17 added for M14; generated contract/types verified. |
| M15 imports | Call financial commands, then explicit classification/receipt enrichment; do not insert directly into projections or business tables. Imported existing income can be registered through `existingEventId` before allocation replacement. Undo must recheck claims/equipment/tax/receipt references; unlinking a worksheet payment alone does not void cash. |
| M16 exports | Use canonical classified contributions for totals and original revisions for cash history. Export classification/history, claim positions and complete receipt allocations, equipment and worksheet associations. Distinguish current claim balances from selected-period cash measures. |
| M17 / M18 | `TAX_PAYMENT_DUE` carries resource IDs only and is emitted once per due pending item. Delivery must reload access, preferences and completion state. `FreelanceRetention` deletes business children before M13 roots under deletion-policy guards. |
| Backend evidence | 256 distinct tests: 93 unit/architecture + 163 integration, zero failures/errors/skips. Executed in batches; all eleven coverage gates and packaging subsequently passed. All 250 backend POM/source inputs matched the isolated build. Freelance coverage: 99.16% lines, 82.04% branches. |
| Frontend/live evidence | 84 unit tests, 140 desktop/mobile browser checks, lint/typecheck/build, accessibility checks, independent packaging and real M13/M14 API/PostgreSQL workflows passed. Cash, recoveries, tax unlink and report totals reconciled. |
| Assets and security | Initial JS 137,869 gzip bytes; largest lazy route 29,719 bytes. npm: nine moderate development-only findings, zero high/critical; OSV: zero findings for 180 Maven packages on 23 November. Source secret scan: zero findings. No runtime dependency was added. |
| Evidence and remaining acceptance | [M14 verification](m14-verification.md) records exact logs, source identity, query-plan evidence and limitations. Task API/frontend processes and Compose services were stopped with volumes preserved. Hosted CI/review, production deployment/load/recovery and public launch remain pending with their owning modules. |

Change history addition: **v1.14, 24 November 2026** — completed local M14 acceptance, retained migration checksums, recorded isolated-build evidence and made the M15 handoff ready.

## M15 — implementation and verification handoff

**DONE** as of 27 November 2026. Implementation, local acceptance and all four hosted CI workflows passed; PR #16 was merged under the user's authorization. **M16 is READY** and has not started.

| Consumer / boundary | Reusable contract |
| --- | --- |
| API / deployment | Ten IMPORT operations; 135 implemented operations in total. Frontend 0.15.0 and previous 0.14.0 are supported; SERVICE-INFO advertises IMPORTS and limits. V15 adds import staging/receipts and CSV event provenance. V14 and V14.1 checksums remain unchanged. |
| Upload / mapping | Owner-only, active account, encrypted private object; 5 MiB, 2,000 rows, 50 columns, 2,000 characters/cell. Choose UTF-8 delimiter at upload. Explicit column/date/amount mapping; validate against the uploaded header. Five attempts/hour/user, one upload/validation per user. Uncertain upload retries reuse the original key/account/delimiter/bytes. |
| Review / money | No financial writes before confirmation. Explicit IMPORT/SKIP/LINK; corrections use normal account/category/date/split validation. Repeated files and matching rows warn but are not silently removed. One same-area transfer creates both sides; the second statement links to it. Cross-area transfers use the existing manual workflow first. Household expenses require the joint account as sole payer and explicit beneficiaries. |
| Matching / performance | One bounded area/date snapshot feeds request-local `CandidateIndex`; exact signed amounts, account direction and nearby titles, at most ten suggestions per row. No automatic links. A 5 MiB/2,000-row preview against 10,000 events took 1,602 ms locally, with no money/capacity changes; the 30-second transaction timeout remains. |
| Commit / jobs | If-Match and exact acknowledged counts; reserve new-event capacity before queueing. HEAVY jobs recheck current verified identity, security version, ownership and lease inside each financial transaction. Row command, ledger effect, provenance and durable receipt commit together. Deterministic row keys survive retries. Cancellation retains successful rows; failure/expiry releases unused capacity. |
| Undo | Paged preview (50 default / 100 maximum), up to 100 selected IDs per confirmation. Only unchanged created events; never LINK targets. Household reversal uses household policy. Current edits, refunds, links, private funding and business classification prevent automatic undo; recheck after queueing. Reversals preserve history. |
| Authorization / privacy | Import content belongs to the original uploader who must still own the area. Replacement owners and household members cannot read that file. At 24 hours, reads and UI hide raw/normalized preview and drafts; cleanup removes staging and encrypted objects while retaining minimal receipts. Private purge requires DELETING; shared retention belongs to M18. |
| Frontend / cache | Lazy imports list/detail, memory-only guarded drafts, exact count confirmation, scoped query tags, visible-only bounded polling, deadline refresh and authorization-stop behavior. Imported transaction details expose authorized source links. Reports, accounts, budgets, household, invoice and recurring caches refresh after progress. |
| M16 / M18 | Reuse M02 encrypted objects, durable jobs, cursor/auth patterns and M15 retention contributors. Exports need their own consistent snapshots, requester-only status/download and formula-safe text encoding. Never expose import staging or reuse import command keys. M18 coordinates receipt deletion before parent private ledger purge and shared anonymization. |
| Requirements / API ownership | IMPORT-*; ten import API operations and their schema/type ownership verified. Specialized invoice/classification enrichment stays with the existing M13/M14 workflows; account exports remain M16. |
| Backend evidence | 108 unit/architecture + 184 integration = 292 distinct passing tests in documented batches. All 21 ImportsIT cases reran after the final matching optimization. Twelve coverage gates passed; imports: 99.26% lines / 86.14% branches. All 268 canonical backend source/POM files match the isolated build. |
| Frontend / packaged evidence | 88 unit tests; 156 distinct desktop/mobile browser cases across the full and targeted runs; lint/typecheck/build/assets/contracts passed. Verified JAR and built frontend imported real synthetic CSV through durable workers, reconciled cash/reports, navigated source links and undid both rows correctly. |
| Security / assets | OSV: zero findings for 183 Maven packages on 26 November. npm: nine existing moderate development-only lint findings, zero high/critical. Source secret scan: zero findings. Initial JS 138,644 gzip bytes; import detail route 32,643 bytes, within budgets. |
| Source / current baseline | The 26 November fingerprint `7ec393b542dc3d5604164f057662654306245c159ba08694646dbf63abfefd5a` and JAR identify the historical local checkpoint. PR #16 added a clean-install lockfile repair and passed hosted CI before merge. Use [repository synchronization](repository-sync-2026-11-27.md) for subsequent dependency changes and current artifact evidence. Test services stopped; volumes preserved. Later operational/release gates remain open. |

**Minimal M16 read set:** [M16 plan](implementation-plan.md#m16--authorized-exports-and-account-archives), [CSV guide](imports.md), [data exchange API](03-api-contract.md), M02 storage/job handoff, and the specific report/read-model handoffs required for export scope. Code entry points are `modules/dataexchange/application/{ImportService,ImportStore,ImportJobs}`, `modules/dataexchange/infrastructure/ImportRetention`, platform object/job ports, `features/imports/importApi.ts` and `ImportPage.tsx`. Use [M15 verification](m15-verification.md) for executed checks and source identity before extending these contracts.

Change history addition: **v1.15, 26 November 2026** — completed M15 local acceptance, resolved populated-ledger preview performance, verified packaged import/undo, recorded source/security evidence and made M16 ready without starting it.

Change history addition: **v1.15.1, 27 November 2026** — preserved and published M15, repaired clean-install dependency drift, passed hosted acceptance, merged authorized compatible dependency updates and recorded the standing commit/push preference. M16 remains unstarted.

### M16 — Implementation and verification handoff

Status: **DONE**. Implementation, packaged acceptance and all four hosted workflows passed for `93a1090`. Use [export contracts and file meanings](exports.md), [M16 evidence](m16-verification.md) and [PR #18](https://github.com/pkr-9/personal-finance-tracker/pull/18).

| Contract / consumer | Implemented handoff |
| --- | --- |
| API / deployment | Four EXPORT operations; 139 implemented operations total. Frontend 0.16.0 and previous 0.15.0 are supported; SERVICE-INFO adds EXPORTS. V16 creates export roots and the active-request/expiry indexes. Prior migration checksums are unchanged. |
| Period exports | TRANSACTIONS for any authorized area; HOUSEHOLD includes shared allocations; FREELANCE includes cash, current full-history invoice/claim positions and dated noncash withholding. Required inclusive from/to; explicit date ranges are not limited by report pagination. Transaction/report actions pass their actual filters. |
| Account archive | Recent authentication plus shared-scope acknowledgement, all retained history in every captured authorized area, profile/policy versions, per-area CSVs, manifest and dictionary. Current positions and historical revisions have distinct meanings. Never combine areas or overlapping report scopes/measures. |
| Privacy | Requester-only status/download, active verified identity/security version and all captured membership versions checked repeatedly, including after storage IO. Removal/rejoin invalidates old exports. Shared datasets exclude private funding references; only the requester's separate account files can include own bridges with both scopes authorized. |
| Snapshot / limits | Read-only REPEATABLE READ across all datasets, four minutes, JDBC fetch 200, 32 MiB artifact, 128 MiB ZIP source content, 1,000,000 output rows. Explicit column allowlists. No plaintext temporary files. No financial writes. Five new requests/hour/user and one queued/running request per user. |
| File / encoding | UTF-8 RFC 4180, exact INR decimals, ISO dates, safe text-formula encoding, scope/timezone/filter metadata. Archive manifests give row counts, types, exclusions and snapshot time; dictionary explains histories and additive measures. |
| Jobs / storage | Fenced HEAVY EXPORT_GENERATE work, scope rechecks, snapshot transaction ends before encrypted upload, digest verification before download, retryable provider failures, no public URLs. Temporary artifacts expire 24 hours after request. |
| Frontend | Lazy area/create, account-data and job-detail screens; memory-only original-intent retry, reauthentication cleanup, visible-only queued/running polling, expired/revoked states, safe bounded authenticated binary download and temporary URL release. |
| M17 | Use protected status links and current scope when delivering completion notices; no attachments or bearer download URLs. Public support and notification delivery are still M17. |
| M18 | EXPORTS retention contributor expires files and recovers exhausted jobs; deleting-identity purge removes cached exports, jobs and command receipts without altering shared financial history. M18 owns orchestration, deadline/restore suppression and final metadata retention. |
| M19 | Qualify object-store lifecycle, keys, memory/concurrency, durable-job and retention alerts, backup restoration and rollback. Local single-export measurements do not establish public mixed-load performance. |
| Requirements | FR-18, export portions of FR-21/FR-40/FR-43 and relevant scoped NFR checks; all four planned EXPORT operations are implemented. Deletion and production acceptance remain separate. |
| Verification | 110 unit/architecture + 199 integration = 309 backend tests; twelve coverage gates; 91 frontend unit and 168 browser tests. V16 clean installation/restart and additive 139-operation API verified. Packaged final JAR exported both formats through real encrypted local storage without changing cash/reports. |
| Capacity / assets | 10,000-event CSV: 24,498 ms / 19,419,826 bytes; archive: 10,347 ms / 25 files. Initial JS 139,027 gzip bytes; export routes 4,085–5,878 bytes. These are local synthetic measurements, within committed limits. |
| Security / preservation | OSV: zero findings in 183 packages; npm: seven moderate development-tool findings, high/critical gate passed. Source and hosted secret scans passed. No dependency versions changed; unrelated IDE metadata and JSON files are excluded from the module commits. |

**Minimal continuation read set:** this handoff, the [M16 guide](exports.md), [M16 evidence](m16-verification.md), `modules/dataexchange/application/{ExportService,ExportStore,ExportSnapshot,ExportViews}`, `infrastructure/{JdbcExportSnapshot,ExportDatasets,ExportRetention}`, V16, `ExportsIT`, and `features/exports`. For M17, additionally read the M17 plan, M02 delivery/outbox contracts and only the relevant producing module's event handoff. Do not reinterpret the hypothetical completed-project portfolio JSON as module completion evidence.

Change history addition: **v1.16.0, 27 November 2026** — implemented authorized exports, full account archives, protected browser downloads and retention hooks; recorded focused acceptance and the exact remaining final checks.

Change history addition: **v1.16.1, 29 November 2026** — confirmed all hosted acceptance checks, recorded the corrected V16 migration assertion and final packaged evidence, completed M16 and made M17 ready without starting it.

### M17 — Implementation and verification handoff

Completed scoped acceptance **3 December 2026** on `codex/m17-notifications-support`. The accepted application revision is `c4151c28f8d3e176199086673aea9b5cb60ee2cb`; [PR #29](https://github.com/pkr-9/personal-finance-tracker/pull/29) records its final documentation checks and merge. The earlier [preference checkpoint](m17-preferences-verification.md) is historical. Current contracts are in [notifications](notifications.md), [support operations](support-operations.md) and [full verification](m17-verification.md).

| Completed area | Contract and evidence |
| --- | --- |
| Preferences | Verified identity; strict IANA/time fields, strong ETag concurrency, independent in-app/email channels, identifier-only audit; essential security mail cannot be disabled. |
| Notices | Thirteen source event types through module-owned `NoticeSource` adapters; transactional import/export completion outbox; bounded invoice due producer; recipient/source/version uniqueness; current identity, membership and resource checks on list/read/delivery/export. Generic protected links contain no financial values. |
| Digest | Durable local-date reservation and minimum 24-hour spacing, DST policy, bounded selection, retry/attempt metadata, revoked/expired suppression and stable provider key. Defaults reserve optional 40 of total 90 attempts/day; essential jobs run first. SMTP acceptance is not delivery or exactly-once evidence. |
| Frontend and guidance | Lazy inbox/settings/support pages, actor-bound caches, safe retries, accessible desktop/mobile flows, current help/limits/service capabilities and preview policy version `local-preview-2026-12-02`. |
| Support | Encrypted intake with separate support keys, HMAC/global/queue limits, actual request UUID receipt, restricted named-login CLI, database audit and state transitions; two-business-day routine acknowledgment target and executable operator procedure. |
| Export / retention | Five new account CSV datasets; current-scope path redaction; bounded `NotificationRetention` and `SupportRetention`; DELETING-state guard and identity-before-job lock order. M18 assembles orchestration and restore suppression. |
| Verification | Hosted 142 unit/architecture + 230 integration tests, fourteen coverage gates, 91 frontend unit tests and 182 browser cases passed. Local M17/platform recheck and packaged workflows passed. Notification coverage: 99.19% lines / 86.14% branches; support: 90.09% / 84.13%. |
| Contract / security | 144 implemented API operations; compatible frontend 0.17.0/0.16.0; zero breaking contract changes. OSV zero findings in 183 packages; npm zero high/critical with seven existing moderate development-tool findings; source/hosted secret checks passed. |

**Minimal continuation read set:** this handoff and M18's plan; `modules/notification/application/{NoticeService,DigestService,NotificationArchive}`, `infrastructure/NotificationRetention`; `modules/support/application/SupportStore`, `infrastructure/{SupportRetention,JdbcSupportStore,SupportCipher,SupportOperator}`; migrations V17/V17.1/V17.2; `M17IT`/`NotificationPreferencesIT`; frontend `features/notifications`, `features/support`, `features/identity/PolicyPage.tsx`; and M16 archive/deletion contributor contracts. The event matrix lists relevant producer adapters; inspect only the ones touched by the next change.

**M18 responsibilities:** mark identity DELETING and revoke sessions before invoking private contributors; preserve lock ordering; iterate bounded purges with durable retries/deadlines; account for support operator audit cascade and anonymous support age expiry; integrate all private/shared-data rules, platform audit retention, suppression manifests and restored stale delivery prevention. Retention hooks alone are not a public account-deletion feature.

**Verification work area:** `.artifacts/m17-verification` contains a matching 327-file source/POM copy. Full suite and targeted correction logs are preserved locally; the final complete hosted suite independently verifies the exact accepted commit. Packaged services were stopped with volumes preserved. Unrelated IDE metadata and both root JSON files remain unchanged and excluded from commits.

Change history addition: **v1.17.0, 3 December 2026** — completed notices, controllable daily digests, support operations and public guidance; recorded local/hosted/packaged acceptance and made M18 ready without starting it.

**M16 repository closeout:** PR #18 was merged only after all four final-head checks passed. The fresh main security run on 2 December discovered the newly published [cross-spawn advisory](https://github.com/advisories/GHSA-ghv9-86vm-4v8m) in the unchanged frontend lockfile. [PR #28](https://github.com/pkr-9/personal-finance-tracker/pull/28) updates only that transitive dependency from 7.0.6 to 7.1.2. All four hosted workflows passed on `7afa29e` before merge `025558f2bdb0b0ef3babc4d7597c4698d6982542`. Local `main` and the M17 branch were fast-forwarded to that merge. Fresh npm audit: zero high/critical, seven existing moderate development-tool findings; hosted OSV: zero findings in 183 backend packages; hosted secret scan passed. No application implementation changed in the security PR, and SHA-256 checks confirm the five preserved unrelated files are unchanged.

### M18 — Implementation and verification handoff

Completed scoped acceptance **4 December 2026** on `codex/m18-privacy-retention`. Accepted application revision: `7594645e0f500e114aa46c2acf355008505085de`; [PR #30](https://github.com/pkr-9/personal-finance-tracker/pull/30) records final documentation checks and merge. Use the [privacy guide](privacy-retention.md) and [verification record](m18-verification.md).

| Completed area | Contract and evidence |
| --- | --- |
| Account deletion | Export-first disclosure, recent authentication, saved high-entropy receipt, explicit shared/backup/sole-owner acknowledgments, immediate DELETING state and access revocation. Ownership transfer is required while another active adult remains; debt does not block privacy deletion. |
| Durable erasure | Dedicated bounded queue with retry/deadline state; all five private contributors plus area/shared/security cleanup. Provider or manifest failure retains a pending request. Completion requires verified independent evidence and database completion. |
| Shared records | Amounts, dates, allocations and financial relationships survive; actor identity, private bridges and authored labels/free text are removed. Former/dependent participants and cancelled pending decisions preserve accounting meaning. Recurring financial template structure remains intact while identifying text is removed and affected future plans stop. |
| Closure/inactivity | Explicit closure freezes writes, keeps authorized read/export for 30 days, then purges within 30 further days. Inactive households require 24 calendar months and accepted notices to every active adult before the notice period starts. Foreground activity cancels notice. Unverified identities expire after seven days. |
| Independent manifest | Separate encrypted UUID/date-only entries and catalog, versioned independent keys, locks, atomic verified writes and missing-entry detection. Pending entries do not expire; completed entries persist 42 days. Never recreate a missing manifest to bypass recovery. |
| Recovery/readiness | Every startup fences API/jobs, verifies the manifest, revokes restored credentials/deliveries, reapplies completed deletion and expires temporary data before readiness. Actual old SQL snapshot restoration passed. The management listener reports 503 during failed recovery and is inaccessible through the public API port. |
| Storage/retention | Per-object cross-process upload/delete serialization; deleted identities cannot reserve new uploads. Inventory covers imports, exports, support, notices, tokens, logs, audit, jobs and orphan metadata. Production log rotation and purge-deadline alert expressions are committed; external enforcement remains M19. |
| Frontend/API | Lazy privacy, receipt and closure pages; safe uncertain-response retry, memory-only receipts and read-only closure states. Four new operations; 148 implemented total, 144 planned operation identifiers, frontend compatibility 0.18.0/0.17.0. |
| Verification | 161 unit/architecture + 246 integration = 407 backend tests, fifteen coverage gates; 91 frontend unit and 194 browser cases. Local privacy coverage 97.67% lines / 84.46% branches. Packaged real five-minute deletion plus independent-manifest old-snapshot suppression passed. |
| Security/preservation | OSV zero findings in 183 packages; npm zero high/critical with seven existing moderate development-tool findings; secret scans passed. Current contents of all five unrelated files are preserved and excluded from module commits; see the checkpoint detail in the evidence. |

**Minimal continuation read set:** this handoff, [privacy guide](privacy-retention.md), [M18 evidence](m18-verification.md), M19 plan and operations chapter; `modules/privacy/application/{PrivacyStore,PrivacyWorker,PrivacyFence,DeletionManifest}`, `infrastructure/{JdbcPrivacyStore,JdbcAreaErasure,FileDeletionManifest}`, `config/PrivacyConfiguration`, V18 `privacy_lifecycle`, `M18IT`, `PrivacyRecoveryTest`, `DeletionManifestTest`; application profiles, `logback-spring.xml`, `infra/init-local.ps1` and `infra/privacy-alerts.yml`. Read the object-store lock/timeout implementation only when configuring its provider. Existing contributors are inventoried in the guide.

**M19 responsibilities:** restricted durable manifest/key mounts outside database snapshots; independent key/manifest recovery; off-host encrypted backup age at most 35 days; 30-day logs even during shutdown; 90-day aggregate metrics; delivered deadline/readiness alerts; provider lifecycle/timeouts; independent frontend/backend deployment, rollback, measured RPO/RTO and cost proof. Every-startup reconciliation currently signs everyone out and revokes pending invitations/verification links. Replace this only with a tested durable restore-epoch mechanism. M20 owns unknown legacy text attribution; M21/M22 own launch qualification.

**Verification work area:** `.artifacts/m18-verification` matches all 348 backend source/POM files; its source manifest and packaged evidence remain local. The actual pre-deletion SQL snapshot was restored into a different new synthetic database, leaving the independent manifest unchanged. Restored identity, area, object, session, token, support and preference counts were zero before readiness, with one reapplied completed deletion. All synthetic services are stopped with volumes preserved.

Change history addition: **v1.18.0, 4 December 2026** — completed privacy deletion, shared redaction, closure/inactivity schedules, retention and independent restore suppression; recorded local/hosted/packaged acceptance and made M19 ready without starting it.

### M19 — Implementation and verification handoff

Started 4 December 2026 on `codex/m19-operations`, based on M18 merge `295af049032fab765705d9f0f437b0ebf5a4c293`. Preserve the five unrelated IDE/JSON files using `.artifacts/m19-preserved-files.json`.

Completed local container acceptance **10 December 2026**. Application revision `a1c1b67a7ac880056a2c918b41cd7ee852b79fd9` passed all five hosted workflows. [PR #32](https://github.com/pkr-9/personal-finance-tracker/pull/32) records final operating corrections, exact-head CI and repository closeout. No application schema/API change: schema 18, current/prior frontend compatibility 0.18.0/0.17.0.

**Owner direction:** a domain, server and Cloudflare are available; prepare and verify locally in containers for now. Hosted deployment is deferred. No server, DNS, cloud provider or production data change has been made. Read the [operations runbook](deployment-operations.md) and [M19 evidence](m19-verification.md).

| Completed area | Contract and evidence |
| --- | --- |
| Delivery | Independent static/API images from verified artifacts; loopback HTTPS; non-root read-only containers; strict static routing/cache/CSP; private management endpoints; mounted secrets. Patched final API/frontend scans contain zero high/critical findings on 10 December. |
| Database | Verified TLS, login-disabled schema owner, migration SET ROLE, runtime DML-only grants and read-only backup login; real role integration test. |
| Release/rollback | Hashed artifact inventories, all five exact-main checks, manual scan/SBOM-gated promotion. Independent local activation, API pre-backup, same-schema rollback restriction and failure records. Both unhealthy-candidate drills recovered the prior image; API recovery reattached providers/monitoring. Prior asset sets are bounded and collision checked. |
| Recovery | Consistent exported SQL snapshot/custom dump/financial controls, encrypted restic repository, strict 35-day forget/prune, fresh-target restore and current independent M18 suppression before readiness. Local restore 184.60 seconds; snapshot age 404.45 seconds. |
| Observability | Private Prometheus/Alertmanager, TLS probe, 90-day daily coverage history, bounded local alert receipts, 19 operations + 3 privacy rules, dashboard, prepared Alloy adapter; delivered firing/resolved alerts. Thirty-day stopped-log expiry and unknown-cost alerts are tested. |
| Verification | 408 backend tests, fifteen coverage gates, 91 frontend unit tests, full hosted browser suite, actual final-image HTTPS/browser smoke, 18 operations tests, source/hosted security and configuration checks. |

**Minimal continuation read set:** this handoff, M20's plan, [operations runbook](deployment-operations.md), migration chapter and M07/M09/M10 handoffs. Relevant entry points: `scripts/rehearsal.py`, `scripts/activate-local.py`, `scripts/ops/backup.py`, `scripts/restore-drill.py`, `infra/database/control-totals.sql`, backend `db/operations`, `DatabaseMigrations`, M18 recovery fence and `DeploymentRolesIT`. Source environment `.local/finance-m19-f0cd1978`, restored environment `.local/finance-m19-f8e659df`; use immutable active image IDs in the evidence. Recovery always creates a fresh destination. Never downgrade or overwrite the database as ordinary image rollback.

**Mandatory deferred launch work:** implement/qualify off-host backup transport and schedules, independent manifest replication and key recovery without the original host; actual domain/Pages/certificates, host encryption/reboot/unlock, external synthetic journey/owner alerts, protected registry release, complete infrastructure scans and verified ₹4,000 provider costs/quotas. These remain M21/M22 gates, not evidence already supplied by Docker volumes. M20 may proceed locally; public launch remains held.

Change history addition: **v1.19.0, 10 December 2026** — completed the owner-approved local container scope, recorded deployment/rollback/monitoring/recovery evidence and preserved mandatory hosted qualification for later launch work.

### M20 — Implementation and verification handoff

Started 11 December 2026 on `codex/m20-legacy-migration`, based on M19 merge `f52410e33820908cbf1321a1ebb9ee01fc2e92eb`. Local synthetic data only; no real-data preservation/reset decision has been inferred. Preserve all six unrelated files recorded in `.artifacts/m20-preserved-files.json`, including the owner's new `.gitignore` addition.

Completed local acceptance 12 December 2026. Implementation revision `3e65d3af9f0ca088821ecb0004bc8b30f3c107a0` passed all five hosted workflows; [PR #33](https://github.com/pkr-9/personal-finance-tracker/pull/33) records final closeout. Read the [migration runbook](legacy-migration.md) and [evidence](m20-verification.md) before using the tooling.

| Completed area | Contract and evidence |
| --- | --- |
| Conversion | `scripts/legacy-migrate.py`, `scripts/migration/{export.sql,transform.py,sql.py}`. Exact original four-table export; stable UUID/category mapping; per-user/month controls; explicit adult/email/policy proof and category decisions; every exception blocks loading. No actual balances or household splits inferred. |
| Fresh target | Schema V20; immutable prior Flyway files. Private workspaces and explicitly reconstructed account; exact events/postings/report effects; normalized budgets with alerts off; paused monthly/weekly rules and six-date previews. Atomic load, failure rollback, exact-package replay, nonempty-target refusal. |
| Security/privacy | No public migration route. Executor accepts only validated synthetic contexts, exact reviewed digests, matching tool/schema and stopped API. Runtime denied legacy/metadata tables. Identity deletion cascades mappings. BCrypt compatibility and Argon2 upgrade verified. |
| Retirement | Removed duplicate legacy frontend/backend and unused dependencies/configuration; original source fixtures retained. JDBC-only backend, one session/client path, ArchUnit/lint/bundle restrictions. Fifteen coverage gates retained; original legacy gate retargeted to active exact-money/ledger rules at unchanged thresholds. |
| Compatibility | Additive `Account.legacyReconstructed`; generated OpenAPI/types updated; 148 operations; current/prior versions 0.18.0/0.17.0. Runtime API shape remains compatible. |
| Verification | 394 backend tests, 77 frontend unit tests, 196 browser tests, 29 migration/operations tests. Actual CLI refusal/load/replay, HTTPS/browser balance controls, encrypted backup and zero high/critical findings in both exact runtime images. |

**Minimal M21 read set:** this handoff, M21 plan, technical verification chapter, M19/M20 evidence and operations/migration runbooks. Relevant tests: `LegacyMigrationIT`, `DeploymentRolesIT`, `M18IT`, `EnvironmentSafetyTest`, `scripts/tests/test_migration.py` and `e2e/accounts.spec.ts`. Do not resurrect retired runtime paths from historical handoffs. Original fixtures live in backend `src/test/resources/fixtures/legacy/`; old `db/schema.sql` is deliberately retired.

**Rehearsal evidence:** `.local/finance-m19-35e1a152`, release `17c49774908447ce90a4a8de314ff599`, schema 20. Reviewed synthetic package digest `b78b508f50e3d8aec9610a275b369d4654e46695ec071c8132b7c58b377ebfb5`; exact JAR/image and backup identities are in the evidence file. Context contains package/control/browser/backup records; `.artifacts/m20-*` contains private detailed logs. Never print or commit source exports, password hashes, SQL or eligibility evidence. The source snapshot is separate from the populated target; no reset is supported.

**Remaining launch decisions:** actual legacy data existence/preservation, real eligibility proof, private export retention and reviewed live migration transport are unresolved environment gates. Current executor has no production override. M19 off-host scheduling/replication, independent key recovery, real providers/DNS/alerts/costs and public-launch gates remain mandatory. Before target writes, rollback may reopen the preserved frozen source; after new writes, recovery must preserve and reconcile them. No database downgrade or blind old-source restore is authorized.

Change history addition: **v1.20.0, 12 December 2026** — completed local legacy conversion/replay and runtime retirement; recorded checks and minimal M21 prerequisites, retaining all live-environment gates.

### M21 — Integrated release qualification

Started 12 December 2026 on `codex/m21-release-qualification` from M20 merge `fe44d7253644bb6ea81b0b606c9902e3c64ed1a6`. The six unrelated files match the previous preservation record. The first increment covers traceability and isolated cross-feature journeys over HTTPS using synthetic identities and local providers. M22 remains blocked while any release gate lacks evidence.

**First checkpoint, 12 December.** Read the [measurement record](m21-verification.md) and [review index](m21-coverage.md) before the next increment. The index checks 44 functional requirements, 18 non-functional requirements, 28 financial cases and 144 planned plus four additional operations. It locates relevant suites and permissions. Full runtime coverage remains open.

**Candidate.** Application commit `14cef7aef692f4ecc230cf38563692438af46d81` corrects static asset caching and gzip delivery. The final local release `e5ce284d0c8c44d3bd94e1ae0f1d6b24` is in `.local/finance-m19-0a30fae4`. Earlier runs `42b17902` and `bf57015e` predate the final fix. Keep all credentials, fixtures and detailed reports private. Use a fresh isolated project to repeat writes.

**Results.** Personal, shared and freelance totals reconcile across the API, real browser and CSV exports. The 5 MiB, 2,000-row import preview took 5.68 seconds. Repeated confirmation produced exactly 2,000 matching rows in 241.349 seconds. Two other readers completed 290 reads. The household route dropped from 512,082 to 174,185 same-origin bytes. Both rebuilt images passed the refreshed high/critical scan. The local operations suite now has 39 passing tests.

**Second checkpoint, 12 December.** See the [scale and recovery report](m21-scale.md). The first 20-session, 30-minute run on project `finance-m19-379c5f50` had 6,848 actions and one 503 after a committed shared expense. Replaying the exact command matched the original event, 676 expenses remained and the shared report reconciled. A 100-user backup restored 24,432 events with unchanged totals and 99 identities after one subsequent deletion. Original and restore projects are stopped. Keep their evidence private. The original load result remains failed.

**Revised candidate.** The next build shortens the import scan, allows notification foreign keys during workspace serialization, separates undeliverable references from delayed jobs, and corrects the preview text. The fresh project `finance-m19-64cb32bc` uses release `a484d5c5ae9e471faf1908784707d3c4`. The isolated Maven verification directory is `.artifacts/m21-recheck`. Use `scripts/qualify-scale.py` for phase reports and `scripts/qualify-metrics.py` for private, time-bounded Prometheus observations. Preserve existing samples, including errors, across interruptions. Never restart a timed phase over a populated fixture.

**Third checkpoint, 12 December.** Build `c5c4844` passed the three cross-feature journeys, then failed at the first large export with three database timeouts. That project is stopped. The replacement is under verification in `.artifacts/m21-export-check` with a fresh rehearsal `finance-m19-b9865b1e`. See the [failed limit check](m21-scale.md#revised-build-and-failed-limit-check).

**Fourth checkpoint, 12 December.** Application `851dec4`, release `29a949833a614a23866057d8b2c15c2a`, project `finance-m19-b9865b1e`. Both large exports matched 9,980 expenses and 998,020.00 per area. One automatic timeout retry and the incomplete browser byte readings are preserved in the [candidate evidence](m21-scale.md#grouped-export-candidate). Browser retry, deletion preview, storage and SMTP failures, database restart, API kill, synthetic disk pressure and 49 pilot actions passed their reconciliation checks. The 100-user project is populated. Do not run the seed or disruption steps again there.

**Regression checkpoint.** 398 backend tests, 15 coverage gates, 196 browser tests, 49 operations tests and the normalized API contract passed. See [controller outcomes](m21-api-outcomes.md) and [separate HTTPS checks](m21-scale.md#browser-and-interruption-checks). The sustained run began at 21:48 IST on 12 December. Inspect `.artifacts/m21-sustained.log` and the private `m21-{phase}*.json` under `.local/finance-m19-b9865b1e` before continuing. Leave the running project and monitoring services untouched through the mixed, burst and soak phases. Collect metrics with `scripts/qualify-metrics.py` against completed samples.

**13 December recovery.** The first attempt on the grouped export build stopped after six recorded minutes. [Local restoration](m21-scale.md#restoring-the-interrupted-project) preserved 22,615 events and excluded the deleted account. Both old projects are stopped. A new project `finance-m19-6fee17ae` reuses the same paired release images with independent data and credentials. Inspect `.artifacts/m21-resumed-sustained.log` and the private phase reports in that project. The runner now checks continuity before accepting any phase. All 51 operations tests pass.

**Independent runner.** The new synthetic project passed the three journeys, 100-user seed and both 10,000-event checks. The timed workload started on 13 December at 07:12 IST with `--collect-metrics`. On resuming a paused chat, check the two `.artifacts/m21-resumed-sustained` files (`.log` and `.err`) and the modification times of `.local/finance-m19-6fee17ae/m21-*-samples.json`. Do not start another run while the original process is active. Look for each phase's final JSON, continuous activity, zero errors, reconciliation and matching Prometheus reports. Follow the [separate sessions procedure](m21-scale.md#running-in-separate-sessions) if necessary.

**Search correction.** The first uninterrupted run finished all three phases on 13 December. It failed on 17 title searches in the two full ledgers. The source project is stopped. See the [observations](m21-scale.md#endurance-failure-on-13-december) and [new candidate](m21-scale.md#search-correction-candidate). Revision `501578c` adds workspace and event equality to the current revision join. The next run uses `.local/finance-m19-4816866a`, release `f54d58890e294a0780449a6f8372058a`, backend verification in `.artifacts/m21-search-check`, and separate output `.artifacts/m21-search-sustained.log` and `.err`. Check these files and the matching phase reports before starting or stopping any services.

**Final local results, 13 December.** The corrected build passed 398 backend tests, 15 coverage checks, normalized API contract, 77 frontend unit tests, 196 browser tests, 52 operations tests and 18 real local route checks. The API observation table regenerated without differences. All [three timed phases](m21-scale.md#final-local-workload-on-13-december) finished with 27,981 actions, no unexpected errors and matching balances. Independent component rollback and reactivation passed. The [verified restore](m21-scale.md#final-recovery-and-retention) kept 31,836 financial events and excluded the retired identity and old sessions. The original, interrupted and failed results are preserved. All project containers are stopped. No workload is pending. Do not rerun the same fixture.

**Next work.** Review the [release decision and outstanding gates](m21-release-review.md). The owner confirmed no external evidence yet and requested continued local container execution. No production steps, real accounts, hosted services or public registration are authorized by this rehearsal. M22 remains blocked.
