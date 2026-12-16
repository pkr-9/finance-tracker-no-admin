# M05 verification

Implementation and local verification completed on 3 November 2026. Hosted CI has not run. This record covers workspace setup, authorization, invitations, participants and ownership; it does not qualify financial workflows or a public launch.

## Source and delivered scope

Starting commit: `5b74106` (`M4 done`). M05 is in the working tree. The normalized source fingerprint is `3660eedc676af3d3fe33dad3d145810ff3ad8e69be36805b4aac444543071678` across 303 source/configuration files. Documentation, local secrets, caches and build outputs are excluded. No commit, push, cloud deployment or real-data migration was performed.

Fourteen M05 operations bring the implemented v1 contract to **33 operations**. Flyway V5 adds workspaces, memberships, participants, invitations, encrypted delivery metadata and workspace receipt constraints. The frontend provides area setup/switching, settings, owner/member views, invitation review/acceptance, dependent aliases and ownership transfer. SERVICE-INFO supports 0.5.0 alongside 0.4.0 and adds WORKSPACES.

## Executed checks

| Check | Result |
| --- | --- |
| Backend clean verify | **114 tests: 46 unit/architecture and 68 integration**, zero failures/errors/skips; all coverage gates passed |
| Workspace coverage | **98.32% lines (234/238), 90.32% branches (112/124)** across workspace classes plus RequestCommand; both 80% gates pass |
| New workspace integration suite | **18 tests** using actual HTTP, cookies/CSRF, isolated PostgreSQL, encrypted envelopes and a synthetic email-port recorder |
| Frontend lint / TypeScript / build | Passed with zero lint warnings |
| Frontend unit/component suite | **66 tests across 12 files**, all passed |
| Frontend scoped coverage | **98.28% lines (229/233), 88.42% branches (252/285), 92.13% statements and 89.55% functions**; configured gates pass |
| Runtime packaging | One test passed; independent frontend/API runtime configuration remains supported |
| Browser suite | **38 tests**, all passed on desktop and mobile Chromium |
| Accessibility and interaction | Automated axe checks pass, including household settings on desktop/mobile; visible scope labels, draft clearing, member-only controls and no horizontal overflow verified |
| Real packaged integration | Two verified synthetic accounts, private/household setup, Mailpit invitation delivery, explicit fragment review/acceptance, private-area isolation, dependent creation/archive, reauthenticated ownership transfer and old-owner UI clearing passed |
| Contracts | 33 exported operations match the snapshot; canonical generated TypeScript compiled; 142 planned operations retain exactly one owner |
| Compatibility / tooling | Pinned oasdiff found no breaking changes to the committed v1 contract; seven root tooling tests, actionlint, documentation validation and whitespace checks pass |
| Backend advisory audit | OSV checked **180 components**, with zero findings |
| Frontend advisory audit | Zero high/critical; **14 moderate development-tool findings** retained, as detailed below |
| Secret scan | Trivy repository scan: **zero findings**; local secrets, caches and generated outputs excluded |
| Hosted CI / production qualification | Not run; not represented as passing |

Frontend coverage is scoped to the configured shared API/configuration/store/date/money primitives; it is not whole-UI coverage. Browser tests use explicit API fixtures. The separate live smoke uses the actual packaged backend, compiled frontend, PostgreSQL and Mailpit. Automated accessibility checks and a visual review of the synthetic household screenshot do not certify screen-reader usability.

## Security and concurrency evidence

The workspace integration suite checks separate users and households, private-area isolation, owner/member permissions, absent and stale ETags, strict request fields, exact idempotency replay and changed-intent rejection. It verifies one private area per kind, pending invitations reserving adult places, concurrent last-place invitations, concurrent private-area creation and concurrent invitation acceptance at the three-household limit.

Invitation tests cover encrypted addresses, hashed tokens, no token/contact leakage in unauthorized responses, verified recipient matching, read-only preview, explicit sharing acknowledgment, expiry, reissue, revocation, consumed-link replay, signed pagination scope, delivery suppression and expired contact cleanup. Address quotas apply across areas. The actual mail protocol is exercised by the separate live Mailpit smoke and retained platform/provider tests.

