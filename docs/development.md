# Development and verification

## Source-only pushes

GitHub Actions is disabled in [this repository's Actions settings](https://github.com/pkr-9/finance-tracker-no-admin/settings/actions) as of 16 December 2026. This applies to all branches, pull requests and manual runs, including image promotion. The workflow files remain in Git for reference. This policy supersedes earlier CI instructions.

1. Development is closed on this user-only project. Keep the existing source available. Only make maintenance changes when explicitly requested, and verify them locally.
2. Run the relevant checks below locally. Record the revision, commands, results and any skipped checks in [module status](module-status.md). Keep unmet release gates open. Do not dispatch, rerun or wait for hosted workflows.
3. Review the staged diff and push only source, tests, configuration, lockfiles and documentation. Exclude credentials, packaged binaries, images, caches, reports and test output. Do not upload artifacts or publish container images.
4. Before pushing, check **Settings > Actions > General > Disable actions** or run `gh api repos/pkr-9/finance-tracker-no-admin/actions/permissions --jq .enabled` and confirm `false`. A new repository needs its own setting before the first push. If enabled unexpectedly, pause the push and restore the setting.

Only resume Actions on explicit owner request. Review storage limits and retention first. Historical runs cannot supply deleted artifacts. A future hosted release requires fresh checks and matching artifacts for the same commit.

Start with the [frontend](frontend-quickstart.md) and [backend](backend-quickstart.md) commands for a clean checkout. This guide covers verification and integration. Use [module status](module-status.md) to resume development and [the local container runbook](deployment-operations.md) for an isolated deployment rehearsal.

## Toolchain

Use Node **26.14.0** with npm **11.21.3**, Temurin JDK **21** (verified patch **21.0.13+9**) and the checked-in Maven wrapper (**3.10.2**, wrapper **3.3.4**). The frontend enforces its Node/npm pins; Maven Enforcer rejects another Java major or Maven patch. [toolchain.json](../toolchain.json), [frontend manifest](../finance-tracker-react/package.json) and [backend manifest](../finance-tracker-springboot/pom.xml) are executable configuration sources.

Docker with Linux containers must be running for backend integration tests. They use PostgreSQL **17.11**, pinned by image digest in [LegacyMigrationIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/LegacyMigrationIT.java). Absence of Docker fails integration verification; it never silently substitutes H2 or skips the tests. Python 3.12+ runs the offline migration planner used by that test. From the repository root, run `python -m unittest discover -s scripts/tests -v` for migration and operations safeguards.

Publisher references: [Node releases](https://nodejs.org/en/download), [Temurin 21](https://adoptium.net/temurin/releases/?version=21), [Maven wrapper](https://maven.apache.org/wrapper/). Local tools downloaded during M01 live in ignored `.tools/`; they are not part of a fresh checkout. The wrapper downloads Maven and checks its pinned SHA-256. Install the selected Node/JDK versions before running these commands.

The frontend and backend remain separate applications with independent package managers, build contexts and deployable artifacts. Both source folders are now ordinary tracked directories. Previously the parent repository contained unresolved gitlinks without `.gitmodules` or nested Git repositories; a fresh checkout could not recover either application's source. No commit or remote publication is performed by the development scripts.

## Run both applications locally

From the repository root, follow [local startup](platform.md#local-startup) in a PowerShell terminal to create local keys, run the isolated services and start the API. Confirm `http://localhost:8080/api/v1/service-info` responds. In a second terminal run `npm ci` and `npm run dev` from `finance-tracker-react/`. Open `http://localhost:5173` to match the [local origin configuration](../finance-tracker-springboot/src/main/resources/application-local.yml). The default [runtime configuration](../finance-tracker-react/public/runtime-config.json) points to `http://localhost:8080/api/v1`. Use synthetic records and the local Mailpit inbox. Stop the development servers and run `docker compose -f infra/compose.dev.yml stop` from the repository root to preserve the volumes.

## Frontend

Run in `finance-tracker-react/`:

```sh
npm ci
npm run verify
npx playwright install chromium
npm run test:e2e
```

`npm run verify` covers lint, TypeScript, Vitest with coverage, tooling tests, the Vite build and bundle budgets. Playwright tests the production preview against synthetic responses on desktop and mobile Chromium. The [local HTTPS checks](m21-scale.md#browser-and-interruption-checks) separately exercise the packaged app with a real API.

Vitest rejects unmatched requests through MSW. The browser suite blocks external destinations except explicitly intercepted fixtures. Neither suite needs credentials or a remote API. Reports are ignored and CI retains them for seven days. Two workers bound local/CI resource consumption.

Read the [frontend integration guide](frontend.md) for independent hosting, configuration, API sessions and source paths. M20 removed the old JWT client.

Coverage thresholds apply to selected code. The [frontend budget checks](frontend.md#verification-and-budgets) enforce initial and lazy asset limits and reject retired modules in shipped JavaScript.

## Backend

Run in `finance-tracker-springboot/`. On Windows use `./mvnw.cmd` in place of `bash ./mvnw`:

```sh
bash ./mvnw --version
bash ./mvnw -B -ntp test
bash ./mvnw -B -ntp verify
```

`test` runs unit and ArchUnit checks without Docker. `verify` additionally runs `*IT` tests through Failsafe, enforces scoped JaCoCo coverage, produces a CycloneDX dependency inventory and packages the application. Use `verify` as the acceptance command; `package` alone does not run database integration tests. Reports are in `target/surefire-reports/`, `target/failsafe-reports/` and `target/site/jacoco/`.

Integration tests load **only** `classpath:application-test.yml`. A dynamic property source supplies the newly created container's URL and credentials. The static fallback database URL points at a closed local port. Schema creation and fixture truncation occur inside that container only. M02 provider tests send synthetic mail to a disposable Mailpit inbox and encrypted bytes to disposable S3Mock, plus a loopback Resend protocol stub. They never contact a deployed service. Testcontainers removes disposable resources when the test JVM exits.

The [legacy schema and seed fixtures](legacy-fixtures.md) are migration references for M20. They preserve source behavior, including known defects. Do not interpret a characterization assertion as the target requirement when the product specification intentionally changes that behavior.

M04 replaces the legacy JWT API with opaque cookie sessions, CSRF and account-security workflows; see the [identity handoff](identity.md). Legacy routes are denied by the active filter chain. M02 supplies Flyway, safe errors/logging and durable infrastructure; see its [handoff](platform.md). The application is not ready for public launch. Do not point an ordinary application start at an unknown existing database. No live-data ownership or migration decision is established by these tests.

## Contracts and documentation

After successful backend `verify`, run from the repository root:

```sh
node scripts/contracts.mjs --write
npm --prefix finance-tracker-react run contracts:types
node scripts/contracts.mjs
node scripts/verify-docs.mjs
node --test scripts/contracts.test.mjs scripts/contract-changes.test.mjs scripts/audit-backend.test.mjs
python scripts/qualification/inventory.py
```

Review generated changes before committing. [Contract instructions](api-contracts.md) explain 148 implemented operations, 144 planned operations, generated frontend types and breaking-change policy. Documentation verification checks index coverage, local Markdown links and anchors, module entries, API ownership and toolchain consistency.

## Containers and CI

Build contexts remain independent:

```sh
docker build -t finance-tracker-frontend:local ./finance-tracker-react
docker build -t finance-tracker-backend:local ./finance-tracker-springboot
```

For another API origin use the public `PUBLIC_API_URL` and `PUBLIC_ENVIRONMENT` frontend build arguments. Never pass credentials in them. The backend image build runs unit and architecture tests. Run database integration tests separately with Maven `verify` and Docker. See [release preparation](deployment-operations.md) for immutable artifacts and image promotion.

The five paused CI workflows cover [frontend](../.github/workflows/frontend-ci.yml), [backend](../.github/workflows/backend-ci.yml), [contracts and documentation](../.github/workflows/contracts-and-docs-ci.yml), [security](../.github/workflows/security-ci.yml) and [operations](../.github/workflows/operations-ci.yml). The paused [manual promotion workflow](../.github/workflows/release-image.yml) takes a component and a verified main commit. Merging a PR does not open registration.

Security checks include npm audit, OSV checks of Maven dependencies and Trivy scans. `node scripts/audit-backend.mjs` uses the generated CycloneDX inventory and sends dependency names and versions to OSV. Review the [release gates](m21-release-review.md) for outstanding manual and environment checks.

Local results and unrun checks belong in the owning module's evidence record linked from [module status](module-status.md). Hosted workflow results can only be recorded after a real remote CI run. A successful local command is not evidence that branch protection, hosted CI or deployment has been configured.

## Evidence and handoff

| Question | Reproducible check | Where to read the result |
| --- | --- | --- |
| Are the committed requirements and routes mapped? | `node scripts/contracts.mjs --inventory-only` and `python scripts/qualification/inventory.py` | [Coverage index](m21-coverage.md) |
| Did each controller receive a request? | During a clean backend verification enable `-Dfinance.observe-api=true`. From the root run `python -m scripts.qualification.observations finance-tracker-springboot/target`. | [Caller and status table](m21-api-outcomes.md) |
| Do the packaged components agree? | Use a fresh synthetic project for [the integrated journeys](m21-verification.md#reproduction). | [Pilot results](m21-verification.md#cross-feature-results) |
| Did the workload, rollback and recovery succeed? | Follow the [new-candidate procedure](m21-scale.md#repeat-with-a-new-candidate) only when testing another build. | [Final workload](m21-scale.md#final-local-workload-on-13-december) and [restore](m21-scale.md#final-recovery-and-retention) |

Keep project Markdown directly under `docs/`. Link every guide from [README](README.md). Update [module status](module-status.md) with the tested revision, scope, checks, failures, remaining work and links to sanitized evidence. If a generator owns a report, update the generator and verify the regenerated output.
