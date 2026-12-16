# M03 verification

Implementation and local acceptance completed on 2 November 2026. Hosted CI has not run. This record covers the frontend foundation, not registration, authenticated finance workflows or public-launch readiness.

## Source and scope

The working-tree source fingerprint is `e409d63be7e1f2bb216798ace46036275eedc0e269effe6da878fb31d416aa44` across 262 source/configuration files. The M02 source baseline was preserved locally before moving legacy code. No reviewed commit, remote push or deployment was made.

M03 activates the responsive public shell, runtime configuration, one RTK Query layer, in-memory session/CSRF lifecycle, safe error/retry/command primitives, exact amount/date helpers, lazy routes and asset budgets. Legacy consumers/tests are isolated. The backend advertises validated frontend version 0.3.0; SERVICE-INFO remains its only v1 capability. No additional target operation or functional requirement is declared complete.

## Executed checks

| Check | Result |
| --- | --- |
| Frontend lint and TypeScript | Passed with zero lint warnings |
| Unit/component suite | **60 tests across 9 files**, all passed; includes 14 retained legacy characterization tests |
| Scoped coverage | **98.66% lines (222/225), 89.96% branches (242/269), 93.04% statements, 90.76% functions**; enforced thresholds pass |
| Runtime packaging test | Passed: independent HTTPS API, matching HTML metadata/config/CSP output, unchanged JS and invalid settings rejected without replacing valid configuration |
| Production browser suite | **16 tests**, all passed: desktop and mobile Chromium, eight scenarios each |
| Accessibility/interaction | axe checks pass for overview, status, mobile menu and dark-theme guidance; keyboard traversal, modal wrapping/Escape/focus return, route-heading focus, no horizontal overflow |
| Lazy loading/recovery | Overview does not load service/help chunks or call APIs; service loads on navigation; failed route chunks show recovery; unavailable routes show not-found |
| Configuration/privacy/errors | Invalid config prevents API calls; safe 429 messages and retry delay; theme-only persistence; retired credential removal; offline and cross-tab clear announcements |
| Session edge cases | Malformed 401 still clears state; repeated 401s cannot loop through resets; stale in-flight responses cannot repopulate cache; a newly established session resets the unauthorized latch |
| Financial/request primitives | Exact decimal arithmetic and grouping beyond Number precision; calendar dates/timezones; scoped tags; immutable body/key replay; one CSRF refresh; no write retry after uncertain outcomes or 412 |
| Backend regression | **70 tests**, zero failures/errors/skips, clean verify and all coverage gates passed on 31 October; backend source unchanged since that run |
| Real frontend/backend connection | Production preview at localhost:5173 called the packaged local backend at localhost:8080; service-info 200, version supported, registration false, SERVICE_INFO only, exact CORS with credentials, no-store and UUID request ID |
| Contract/tooling | 22 implemented operations verified; regenerated canonical TypeScript matches; six root tooling tests and actionlint passed |
| Secret scan | Trivy repository secret scan passed with no findings; local secrets, caches and generated artifacts excluded |
| Dependency audit | No high/critical findings; 14 moderate development-tool dependency findings, detailed below |
| Frontend image | Clean Linux npm ci, compile/runtime configuration/budget gate and image build pass; packaged deep link 200, missing config/assets 404, hidden metadata 403, expected no-store/no-cache/immutable and security headers |
| Hosted workflows / production environment | Not run; not represented as passing |

Coverage includes the API/config/store/money/date primitives and retained legacy boundaries configured in Vitest. It is not whole-application coverage. The store's branch coverage (52.94%) does not fully cover its focus/visibility callbacks. Browser tests check focus/navigation interactions; their coverage is not merged into the Vitest percentage. The final session-notification and modal changes are included in the final verification run and source fingerprint.

## Asset measurements

The budget script follows Vite's static-import graph; route totals exclude already-loaded shared files. Gzip sizes are computed locally, not observed CDN transfer sizes. The initial total conservatively includes raw runtime configuration and favicon bytes.