Ownership transfer requires recent authentication, a fresh workspace version and an active adult member. Tests assert that only one owner remains, the former owner loses owner-only permissions, old owner commands cannot replay, and invalid database owner states are rejected at commit. Dependent tests cover same-household responsibility, responsibility changes, archived identity preservation, exact limits, and rejected adult/foreign IDs. The participant port rejects archived and read-only writes.

Browser/unit checks verify clearing caches and forms during area changes, rejection of late previous-area responses, no private local/session storage, preservation of fragment tokens during initial session bootstrap, explicit review/acceptance and reuse of an uncertain creation's exact body/key. Ownership transfer additionally clears cached owner-only data in the live workflow.

## Asset measurements

Local gzip measurements use the Vite static-import graph; lazy increments exclude already-loaded shared modules. They are not CDN transfer or real-device performance measurements.

| Resource | Bytes | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 134,277 | 250 KiB |
| Initial CSS | 2,320 | 50 KiB |
| Initial resources total | 137,380 | 500 KiB |
| Additional area chooser | 3,278 | 200 KiB |
| Additional invitation page | 2,261 | 200 KiB |
| Additional workspace settings | 4,912 | 200 KiB |

The active bundle continues to exclude retired legacy/transport/chart modules. M21 still owns load tests, Core Web Vitals and deployment capacity qualification.

## Findings resolved and retained limits

- Initial Docker-unavailable runs were not accepted as evidence. Final suites ran with isolated containers and no skipped tests.
- The contract export test previously expected workspace routes to be absent. It now requires those routes and keeps future account routes absent.
- A concurrency fixture initially raced first-time CSRF initialization instead of area creation. It now establishes CSRF before racing the domain writes; production controls were unchanged.
- Initial workspace branch coverage was below 80%. Additional responsibility, retention, expiry, quota and validation tests raised it above the unchanged gate.
- Initial session bootstrap used to remount a fragment-link page after removing its URL fragment. Only the very first bootstrap can now preserve that public page; later identity/scope transitions still clear private forms/caches.
- The npm audit retains the **14 moderate minimatch development-tool findings** recorded in [M03 evidence](m03-verification.md#dependency-follow-up). No dependencies were added by M05. The high/critical gate passes, but the all-severity audit is not clean. Compatible tooling updates remain a prelaunch follow-up; no suppression or severity downgrade was added.

Invitations cannot grant access before acceptance. An already-in-flight revoked email can still arrive, but the server rejects its link. SMTP is not an exactly-once delivery protocol. Membership removal, departure statements, balances, historical financial responsibility, closure and privacy purge are deliberately assigned to M11/M12/M18. The `FinancialExitPolicy` port has no permissive default implementation.

## Reproduction and retained artifacts

Use the pinned tools in [development](development.md) and the [workspace guide](workspaces.md). Backend `mvnw clean verify` needs Docker. Then run:

```sh
npm --prefix finance-tracker-react run verify
npm --prefix finance-tracker-react run test:e2e
node scripts/contracts.mjs
npm --prefix finance-tracker-react run contracts:types
node --test scripts/contracts.test.mjs scripts/audit-backend.test.mjs
node scripts/audit-backend.mjs finance-tracker-springboot/target/bom.json .artifacts/m05-backend-audit.json
node scripts/verify-docs.mjs
node scripts/source-fingerprint.mjs
```

The live script uses the separate local `finance_m05_smoke` database. No existing database was converted. Test-owned backend/preview processes and local Compose services were stopped after verification; existing volumes and synthetic records were preserved.

Ignored local evidence includes `.artifacts/m05-backend-verify.log`, `m05-frontend-verify.log`, `m05-browser.log`, `m05-live-smoke.json`, `m05-live-household.png`, `m05-backend-audit.json`, `m05-npm-audit.json` and `m05-secret-scan.json`. Backend XML/coverage reports and the CycloneDX inventory are in `target`; frontend coverage/browser/asset reports are under `coverage`, `test-results`, `playwright-report` and `dist/.vite`.

## Remaining acceptance

Record a reviewed commit and hosted workflow results before marking M05 DONE. M06 can consume the locally verified workspace/participant authorization ports and scoped frontend foundation. Production registration, published policies, provider credentials, backup/restore, real-data conversion and integrated launch qualification remain later-module gates. These checks do not establish production readiness.
