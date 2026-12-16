# Frontend foundation (M03)

The current [frontend package](../finance-tracker-react/package.json) is 0.18.0. Use [chapter 4](04-frontend-workflows.md) for the original workflow design and the [system walkthrough](system-walkthrough.md) for the implementation.

The original M03 shell called only service information. The current client includes [identity](identity.md), [workspaces](workspaces.md), [transactions](transactions.md), [reports](reports.md), [budgets](budgets.md), [recurrence](recurring.md), [household](household.md), [freelance](freelance-receivables.md), [imports](imports.md), [exports](exports.md), [notifications and support](notifications.md) and [privacy](privacy-retention.md).

## Delivered boundary

The application reads `GET /api/v1/service-info` to check availability, capabilities and [client compatibility](api-contracts.md). An incompatible version produces a visible update notice.

M20 removes the retired JWT/Axios/thunk UI, its obsolete tests and unused dependencies. The production module inventory continues to reject legacy imports and competing API libraries. Original financial semantics remain in the [migration fixtures](legacy-fixtures.md); new features use the shared session/RTK Query boundary.

## Entry points and feature registration

| Concern | Entry point | Consumer rule |
| --- | --- | --- |
| Startup/configuration | [bootstrap](../finance-tracker-react/src/app/bootstrap.tsx), [config](../finance-tracker-react/src/app/config.ts) | Load configuration before creating store/router; no API call after invalid configuration |
| Routes/layout | [router](../finance-tracker-react/src/app/router.tsx), [Shell](../finance-tracker-react/src/app/Shell.tsx) | Add implemented routes with lazy imports; keep unfinished protected features out of navigation |
| Store/session reset | [store](../finance-tracker-react/src/app/store.ts), [session action](../finance-tracker-react/src/api/session.ts) | One store, one API reducer/middleware; dispatch sessionCleared on logout or actor replacement |
| API transport | [baseQuery](../finance-tracker-react/src/api/baseQuery.ts), [baseApi](../finance-tracker-react/src/api/baseApi.ts) | Inject endpoints into baseApi; no component fetch/Axios or another query client |
| Contract types | [generated schema](../finance-tracker-react/src/api/generated/schema.ts) | Regenerate with npm run contracts:types; types do not prove an API is implemented |
| Implemented endpoint | [serviceApi](../finance-tracker-react/src/features/service/serviceApi.ts) | Example endpoint injection and runtime response validation |
| Request identities | [commands](../finance-tracker-react/src/api/commands.ts), [tags](../finance-tracker-react/src/api/tags.ts) | Command snapshots, strong version ETags and actor/workspace scoped invalidations |
| Forms and errors | [errors](../finance-tracker-react/src/api/errors.ts), [TextField](../finance-tracker-react/src/shared/ui/TextField.tsx), [Button](../finance-tracker-react/src/shared/ui/Button.tsx) | Map errors only to declared form fields; use native forms and typed validation |
| Accessible interactions | [Dialog](../finance-tracker-react/src/shared/ui/Dialog.tsx), [PageHeading](../finance-tracker-react/src/shared/ui/PageHeading.tsx), [ErrorNotice](../finance-tracker-react/src/shared/ui/ErrorNotice.tsx) | Native modal focus/Escape, route title/focus, retry delay and support reference |
| Exact values | [money](../finance-tracker-react/src/shared/money.ts), [dates](../finance-tracker-react/src/shared/dates.ts) | Decimal strings and calendar dates; never convert financial amounts to Number |

The store holds server state and a presentation epoch only. Keep identity and workspace state in memory. Session clearing increments the epoch, unmounts route-local forms, clears CSRF, aborts running requests and resets the API cache. Generation checks reject responses from an old session. A BroadcastChannel sends only the constant `session-cleared`, never credentials, actor IDs or financial values. Incoming notifications do not rebroadcast. Passive bootstrap calls sessionEstablished() without broadcasting; only explicit login/actor replacement uses sessionEstablished(true). Do not dispatch it for routine refreshes of the same actor. This prevents two tabs from repeatedly resetting one another.

Repeated 401s are latched to prevent refetch loops. Successful identity bootstrap or login resets the latch. Logout, session loss and actor changes clear the previous session state. Workspace changes clear area-specific data. The client does not persist API caches or queue offline writes. See the [identity](identity.md) and [workspace](workspaces.md) contracts for the lifecycle.

## Runtime deployment contract

`public/runtime-config.json` contains exactly three public values:

```json
{
  "apiBaseUrl": "http://localhost:8080/api/v1",
  "frontendVersion": "0.18.0",
  "environmentLabel": "local"
}
```

The frontend version must equal the built package version. The API must match the independently configured `finance-api-origin` metadata in index.html. URLs with credentials, queries, fragments or a different API path are rejected. Local mode requires a loopback API and a loopback frontend hostname. Staging/production require HTTPS and a non-loopback API. Configuration fetches omit cookies, refuse redirects, use no-store, enforce JSON/size checks and time out after five seconds. Missing files and SPA fallback HTML produce a recoverable configuration error before API startup.

The origin comparison is a deployment-error defense. Someone able to rewrite both HTML and runtime configuration controls the site; browser CSP and trusted delivery remain necessary.

Run these commands from the frontend directory:

```sh
npm ci
npm run dev
npm run verify
npm run test:e2e

# Configure an already-built artifact for a separately hosted API:
npm run configure:runtime -- --api-url https://api.example.com/api/v1 --environment production
npm run check:bundle
```

The example domain is not a deployed endpoint. Configuration updates dist/runtime-config.json, dist/index.html's approved origin and Cloudflare-compatible dist/_headers. The JavaScript can remain unchanged. Apply the matching exact frontend-origin CORS configuration to the backend. See [identity](identity.md) for session cookies and CSRF.