| Resource | Measured | Limit |
| --- | ---: | ---: |
| Initial JavaScript | 130,043 bytes / 127.00 KiB gzip | 250 KiB |
| Initial CSS | 2,077 bytes / 2.03 KiB gzip | 50 KiB |
| Initial resources total | 132,876 bytes / 129.76 KiB | 500 KiB |
| Additional service route | 1,395 bytes / 1.36 KiB gzip | 200 KiB |
| Additional help route | 609 bytes / 0.59 KiB gzip | 200 KiB |

The module inventory contains no legacy, Axios, Recharts or retired query-library modules. A small SVG replaces the legacy favicon in the active entry page. The M02 legacy application emitted a 265.44 kB gzip JS bundle; this is a useful historical comparison, not a controlled runtime performance benchmark. Core Web Vitals, real-device/network performance and capacity testing remain M21 work.

## Dependency follow-up

The 2 November npm audit reports **14 moderate findings propagated from one minimatch advisory**, not 14 independent vulnerabilities. The resolved affected copies are development dependencies: minimatch 10.2.6 (lint tooling) and 5.1.9 (OpenAPI tooling). The production module inventory contains neither. The existing CI threshold is high/critical, which this result satisfies; the all-severity audit command exits nonzero and is not recorded as a clean audit.

[GHSA-g3hv-75wg-m249](https://github.com/advisories/GHSA-g3hv-75wg-m249) describes resource exhaustion from attacker-controlled glob patterns, with a fix in 11.0.1. A forced major override across the v5/v10 consumers is not an established compatible fix. Track compatible tooling updates and re-run lint/type generation/build under M01 maintenance, before M19/M21 release qualification. Do not expose build tools to user-supplied glob patterns. No blanket audit exclusion or severity downgrade was added.

## Corrections found during verification

- Parallel cold Vitest workers timed out on the local machine; both unit/browser suites now use two workers, with no tests skipped.
- MSW reconstructs handler Requests; credential assertions moved to the actual fetch boundary while HTTP headers/body remain checked in handlers.
- Malformed unauthorized responses initially escaped reset; status handling now considers the original HTTP status independently of JSON parsing.
- Repeated unauthorized responses initially risked remount/refetch loops; one clear per session plus an explicit sessionEstablished action prevents them.
- Passive bootstrap now avoids rebroadcasting session establishment; explicit login/actor replacement can notify other tabs once, preventing bootstrap notification loops.
- The mobile modal initially let backward tabbing escape; explicit wrapping now passes both directions plus Escape/focus restoration.
- Runtime artifact configuration rejects invalid production origins before writes, and keeps the JS artifact unchanged.
- NGINX locations carry their own security/cache headers because location-level add_header directives replace inherited header definitions.

## Reproduction and artifacts

Follow [development commands](development.md) and the [frontend guide](frontend.md). Use the pinned Node/npm/JDK and Docker toolchain.

```sh
npm --prefix finance-tracker-react run verify
npm --prefix finance-tracker-react run test:e2e
node scripts/contracts.mjs
node scripts/verify-docs.mjs
node --test scripts/contracts.test.mjs scripts/audit-backend.test.mjs
docker build -t finance-tracker-frontend:m03 ./finance-tracker-react
```

Ignored local evidence includes .artifacts/m03-frontend-verify.log, m03-browser.log, m03-backend-verify.log, m03-live-smoke.json, m03-live-service.png, m03-npm-audit.json, m03-secret-scan.json, m03-image-build.log and m03-hosting-smoke.json. Browser reports/screenshots are in frontend test-results/playwright-report; scoped coverage is in coverage; the asset report is dist/.vite/bundle-report.json.

Screenshots were visually inspected for the desktop service view and desktop/mobile overview. This is not a manual screen-reader certification. No real financial records, account creation, provider emails or deployed systems were used. Task-owned preview/backend processes and smoke-test containers were stopped after verification; synthetic local service volumes were preserved.

## Remaining acceptance

Record a reviewed commit and actual hosted workflow URLs before marking M03 DONE. M04 owns real cookie sessions, CSRF/session bootstrap, verification/recovery and guards. M05 owns workspace authorization. M19 must validate the chosen host's CSP/cache/TLS/CORS and runtime secret/provider configuration; M21/M22 own release qualification and launch.
