# Personal Finance Tracker Technical Specification

Version 1.0.2 · 13 December 2026

**Design baseline.** Use the [system walkthrough](system-walkthrough.md) for the implemented architecture and [release review](m21-release-review.md) for acceptance status.

This specification defines the target system for the finalized [product requirements](product-requirements.md). It covers three overlapping user groups, manual entry and CSV imports, independent frontend/backend delivery, and an approximate ₹4,000 monthly operating limit. The chapters form one specification; they are separated so contracts and operating procedures can be maintained without an enormous single file.

The source baseline in chapter 1 describes the original learning project. M20 retired that runtime after a [synthetic migration rehearsal](m20-verification.md). The target chapters retain design choices and proposed hosting. For current dependencies, use the application manifests. For local setup and deployment, use [development](development.md) and the [operations runbook](deployment-operations.md).

The [design inventory](../contracts/planned-operations.json) contains 144 operations. Four more reads for receipts and business records bring the [implemented API](api-contracts.md) to 148. The [coverage index](m21-coverage.md) links all 44 functional and 18 non-functional requirements, 28 financial examples and the full operation list to the review process.

The [Implementation Plan](implementation-plan.md) now defines the module-by-module execution order. The [Module Status and Handoffs](module-status.md) file records accepted implementation evidence and is the first reference when continuing development.

## Reading order

| Chapter | Coverage |
| --- | --- |
| [Stack and architecture](01-stack-and-architecture.md) | Current baseline, selected technologies, module boundaries, deployment topology, folder structure, decisions |
| [Domain and data design](02-domain-and-data.md) | Ownership, tables, financial invariants, calculations, transactions, indexes, migrations |
| [API contract](03-api-contract.md) | HTTP conventions, endpoint catalog, request/response types, errors, validation, concurrency |
| [Frontend workflows](04-frontend-workflows.md) | Routes, user actions, API triggers, state/cache behavior, loading and failure states |
| [Backend workflows](05-backend-workflows.md) | Request handling, financial writes, imports, schedules, notifications, exports, deletion |
| [Security and privacy](06-security-and-privacy.md) | Threats, sessions, CSRF/CORS, authorization, data protection, abuse limits, retention |
| [Delivery and operations](07-delivery-and-operations.md) | Local setup, containers, configuration, deployment, cost envelope, monitoring, recovery |
| [Verification and migration](08-verification-and-migration.md) | Test strategy, traceability, release gates, compatibility, migration from existing behavior |

## Authority and terminology

- Product scope and limits come from the finalized product document. This specification supplies implementation decisions within that scope.
- Delivery order and module responsibilities come from the implementation plan; actual completion and reusable prerequisite contracts come from the maintained status ledger. Neither changes the technical/product behavior silently.
- Chapter 3 defines the planned interface. Check the [generated OpenAPI snapshot](../contracts/openapi.json) for implemented operations and payloads. Chapter 4 maps user actions to the design IDs.
- Financial calculations and ownership invariants are authoritative in chapter 2. Controllers and UI code must not invent alternate formulas.
- Session, deletion, and data-retention rules are authoritative in chapter 6 and implement product decisions D-05/D-06/D-11.
- Use the [rehearsal procedures](deployment-operations.md) for verified commands. Provider setup and public launch require separate evidence.
- A **workspace** is the technical name for a product **finance area**. A financial **account** is not a login account. A **financial event** is one logical transaction; corrections create revisions of that event.
- A **target** is a release condition requiring evidence. It is never reported as a measured result merely because it appears here.

## Adopted architecture decisions

| ID | Decision | Reason and consequence |
| --- | --- | --- |
| ADR-01 | Modular monolith, one Spring Boot deployable | Keeps cross-feature financial changes atomic and limits operating overhead |
| ADR-02 | Independent static React SPA and JSON REST service | Retains separate hosting and release pipelines |
| ADR-03 | PostgreSQL is the durable source for financial records, sessions, and background work | Avoids introducing Redis or a message broker in the launch budget |
| ADR-04 | Secure opaque server sessions replace legacy browser-stored JWTs | Supports immediate revocation and avoids mutable usernames as authentication identity |
| ADR-05 | Separate origins under one HTTPS site, such as app.example.com and api.example.com | Supports secure browser cookies while keeping hosting independent |
| ADR-06 | One RTK Query API layer | Replaces overlapping Axios thunks, unused RTK Query setup, and unused React Query dependencies |
| ADR-07 | Decimal money strings over HTTP; decimal arithmetic and explicit INR precision | Avoids binary floating-point financial calculations |
| ADR-08 | Immutable postings and explained corrections; ordinary forms remain simple | Financial changes are recoverable and auditable without implementing a full accounting package |
| ADR-09 | Same-VPS backend and PostgreSQL at launch, off-host encrypted backups | Fits a small launch; accepts one-host downtime risk and requires practiced recovery |
| ADR-10 | Generic CSV import, human-confirmed enrichment | Keeps input format scope bounded while supporting every user group |
| ADR-11 | User-entered tax estimate only | Records tax planning without presenting an unmaintained statutory tax engine |
| ADR-12 | No bank integration, offline writes, live push, microservices, or Kubernetes in release one | These require separate scope/capacity decisions; none is a prerequisite for the chosen workflows |

## Completion definition

Use the [acceptance criteria](08-verification-and-migration.md), [measured results](m21-scale.md) and [remaining release gates](m21-release-review.md) together. The presence of contracts, migrations or a successful local build alone cannot establish readiness.

| Version | Date | Change |
| --- | --- | --- |
| 1.0 | 30 October 2026 | Initial technical implementation baseline and chapter structure |
| 1.0.1 | 30 October 2026 | Added implementation-plan/status references; aligned delivery sequencing and the canonical frontend API folder with the module plan |
| 1.0.2 | 13 December 2026 | Centralized the guides, distinguished historical and current behavior, and reconciled the design and implemented API counts. |
