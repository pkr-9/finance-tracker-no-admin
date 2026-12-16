# M04 verification

Implementation and local verification completed on 3 November 2026. Frontend, backend and real browser/API/Mailpit checks pass, including the updated Bouncy Castle dependency. Hosted CI has not run. This record covers identity and account security, not workspace authorization, finance workflows or public-launch readiness.

## Source and scope

The starting commit is `c9644a7` (`api fixed`), containing M01–M03. M04 changes are in the working tree. The source fingerprint is `7b5d94dc52971f65800670b370f3f1e0d840137366f0922045b4f18b97e33ed1` across 281 source/configuration files, excluding documentation, local secrets, caches and build outputs. No commit, push or deployment was made during M04.

M04 implements all 16 AUTH and two PROFILE operations, with SERVICE-INFO advertising version 0.4.0 and the identity/profile capabilities. Flyway V4 creates UUID identities, policy acceptance, Spring Session JDBC tables, session metadata, one-use token digests, encrypted pending mail and login counters. It adds identity foreign keys to platform records. Legacy tables remain for M20 conversion; no real accounts or financial records were migrated.

The active browser uses opaque HttpOnly cookies, in-memory CSRF, actor-scoped queries and explicit session cleanup. Legacy JWT acceptance and the immediate user-delete endpoint are removed. Public registration remains closed in production until published policies and launch qualification; local policy pages are synthetic-development previews.

## Executed checks

| Check | Result |
| --- | --- |
| Frontend lint, TypeScript and production build | Passed with zero lint warnings |
| Frontend unit/component suite | **64 tests across 11 files**, all passed; includes retained legacy characterization tests |
| Frontend scoped coverage | **98.27% lines (228/232), 88.88% branches (248/279), 92.06% statements, 89.39% functions**; configured gates pass |
| Runtime packaging test | One test passed: independent runtime origin/configuration packaging |
| Production browser suite | **28 tests**, all passed on desktop and mobile Chromium |
| Accessibility/interaction | Automated axe checks pass for account and registration plus retained shell views; responsive account layout, readable errors, explicit confirmation, profile conflict preservation and cross-tab sign-out checked |
| Backend clean verification | **94 tests: 44 unit/architecture and 50 integration**, zero failures/errors/skips; clean verify and all coverage gates passed with Bouncy Castle 1.86 |
| Backend identity coverage | **98.68% lines (373/378), 80.71% branches (205/254)** across the identity package; 80% module line/branch and 90% session-policy branch gates pass |
| Real packaged API / compiled frontend | Passed: registration, Mailpit delivery, fragment verification, login, profile ETag update, reauthentication, password change, cross-tab clearing, logout, recovery/reset, HttpOnly cookie and no private browser storage |
| Contracts | 19 v1 operations match the final backend export; regenerated TypeScript is unchanged; all 142 planned operations retain exactly one owner |
| Compatibility/tooling | Seven root tooling tests, actionlint and pinned oasdiff passed; only the exact 15 retired legacy paths are excluded from comparison |
| Dependency audit | Final OSV audit: **180 backend components, zero findings**; npm: zero high/critical, 14 moderate development-tool findings |
| Secret scan | Trivy repository secret scan passed with **zero findings**; local secrets, caches and generated outputs excluded |
| Hosted workflows / production environment | Not run; not represented as passing |

Frontend coverage measures the API/config/store/money/date primitives configured in Vitest, not the whole identity UI. Browser tests use API fixtures. The separate live smoke uses the actual packaged backend, compiled frontend, PostgreSQL and Mailpit. Automated accessibility checks do not certify screen-reader usability.

## Security acceptance coverage

The real HTTP identity suite covers cookie/CSRF/origin enforcement, rejected legacy routes and bearer credentials, verified-user authorization, token expiry/reissue/replay and concurrent consumption, registration-cap races, generic recovery acknowledgments, unknown-address behavior, credential changes, all-session revocation, email uniqueness, old-address notices, reauthentication freshness, actor-scoped session aliases/cursors, stale profile ETags, idle/absolute expiry, security-version invalidation, deletion-state rejection, rate limits and encrypted-mail cleanup.

