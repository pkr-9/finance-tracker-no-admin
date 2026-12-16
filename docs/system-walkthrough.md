# How the implemented system works

This guide follows the application tested at revision `501578c` on 13 December 2026. The [design chapters](technical-specification.md) record the original choices. The [project overview](project-overview.md) introduces each financial workflow. The [status ledger](module-status.md) records module decisions and exceptions. A change to code, dependencies, images or configuration needs its own verification.

## What runs where

```mermaid
flowchart LR
  U["Browser"] -->|Load app and configuration| F["Static React site"]
  U -->|HTTPS JSON, CSV and downloads| A["Spring Boot API"]
  A -->|Sessions, postings and jobs| D[("PostgreSQL")]
  W["Workers in the same backend"] -->|Claim and complete jobs| D
  W --> O["Private object storage"]
  W --> M["Email provider"]
  P["Private monitoring"] -->|Scrape and probe| A
  P -->|Probe website| F
  B["Backup process"] -->|Consistent snapshot| D
  B --> R["Encrypted backup repository"]
```

The browser loads a static application from one origin and sends API requests to another. The website does not proxy all financial calls or connect to the database. The local HTTPS rehearsal uses Caddy, NGINX, Spring Boot, PostgreSQL, Mailpit and S3Mock. Prometheus and Alertmanager run on a private network. Email, object storage, monitoring destinations and backups in this rehearsal are local substitutes. The [operations runbook](deployment-operations.md) separates these from the proposed hosted environment.

