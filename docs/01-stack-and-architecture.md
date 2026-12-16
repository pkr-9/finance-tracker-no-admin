# Stack and Architecture

This chapter records the original baseline and target design. Start with the [implemented system](system-walkthrough.md) for the current stack, source paths and test results. The [technical index](technical-specification.md) links all design chapters.

## 1. Original source baseline

The following description records the October 2026 inspection before the rewrite. The old runtime was [retired in M20](legacy-migration.md).

The inspected frontend manifest declares React 19.1, Vite 6.3, TypeScript 5.8, React Router 7.6, Tailwind 4.1, Redux Toolkit 2.8, Axios 1.10, Recharts 2.15, React Hook Form 7.58, Yup 1.6, and React Toastify 11. The manifest also includes React Query while the active flows use Redux async thunks. These are declared ranges, not a claim about a freshly resolved dependency tree.

The backend declares Java 17, Spring Boot 3.3.0, Spring Security/Data JPA/Validation/Web, PostgreSQL JDBC, JJWT 0.11.5, springdoc 2.5.0, Lombok, and JaCoCo. Its four principal entities are users, transactions, budgets, and recurring expenses. It uses JWTs whose subject is a username, `ddl-auto: update`, and a hardcoded frontend API destination.

The original functional scope included authentication, profiles, transaction CRUD, monthly budgets, monthly summaries, and recurring forecasts. Household, invoice, account-posting, CSV, job, and privacy-lifecycle modules do not exist yet. Password reset pages have no corresponding backend implementation. The active layout has disconnected sign-out/mobile-navigation controls; budget month and monthly-summary fields have contract inconsistencies. These are migration work, not target behavior.

The original Dockerfiles built a Node 20/Nginx frontend and Java 17 backend; the backend container build skips tests. Dockerfiles alone do not establish a verified release pipeline or recovery capability.

## 2. Target stack

This table records the proposed stack. M20 removed unused UI packages including React Hook Form, Yup and Recharts. Current forms use native inputs and the [trend chart](../finance-tracker-react/src/features/reports/TrendChart.tsx) is implemented in the project. The local workload uses the [Python runner](../scripts/qualify-scale.py). Proposed hosting, k6 and ZAP entries below describe design intent only.

Version families below are deliberate target choices. Pin an exact compatible patch in lockfiles, Maven properties/wrapper, and image digests when implementing. Never resolve `latest` during a production deployment. Recheck support and security advisories before a release; the version-family choice does not excuse shipping an unsupported patch.