Unit tests cover legacy BCrypt compatibility and upgrade, Unicode password boundaries, malformed hashes, production cookie flags, exact session-policy deadlines and bounded password-hashing concurrency. New Argon2id hashes use 19 MiB, two iterations and parallelism one; only two expensive operations may run concurrently per instance. This is a bounded implementation, not a production capacity benchmark. The bundled common-password corpus is limited and is not a comprehensive breach database.

Legacy financial characterization tests intentionally bypass the new security filter to retain conversion fixtures. They do not demonstrate that old APIs remain publicly callable. Identity integration tests separately prove those routes are denied by the actual chain.

## Asset measurements

These are local gzip measurements from the Vite static-import graph, not CDN transfer observations. Lazy totals exclude shared initial resources.

| Resource | Measured bytes | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 132,918 | 250 KiB |
| Initial CSS | 2,172 | 50 KiB |
| Initial resources total | 135,880 | 500 KiB |
| Additional account route | 3,392 | 200 KiB |
| Additional authentication route | 3,651 | 200 KiB |
| Additional policy route | 1,433 | 200 KiB |
| Additional help route | 705 | 200 KiB |
| Additional service route | 1,829 | 200 KiB |

The active production module inventory excludes the legacy UI and its retired transport/chart dependencies. Real-device performance, Core Web Vitals and deployment load testing remain M21 work.

## Dependency findings and corrections

The first backend audit identified five advisories in Bouncy Castle 1.83. The dependency was updated to **1.86**, the maintainer's [current stable release](https://www.bouncycastle.org/resources/new-release-bouncy-castle-java-1-86/). The full backend verification and final OSV audit passed with that version. No advisory suppression or gate downgrade was added. The audit is a dated advisory lookup, not a guarantee that dependencies have no undiscovered vulnerabilities.

The npm audit retains the same **14 moderate development-tool findings** documented in [M03 evidence](m03-verification.md#dependency-follow-up), propagated from the minimatch advisory. There are no high/critical findings. This passes the configured high-severity gate, but is not a clean all-severity audit. Compatible tooling updates remain a prelaunch follow-up.

Verification also corrected login-counter timestamp precision at PostgreSQL boundaries, transactional job-lease checks, session-expiry notification duplication, and ambiguous browser-test status locators. The real smoke script now waits for the actual one-email-per-address-per-minute quota before recovery; the server quota was preserved.

## Reproduction and artifacts

Use the pinned tools and commands in [development](development.md). Run backend `mvnw clean verify` with Docker available, then:

```sh
npm --prefix finance-tracker-react run verify
npm --prefix finance-tracker-react run test:e2e
node scripts/contracts.mjs
npm --prefix finance-tracker-react run contracts:types
node --test scripts/contracts.test.mjs scripts/audit-backend.test.mjs
node scripts/audit-backend.mjs finance-tracker-springboot/target/bom.json .artifacts/m04-backend-audit.json
node scripts/verify-docs.mjs
node scripts/source-fingerprint.mjs
```

For the real browser smoke, follow the isolated `finance_m04_smoke` database instructions in the [identity handoff](identity.md#repeating-the-real-local-smoke-test). Never point that script at real user data. Repeated runs consume local registration/IP quotas; do not disable production controls to make repeated smoke runs pass.

Ignored local evidence includes `.artifacts/m04-backend-verify.log`, `m04-frontend-verify.log`, `m04-browser.log`, `m04-live-smoke.json`, `m04-live-account.png`, `m04-backend-audit.json`, `m04-npm-audit.json` and `m04-secret-scan.json`. Backend reports are under `target/surefire-reports`, `target/failsafe-reports` and `target/site/jacoco`; the 180-component inventory is `target/bom.json`. Frontend reports are under `coverage`, `test-results` and `dist/.vite`.

The synthetic account screenshot was visually inspected. Task-owned preview/backend processes and local Compose services were stopped after verification; existing volumes and the synthetic smoke database were preserved. No external recipients, real user records or deployed systems were used.

## Remaining acceptance

Record the reviewed commit and hosted workflow URLs before marking M04 DONE. M05 must add workspace membership authorization to the UUID actor context; an authenticated actor is not authorization to any workspace. M17/M19 own published policies and operational configuration, M18 owns deletion, M20 owns real legacy adoption, and M21/M22 own integrated qualification and launch. No deployment capacity, external email deliverability or live-data migration has been certified here.