| Boundary | Implemented choice | Where to inspect |
| --- | --- | --- |
| Browser | React 19, TypeScript 5.9, Vite 8, React Router, Tailwind CSS, Redux Toolkit with RTK Query, Decimal.js. Feature routes load on demand. | [Package versions](../finance-tracker-react/package.json), [router](../finance-tracker-react/src/app/router.tsx), [frontend guide](frontend.md) |
| API | Java 21, Spring Boot 4.1, Spring Security, server sessions, JSON under `/api/v1`. One application contains the business modules and background workers. | [Maven dependencies](../finance-tracker-springboot/pom.xml), [service capabilities](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/platform/api/ServiceInfoController.java), [platform](platform.md) |
| Persistent data | PostgreSQL 17, Flyway through [V21](ubuntu-vps-deployment.md#restarts-and-restores), JDBC financial queries, database-backed job leases, command receipts and outbox events. | [Ledger migration](../finance-tracker-springboot/src/main/resources/db/migration/V6__ledger.sql), [transaction rules](transactions.md), [migration history](legacy-migration.md) |
| Interface | 144 planned operations and four additional read operations in the 148-operation OpenAPI snapshot. Generated TypeScript describes the wire format. | [Contract workflow](api-contracts.md), [additional operations](m21-coverage.md#additional-reads), [actual caller observations](m21-api-outcomes.md) |
| Build and operation | Node 24, npm 11, Maven wrapper, Docker, Compose, GitHub Actions and encrypted restic backups. Static assets and the API JAR have separate release paths. | [Tool pins](../toolchain.json), [development](development.md), [rehearsal](../infra/compose.rehearsal.yml), [release workflow](../.github/workflows/release-image.yml) |

## Repository map

| Location | Responsibility |
| --- | --- |
| `docs/` | This guide, requirements, design chapters, module handoffs and test results |
| `finance-tracker-react/src/` | `app/` configures routing and the store, `api/` handles transport and generated types, `features/` owns screens, and `shared/` holds common controls and value helpers |
| `finance-tracker-react/e2e/` and `scripts/` inside the frontend | Playwright scenarios, runtime configuration and asset-budget checks |
| `finance-tracker-springboot/src/main/` | `java/com/tracker/finance/modules/` holds business features. `resources/db/migration/` holds Flyway migrations. |
| `finance-tracker-springboot/src/test/` | Unit and architecture tests, real database integration tests and synthetic legacy fixtures |
| `contracts/` | Generated API snapshot, planned inventory and reviewed compatibility exceptions |
| `infra/` and root `scripts/` | Compose files, monitoring rules, artifact handling, migration, backup, recovery and qualification tools |
| `.github/workflows/` | Five CI workflows and one manually triggered component promotion workflow |

## One expense from form to report

Assume an adult records a ₹750.25 grocery purchase in a private area. A workspace is the finance area whose permissions and balances apply. A login identifies the person. A financial account identifies where the money moved.

1. **Open the area.** [Bootstrap](../finance-tracker-react/src/app/bootstrap.tsx) loads runtime configuration. The app checks the API origin and service information. Identity and workspace state determine the available screens. The server checks permissions for each request.
2. **Submit the purchase.** [TransactionsPage](../finance-tracker-react/src/features/transactions/TransactionsPage.tsx) uses [FinanceForm](../finance-tracker-react/src/features/accounts/FinanceForm.tsx) to validate input and capture the intended request. [The ledger mutation](../finance-tracker-react/src/features/accounts/ledgerApi.ts) calls `POST /api/v1/workspaces/{w}/transactions` with the amount as the string `"750.25"`. The [shared transport](../finance-tracker-react/src/api/baseQuery.ts) includes the session cookie, CSRF token and command key.
3. **Authorize and deduplicate.** The [controller](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/api/FinanceTransactionController.java) delegates to [FinanceTransactionService](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/application/FinanceTransactionService.java). The [command executor](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/platform/infrastructure/JdbcCommandExecutor.java) serializes attempts for the actor and key and rechecks access even on replay. Reusing a key for a different request is rejected.
4. **Commit the financial effect.** [JdbcLedger](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/infrastructure/JdbcLedger.java) records the event, revision, account posting and report effect within the transaction. The cash account decreases by ₹750.25 and spending increases by ₹750.25. The command receipt stores the result reference. A transfer would change account positions without adding spending.
5. **Refresh and correct.** The browser follows the saved record and refreshes affected queries. A lost response leaves the original intent available for retry. For an edit, `If-Match` guards against overwriting another revision. An accepted correction reverses the old financial effects and records the replacement. [History and reconciliation](transactions.md) explain what remains visible.

Inspect [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) and the [transaction browser tests](../finance-tracker-react/e2e/transactions.spec.ts). The [lost-response drill](m21-scale.md#browser-and-interruption-checks) exercises the real browser and API together.

## Why the model differs by user

| Problem | Design choice | Failure to check |
| --- | --- | --- |
| Personal spending | One event has revisions, signed postings and separate report effects. [Budget](budgets.md) and [recurring](recurring.md) records distinguish plans from actuals. | A card payoff or expected occurrence must never add a second expense. |
| Household privacy | [Payers and beneficiaries](household.md) can differ. A private funding link stays with its owner. The other party confirms a [settlement](settlements.md). | A proposed payment must leave balances unchanged. A departing member must lose future access. |
| Client payments | [Allocations](freelance-receivables.md) distinguish an invoice, actual receipt and recorded withholding. [Business classification](freelance-business.md) records the cost share separately. | Withholding can settle an invoice without increasing the bank balance. |
| Files and jobs | [Imports](imports.md) separate preview from confirmation. Workers check prior row receipts when resuming. [Exports](exports.md) are scoped to their requester. | A crash must not double-post a row. A different user must be unable to download the file. |
| Account deletion | [Privacy processing](privacy-retention.md) retains a separate suppression record. Recovery reconciles it against older snapshots before reopening access. | Restoring an old backup must not revive an erased login or an old session. |

## What changed during development

- **M01–M05** established independent builds, a versioned API, session security and workspace permissions. **M06–M10** introduced the shared ledger, reports, budgeting and recurrence.
- **M11–M18** added household and freelance workflows, file exchange, notifications, support and deletion. These features share ledger rules and permission checks.
- **M19–M20** rehearsed deployment, rollback, backups and conversion from the old four-table application. The old JWT client and API were retired. Only synthetic migration was rehearsed. The status of any real legacy data remains unresolved.
- **M21** found defects that shorter tests missed. The [incident record](m21-scale.md#defects-and-decisions) covers a household write deadlock, misleading queue age and repeated import scans. [Large exports](m21-scale.md#revised-build-and-failed-limit-check) timed out until projections were grouped by event. A common title caused [17 search failures](m21-scale.md#endurance-failure-on-13-december). Matching the workspace, event and current revision together bounded the database query. All 494 repeat searches completed in the corrected endurance run.
- **M22** covers controlled launch. The [release review](m21-release-review.md) records the evidence required before registration opens.

## How to verify a claim

Start with a requirement in the [coverage index](m21-coverage.md), then inspect its test files and the module's dated results in the [documentation index](README.md#module-guides-and-test-results). For example, FR-30 covers settling household balances. Check the [settlement rules](settlements.md), [M12 tests](m12-verification.md) and [integrated household totals](m21-verification.md#cross-feature-results) together.

The [API observations](m21-api-outcomes.md) count 147 operations exercised at the controller layer. The deletion preview was exercised separately over HTTPS. These counts do not establish every permission combination. Likewise, the [20-user run](m21-scale.md#final-local-workload-on-13-december) measures a particular workload on one host. It cannot establish production capacity, uptime or cost.

For a clean checkout, follow [development and verification](development.md). To assess deployment risk, inspect the [rollback](m21-scale.md#independent-component-rollback-and-reactivation) and [restore](m21-scale.md#final-recovery-and-retention) records before the [remaining release checks](m21-release-review.md#release-gates).