NGINX serves configuration with no-store, assets immutably and HTML with revalidation; missing configuration/assets return 404 rather than the SPA. Its hidden-path rule blocks build inventories. Vercel's configuration gives runtime/assets explicit cache policy and excludes them from the SPA rewrite. The generated _headers file applies on hosts that support that format; it is not an NGINX/Vercel policy. Check equivalent CSP, TLS and security headers on the chosen host before launch. The [runbook](deployment-operations.md) describes the local rehearsal.

The Docker build accepts public `PUBLIC_API_URL` and `PUBLIC_ENVIRONMENT` arguments and runs the same configuration/bundle gate. They contain no secrets. Local defaults deliberately fail on a public frontend host, preventing accidental public use of localhost configuration. Preserve separate frontend/backend deployments.

## Request and mutation policy

- Requests are relative API paths; params are separate. Every request uses a UUID X-Request-ID, cookies included, no-store and redirect refusal. Authorization bearer headers are removed.
- Reads retry transient network/502/503/504 failures at most twice with bounded jitter within a total 15-second request budget. A Retry-After response is returned to the UI without an early retry. There is no retry for 401/403/404/409/412/429.
- Writes require an explicit policy: command key, version, or contract-approved unkeyed action (such as login and logout). This is client discipline; the backend must enforce its own contract.
- createCommand captures a UUID and serialized body once at user confirmation. Retain that immutable intent in memory when the outcome is uncertain; a deliberate retry uses the same key, path and exact body. A changed action requires a new intent. Never manufacture a fresh key automatically after a timeout.
- Versioned writes send a strong quoted positive version in If-Match. A 412 asks for refresh/review, never automatic overwrite.
- The CSRF token is loaded lazily for writes, cached only in a private in-memory object, and shared across concurrent requests. Exactly one retry is allowed after an explicit 403 CSRF_INVALID rejection, with a refreshed token and unchanged command. Other write failures are never automatically replayed.
- An unknown network/timeout/5xx write outcome is presented as unknown, not as a definitive failed save. Server detail/stack/field messages are not displayed. Only known safe messages, validated UUID support references and allowlisted field paths reach components.
- Keep RTK Query arguments scoped by actor/workspace as well as tags. workspaceTag and actorTag prevent invalidating another actor/workspace's records. Reset on actor changes even when identifiers appear identical. A membership change must invalidate all affected projections.
- Unsubscribed query data is removed immediately. Mount freshness is 30 seconds; focus refresh runs when cached queries are stale, reconnect refreshes subscribed queries. All feature forms must account for errors/refetches without silently overwriting unsaved inputs.

The original M03 unit tests used synthetic identity and command responses. For the implemented routes and runtime coverage see [API observations](m21-api-outcomes.md).

## Money, dates and accessibility

Input amounts accept decimal strings with at most two fractional digits and an absolute transaction limit of 999999999.99. Zero and negative inputs require explicit field policy. Decimal.js performs arithmetic with 40 digits of precision; totals enforce the NUMERIC(19,2) range. BigInt grouping keeps formatting exact beyond Number's safe integer range. No helper silently rounds extra precision. Date-only strings are validated as calendar dates and never parsed into a timezone-shifting instant. workspaceToday uses an explicit IANA timezone.

Fields associate labels/hints/errors; pending buttons prevent repeat activation. Route headings update title and focus. Navigation has a skip link/current-page indication, responsive mobile modal, Escape support and focus restoration. Loading/offline/session changes are announced. Respect reduced-motion preferences. Automated axe checks supplement browser keyboard checks; they are not a complete manual WCAG certification.

## Verification and budgets

`npm run verify` runs zero-warning lint, TypeScript, unit/component coverage, runtime-packaging script tests, production build and the bundle gate. Playwright runs the production preview in desktop/mobile Chromium with synthetic service responses; no identity fixture is presented as a real backend journey.

The bundle checker follows transitive static imports from Vite's manifest and computes gzip sizes. The initial overview budget is JS 250 KiB, CSS 50 KiB, all initial resources 500 KiB; each lazy route's additional resources are limited to 200 KiB. Shared initial imports are counted once. It checks route splitting and the production module inventory. Reports live under ignored dist/.vite and CI uploads the budget report. This measures shipped assets, not runtime Core Web Vitals, load capacity or a deployed CDN.

Use the [M03 verification record](m03-verification.md) for measured results and remaining acceptance work. Future modules should extend the relevant endpoint/form tests and keep this gate passing rather than reanalyzing the retired application.

Implementation references: [RTK Query custom base queries](https://redux.js.org/toolkit/rtk-query/usage/customizing-queries), [fetchBaseQuery](https://redux.js.org/toolkit/rtk-query/api/fetchBaseQuery), [cache behavior](https://redux.js.org/toolkit/rtk-query/usage/cache-behavior), and [Decimal.js](https://mikemcl.github.io/decimal.js/).

## M11 household integration

Frontend 0.11.0 adds lazy household hub/detail routes and shared allocation fields for recurrence. Shared transaction history remains on the existing history route. Forms require server split review and visibility acknowledgement; private links use their own authorized API. Actor-scoped report invalidation refreshes personal household shares after shared changes. See [household handoff](household.md).

## M12 household decisions

The household hub links to a paged list of payments and an individual settlement. The server supplies the actions available to the current member. Decisions keep their original command key and ETag on retry. Area history and the member's departure statement have separate routes. The latter lets the member download all pages before leaving. See the [settlement guide](settlements.md).
