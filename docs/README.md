# Personal Finance Tracker documentation

**GitHub Actions is disabled for this repository.** Development is closed on this user-only project. Keep the existing source available. Only make maintenance changes when explicitly requested, and verify them locally. See [source-only pushes](development.md#source-only-pushes) before committing.

Start with the [project overview](project-overview.md). It explains who uses the tracker, walks through three financial examples and summarizes the measured results. All project Markdown files live directly in `docs/`.

The [Ubuntu VPS guide](ubuntu-vps-deployment.md) covers credentials and Docker setup. Its hosted build and image promotion steps are paused.

**13 December 2026** — M01–M20 have implementations within their recorded scope. M21 passed the final local workload with synthetic data. [Release approval](m21-release-review.md) remains open and M22 has not started. The [module register](module-status.md#2-module-register) preserves earlier review states and scope limits.

## What to share

| Reader | Recommended reading order |
| --- | --- |
| New to the project | [overview](project-overview.md) short project brief. |
| Product or engineering reviewer | [Overview](project-overview.md) → [requirements, roles and workflows](product-requirements.md) → [implemented architecture](system-walkthrough.md) → [test coverage](m21-coverage.md) → [measured results](m21-scale.md#final-local-workload-on-13-december) → [release limits](m21-release-review.md). |
| Developer taking over | [Current status](module-status.md) → [module plan](implementation-plan.md) → [development guide](development.md) → [technical specification](technical-specification.md) → the relevant module and its tests below. |
| Tester or operator | [Acceptance criteria](08-verification-and-migration.md) → [integrated journeys](m21-verification.md) → [API observations](m21-api-outcomes.md) → [scale and recovery](m21-scale.md) → [runbook](deployment-operations.md) → [release decision](m21-release-review.md). |

For a full handoff, share this documentation directory together. Repository links to source files, test suites, scripts and generated contracts need the matching checkout. The document-only archive shows those paths as text. Keep local settings, keys, logs, databases, statements and raw rehearsal artifacts private.

## Architecture and design

The [technical specification](technical-specification.md) contains the decision record. Its chapters describe the design. Use the [system walkthrough](system-walkthrough.md) and dated module results to see what shipped in local builds. Product targets and proposed hosting do not establish deployment.

| Chapter | What to look for |
| --- | --- |
| [01 Stack and architecture](01-stack-and-architecture.md) | Original system, technology choices, module boundaries and topology |
| [02 Domain and data](02-domain-and-data.md) | Ownership, financial invariants, data relationships and concurrent updates |
| [03 API contract](03-api-contract.md) | Requests, permissions, errors, retries and versioning |
| [04 Frontend workflows](04-frontend-workflows.md) | Screens, routes, API triggers, caching and accessibility |
| [05 Backend workflows](05-backend-workflows.md) | Writes, validation, jobs, reports and recovery |
| [06 Security and privacy](06-security-and-privacy.md) | Authentication, access, data protection, retention and abuse controls |
| [07 Delivery and operations](07-delivery-and-operations.md) | Hosting design, monitoring, backup strategy and budget |
| [08 Verification and migration](08-verification-and-migration.md) | Acceptance examples, performance targets, migration and release criteria |

## Module guides and test results

The [implementation plan](implementation-plan.md) explains the order and dependencies. Each verification record describes the build tested at that stage. For the latest combined build, use M21.

| Module | Implementation and scope | Evidence |
| --- | --- | --- |
| M00 | [Product requirements](product-requirements.md) and [design decisions](technical-specification.md#adopted-architecture-decisions) | [Baseline and subsequent handoffs](module-status.md) |
| M01 | [Development](development.md), [frontend setup](frontend-quickstart.md), [backend setup](backend-quickstart.md), [API generation](api-contracts.md) | [Toolchain and original behavior](m01-verification.md) |
| M02 | [Backend platform](platform.md) | [Migrations, jobs and providers](m02-verification.md) |
| M03 | [Frontend foundation](frontend.md) | [Browser shell and asset limits](m03-verification.md) |
| M04 | [Identity](identity.md) and [password list provenance](password-blocklist.md) | [Session and recovery checks](m04-verification.md) |
| M05 | [Workspaces and membership](workspaces.md) | [Authorization and concurrency](m05-verification.md) |
| M06 | [Ledger, accounts and categories](ledger.md) | [Posting and account invariants](m06-verification.md) |
| M07 | [Transactions and reconciliation](transactions.md) | [Corrections, transfers and refunds](m07-verification.md) |
| M08 | [Reports and dashboards](reports.md) | [Totals and scoped queries](m08-verification.md) |
| M09 | [Monthly budgets](budgets.md) | [Thresholds and permissions](m09-verification.md) |
| M10 | [Recurring plans](recurring.md) | [Calendar and occurrence checks](m10-verification.md) |
| M11 | [Household expenses and joint funds](household.md) | [Splits and private funding](m11-verification.md) |
| M12 | [Settlements, history and departure](settlements.md) | [Settlement decisions and access](m12-verification.md) |
| M13 | [Freelance receivables](freelance-receivables.md) | [Invoices, receipts and withholding](m13-verification.md) |
| M14 | [Business records and tax planning](freelance-business.md) | [Allocations and recoveries](m14-verification.md) |
| M15 | [CSV imports](imports.md) | [Validation, resume and undo](m15-verification.md) |
| M16 | [Exports and archives](exports.md) | [Scope, integrity and expiry](m16-verification.md) |
| M17 | [Notifications](notifications.md) and [support operations](support-operations.md) | [Preference checks](m17-preferences-verification.md) and [integrated results](m17-verification.md) |
| M18 | [Privacy and retention](privacy-retention.md) | [Deletion and recovery](m18-verification.md) |
| M19 | [Deployment, monitoring and recovery](deployment-operations.md) | [Local operations rehearsal](m19-verification.md) |
| M20 | [Legacy migration](legacy-migration.md) and [fixture guide](legacy-fixtures.md) | [Conversion and runtime retirement](m20-verification.md) |
| M21 | [Coverage by requirement and operation](m21-coverage.md), [user trials](m21-verification.md#representative-trial-protocol) | [Pilot](m21-verification.md), [API outcomes](m21-api-outcomes.md), [load and restore](m21-scale.md), [release review](m21-release-review.md) |
| M22 | [Controlled launch plan](implementation-plan.md#m22--controlled-launch-and-operational-handoff) | [Outstanding prerequisites](m21-release-review.md#m22-handoff). No launch results yet. |

## Repository history and maintenance

- [November repository integration](repository-sync-2026-11-27.md) records prior merges. [December dependency review](dependency-review-2026-12-13.md) records the open PRs at that date.
- The [archived policy preview](local-preview-2026-11-02.md) preserves a development version. Review [current guidance](notifications.md) and [privacy rules](privacy-retention.md) before release.
- Keep new project guides and sanitized results directly in `docs/` and link them here. Keep machine-readable contracts in `contracts/` and executable checks in their source trees. Update the status ledger with each handoff.
- Run `node scripts/verify-docs.mjs` and `python scripts/qualification/inventory.py` from the repository root after editing. The [development guide](development.md) explains generation, testing and CI.