| Layer | Selected technology | Responsibility |
| --- | --- | --- |
| Browser UI | React 19, TypeScript 5, React Router 7 | Typed SPA, route loading, nested workspace screens |
| Frontend build | Vite 8, compatible official React plugin, Node.js 24 LTS, npm with committed lockfile | Local development and deterministic static production output |
| Styling | Tailwind CSS 4, Lucide icons, semantic HTML | Responsive accessible components and consistent visual tokens |
| Server state | Redux Toolkit 2 with RTK Query and `fetchBaseQuery` | Scoped fetching, caching, mutation status, invalidation |
| UI state | React local state plus small Redux slices | Session status, workspace selection, application preferences; no duplicate financial caches |
| Forms | React Hook Form 7, Yup 1, compatible resolver | Client-side usability validation; server remains authoritative |
| Money display | decimal.js, Intl.NumberFormat | Exact previews and INR formatting; charts may use approximate numbers only for plot coordinates |
| Charts | Recharts, compatible supported release | Lazy-loaded category and period charts with accessible table equivalents |
| Feedback | React Toastify plus persistent inline form/status messages | Non-blocking feedback; never the only place a financial error appears |
| Frontend verification | Vitest, React Testing Library, MSW, Playwright, axe-core | Units, components, simulated API errors, full-browser workflows and accessibility |
| Runtime | Eclipse Temurin Java 21 LTS | JVM runtime and build toolchain |
| Backend | Spring Boot 4.1, Spring MVC, Spring Security 7, Bean Validation | JSON API, authentication, authorization, validation |
| Persistence | Spring Data JPA/Hibernate for aggregates; parameterized JDBC for bounded reports/jobs | Transactional business records and efficient aggregate queries |
| JSON | Boot-managed Jackson generation | Explicit DTOs and string money serialization; verify migration from Boot 3/Jackson 2 |
| Sessions | Spring Session JDBC | Shared, revocable sessions stored in PostgreSQL |
| Passwords | Argon2id for new hashes; BCrypt verification during legacy migration | Password verification and hash upgrades |
| Database | PostgreSQL 17, latest supported minor | Financial data, constraints, sessions, idempotency, jobs, audit metadata |
| Migrations | Flyway with PostgreSQL support module | Reviewed versioned schema changes; no production schema auto-update |
| API documentation | OpenAPI 3.1, springdoc 3.2 family, openapi-typescript | Generated contract and TypeScript DTO types; compatibility check in CI |
| CSV parsing | Apache Commons CSV, patched maintained release | Bounded, explicit-format parsing without spreadsheet execution |
| Outbound adapters | AWS SDK for Java 2.x S3 client; Spring RestClient for transactional email | Provider adapters behind application ports; bounded timeouts/retries; no provider secrets in browser |
| Object cryptography | Java Cryptography Architecture AES-256-GCM in one reviewed adapter | Authenticated temporary-object encryption, unique nonces, versioned keys, tamper tests |
| Background processing | Spring scheduling plus PostgreSQL job/outbox tables | Recurrences, email, imports, exports, deletion, retries |
| Backend verification | JUnit Jupiter and AssertJ from Boot BOM, Spring Security Test, Testcontainers PostgreSQL, ArchUnit, JaCoCo | Business rules, real database integration, ownership and module-boundary checks |
| Load/security checks | k6, OWASP ZAP baseline, dependency/container scanners | Workload validation, passive security checks, supply-chain checks |
| Backend build | Maven Wrapper 3.9 | Reproducible build and verification on developer machines and CI |
| Containers | Docker Engine and Compose v2; non-root app image | Local stack and launch server deployment |
| Local service substitutes | Mailpit and Adobe S3Mock containers, pinned maintained versions | Capture development email and provide a local S3 test endpoint; synthetic data only |
| Server OS and ingress | Ubuntu 24.04 LTS, Caddy 2 | Host maintenance, HTTPS termination, reverse proxy |
| Frontend hosting | Cloudflare Pages static hosting with custom domain | Separate SPA deployment and cacheable static assets |
| Backend hosting | Hetzner Cloud shared-vCPU Linux VPS, Singapore region, minimum 2 vCPU/4 GiB RAM | One app instance and private PostgreSQL at launch; exact purchasable SKU must meet the cost envelope |
| Backup storage | Private S3-compatible object storage, Cloudflare R2; restic encryption | Daily off-host database dumps and required configuration recovery material |
| Email | Resend transactional API | Verification, recovery, invitations, optional digest; sender-domain verification required |
| Observability | Boot Actuator, Micrometer, Grafana Alloy and Grafana Cloud within free quotas | Metrics, dashboards, alerts and external synthetic uptime checks |
| Logs | Structured JSON to bounded host storage, rotation | 30-day maximum retention; scrubbed operational diagnostics |
| Source/release automation | Git, GitHub Actions, GHCR, Dependabot | Separate pipeline paths, immutable images, dependency updates |

Spring Boot's current requirements support Java 21; springdoc publishes a Boot compatibility matrix. Select matching patch releases and test the entire graph together. [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html), [springdoc compatibility](https://springdoc.org/).

Vite supports static output, and RTK Query supplies fetching/caching primitives. Our choice of a single API layer and cache policy is project-specific. [Vite build guide](https://vite.dev/guide/build), [RTK Query overview](https://redux-toolkit.js.org/rtk-query/overview). Node 24 must remain within its supported LTS window; PostgreSQL 17 must use a supported minor. [Node release policy](https://nodejs.org/en/about/previous-releases), [PostgreSQL policy](https://www.postgresql.org/support/versioning/).

No new framework is introduced solely to increase the stack size. Remove legacy JJWT, Axios/API thunks, unused React Query, and duplicate styling/build packages after their replacements pass migration tests. Lombok may remain for simple internal classes; public DTOs and sensitive entities must not inherit unsafe logging or serialization behavior.

Local email uses an SMTP adapter to [Mailpit](https://mailpit.axllent.org/docs/); production uses the Resend HTTP adapter behind the same application port. [Adobe S3Mock](https://github.com/adobe/S3Mock) supports local object-storage integration tests; test the actual R2 operations and credentials again in staging, because a mock is not provider-parity evidence. Technology references were checked on 30 October 2026; exact patches and image digests are pinned and tested during implementation.

## 3. Logical architecture

```mermaid
flowchart LR
    U[Browser user] --> F[React SPA on static hosting]
    F -->|HTTPS JSON and session cookie| I[Caddy API ingress]
    I --> A[Spring Boot modular application]
    A --> P[(PostgreSQL)]
    A --> J[Durable job processor]
    J --> P
    J --> E[Transactional email]
    J --> O[Private encrypted temporary objects]
    B[Daily backup process] --> P
    B --> R[Encrypted off-host backup repository]
    A --> M[Metrics and operational alerts]
    X[External synthetic monitor] --> I
```

The SPA never connects to the database or holds provider secrets. All domain access goes through the API. Job execution initially shares the app process but its work is persisted; a future worker can run from the same image without changing financial APIs.

Use `https://app.example.com` for the frontend and `https://api.example.com` for the API, where `example.com` is the purchased product domain. These are examples, not provisioned addresses. They are different origins within the same HTTPS site. The API session cookie is host-only and is not readable by the SPA. Do not use unrelated provider domains for the production cookie design; map both to the owned domain. Provider changes remain possible through DNS/configuration.

## 4. Module ownership

| Module | Owns | May call |
| --- | --- | --- |
| identity | Users, verification/recovery, sessions, credential policies | Audit and outbound notification ports |
| workspace | Areas, memberships, dependent aliases, invitations, ownership policies | Identity's public user lookup, audit, notifications |
| ledger | Financial accounts, categories, events, postings, corrections, transfer/refund links | Workspace authorization API, audit/outbox |
| household | Payer/share allocations, member obligations, settlements, private funding bridges | Workspace and ledger application APIs |
| freelance | Clients, invoice tracking, receipt allocations, cost classifications, tax worksheet | Workspace and ledger application APIs |
| budget | Monthly limits and threshold rules | Ledger reporting API, workspace API |
| recurring | Rules and occurrences | Ledger command API, household/freelance command APIs only when explicitly supported |
| dataexchange | Imports, exports, validation reports and undo requests | Authorized application APIs; no bypass writes to domain tables |
| reporting | Authorized read models and aggregate queries | Documented read-only database views from other modules |
| notification | Preferences, in-app notices, email deliveries | Public identity/workspace recipient checks |
| privacy | Deletion requests and purge orchestration | Public purge interfaces owned by every module |
| platform | Job leases, idempotency, outbox, metrics, support, operational logging | Narrow infrastructure interfaces |

Each feature contains `api`, `application`, `domain`, and `infrastructure` packages. Controllers deserialize/validate; application services authorize and define transactions; domain code checks financial rules; repositories persist. Infrastructure must not decide what a member can see. Do not return JPA entities directly.

Within one financial command, permitted calls across module application interfaces join the same PostgreSQL transaction. Email and other network calls occur after commit through the outbox. Reporting queries may join documented views but cannot mutate other modules' tables. ArchUnit checks prevent repository/controller imports across unrelated modules and cycles through implementation packages.

## 5. Target repository structure

The tree below is the original blueprint. Use the [current implementation map](system-walkthrough.md#what-runs-where), [development guide](development.md) and [operations entry points](deployment-operations.md#entry-points-and-ownership) to locate current files.

```text
personal-finance-tracker/
  docs/
    README.md
    product-requirements.md
    implementation-plan.md           # Ordered module scope and acceptance gates
    module-status.md                 # Actual progress and reusable completion handoffs
    technical-specification.md       # Index to design chapters 01–08
    system-walkthrough.md            # Current implementation and evidence
  .github/workflows/
    frontend-ci.yml
    backend-ci.yml
    contracts-and-docs-ci.yml
    operations-ci.yml
    release-image.yml
    security-ci.yml
  contracts/
    openapi.json                     # Generated, reviewed API snapshot
    examples/                        # Synthetic contract fixtures
  infra/
    compose.dev.yml
    compose.prod.yml
    Caddyfile
    alloy.config
    dashboards/
    alerts/
    env.example                      # Names and harmless placeholders only
  scripts/
    verify-docs.mjs
    check-bundle-budget.mjs
    verify-contract.mjs
    release-backend.sh
    backup-db.sh
    restore-drill.sh
  finance-tracker-react/
  finance-tracker-springboot/
```

### Frontend

```text
finance-tracker-react/
  package.json
  package-lock.json
  .node-version
  Dockerfile                         # Portable static serving option
  .dockerignore
  public/
    _headers                         # Static-host security/cache policy
    _redirects                       # SPA deep-link fallback
    runtime-config.json              # Public environment values only
  src/
    app/
      App.tsx
      router.tsx
      store.ts
      providers.tsx
      SessionBootstrap.tsx
      ErrorBoundary.tsx
    api/
      baseApi.ts
      baseQuery.ts
      csrf.ts
      generated/schema.ts
      errors.ts
    features/
      auth/                          # api.ts, pages/, components/, schemas/, tests/
      workspaces/
      accounts/
      transactions/
      categories/
      budgets/
      household/
      freelance/
      recurring/
      imports/
      exports/
      reports/
      notifications/
      settings/
      support/
    shared/
      ui/
      layout/
      money/
      dates/
      accessibility/
    test/
      setup.ts
      handlers/
  e2e/
  vite.config.ts
  vitest.config.ts
  playwright.config.ts
```

Each feature's `api.ts` injects endpoints into one `baseApi`. Generated DTO types are not edited manually. Form schemas cover user assistance; schema generation and server tests enforce agreement. Local state holds unsubmitted forms, not copies of fetched lists. Shared code cannot import a feature's private implementation.

### Backend

```text
finance-tracker-springboot/
  pom.xml
  mvnw
  mvnw.cmd
  .mvn/wrapper/
  Dockerfile
  .dockerignore
  src/main/java/com/tracker/finance/
    FinanceApplication.java
    shared/
      money/
      time/
      errors/
      identifiers/
    modules/
      identity/
      workspace/
      ledger/
        api/                         # Controllers and transport DTOs
        application/                 # Commands, queries, authorization
        domain/                      # Invariants and financial policies
        infrastructure/              # JPA/JDBC adapters and mapping
      household/
      freelance/
      budget/
      recurring/
      dataexchange/
      reporting/
      notification/
      privacy/
      platform/
    config/
      SecurityConfig.java
      CorsConfig.java
      SessionConfig.java
      ObservabilityConfig.java
  src/main/resources/
    application.yml
    application-local.yml
    application-test.yml
    application-prod.yml
    db/migration/
    mail/
  src/test/java/com/tracker/finance/
    architecture/
    modules/
    contract/
    integration/
  src/test/resources/
```

Do not make a generic `utils` or `base service` layer responsible for tenant ownership. Every workspace command explicitly receives authenticated actor context and workspace ID. Controller paths are not proof of ownership.

## 6. Dependency and delivery boundaries

Frontend builds need only frontend dependencies and the reviewed OpenAPI artifact. Backend builds need Java/Maven and test services, not a frontend build. Public runtime configuration selects an API origin. Backend origins and secrets are supplied independently.

Backend releases preserve the current and immediately preceding frontend contract within `/api/v1`. Add optional response fields first; deploy the consumer; remove obsolete fields only in a versioned change. Schema migrations follow expand, migrate, contract, with no destructive migration in a routine first deployment. Build frontend and backend images on CI, not on the small production VPS.

The first launch uses a single host for app and database and has no high-availability claim. Resource/cost selection must pass the [operations](07-delivery-and-operations.md) and [verification](08-verification-and-migration.md) gates before buying or deploying anything.
