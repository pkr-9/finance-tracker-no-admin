# 4. Frontend workflows and API triggers

Status: Target React application behavior. Operation IDs refer to the [API catalog](03-api-contract.md). All visible controls must have a working action, pending state, success state, and recoverable failure path before release.

## 1. Application composition

React Router owns navigation and URL search parameters. RTK Query owns server data and request lifecycle. Small Redux slices hold only session presentation state, workspace selection, and UI preferences; they do not copy transaction lists or calculated totals out of the query cache. The original plan used React Hook Form and Yup. The current frontend uses native form controls and typed validation. See the [expense walkthrough](system-walkthrough.md#one-expense-from-form-to-report). Decimal.js handles display calculations; server calculations remain authoritative. Client validation improves feedback but never substitutes for server validation.

`src/api/baseApi.ts` and its `baseQuery.ts` adapter define one `fetchBaseQuery` with the configured API origin, credentials included, request ID, safe error normalization, and CSRF header on writes. Feature endpoints inject into that API. Application bootstrap remains in `src/app/`, matching the architecture tree. Mutation hooks require a command key or version where the contract requires them. Never scatter fetch/Axios calls inside components. A route-level error boundary handles rendering errors without exposing financial state in telemetry.

Public runtime configuration is loaded from `/runtime-config.json` before bootstrap. It contains only `apiBaseUrl`, `frontendVersion`, and `environmentLabel`. Validate the URL against the deployment's allowed HTTPS API origin and fail with a usable configuration error if absent/invalid. No secret, private storage key, email-provider token, or database setting belongs in Vite variables, frontend bundles, source maps, or runtime configuration.

Private information stays in memory. Do not persist authentication, finance queries, imported rows, or unsaved financial forms in localStorage, sessionStorage, IndexedDB, service-worker caches, or analytics. A non-sensitive theme choice is permitted. There is no offline mutation queue in release one. The browser network cache must respect API `no-store`. On sign-out or 401, reset RTK Query, clear forms/temporary blobs, remove the last workspace selection, and replace the route. Broadcast a non-sensitive logout/session-change signal across tabs with BroadcastChannel.

## 2. Bootstrap and route guards

```mermaid
sequenceDiagram
    participant B as Browser SPA
    participant A as API
    B->>B: Load validated public runtime configuration
    B->>A: AUTH-CSRF with credentials
    A-->>B: CSRF token, pre-auth cookie
    B->>A: AUTH-ME
    alt no active session
        A-->>B: 401
        B->>B: Show sign-in; keep no private cache
    else unverified account
        A-->>B: Session with emailVerified=false
        B->>B: Verification/profile/security routes only
    else verified account
        A-->>B: Verified session
        B->>A: WS-LIST
        A-->>B: Authorized workspaces
        B->>B: Select accessible workspace or show setup
        B->>A: Fetch visible route queries
    end
```

The server returns 401 for an anonymous session check without making it a user-visible error toast. Successful login rotates the cookie; fetch AUTH-CSRF again, then AUTH-ME and WS-LIST. Do not assume the login response contains every permission. URL workspace IDs are checked against the current workspace list and by every API request. A missing/inaccessible workspace clears its cached data and routes to the area chooser with a neutral explanation.

Public `/login`, `/register`, `/recover`, `/reset-password`, `/verify-email`, `/help`, `/privacy`, `/terms`, and `/service` routes are available without private data. Recovery/verification/invitation tokens arrive in the URL fragment, are copied into memory, and are immediately removed using `history.replaceState`; never put them into query logs, referrers, telemetry, or global Redux state. Token POST operations run only after the relevant user action; email link GETs do not change credentials or join a household.

Authenticated identity routes include `/verify-required`, `/settings/profile`, `/settings/security`, and `/settings/sessions`. Verified routes use `/overview`, `/onboarding`, and `/w/:workspaceId/...`. Workspace navigation displays the area name/type at all times, especially during imports, reports, and sharing. Private and shared scopes use plain labels in addition to color/icons.

## 3. Route and action matrix

The following matrix covers initial data fetches and all mutation triggers. A slash between operation IDs indicates separate actions, not a single combined call. Fetch only data visible on the route; lazy-load dialogs and secondary tabs.

| Route/screen | Initial/read triggers | User action → API trigger |
| --- | --- | --- |
| `/login` | SERVICE-INFO; bootstrap CSRF | Submit → AUTH-LOGIN; recover link navigates; success refreshes CSRF/session/workspaces |
| `/register` | SERVICE-INFO, terms/privacy versions | Submit adult attestation and accepted versions → AUTH-REGISTER; show generic email instructions |
| `/recover` / `/reset-password` | CSRF | Request email → AUTH-RECOVER; submit new password/token → AUTH-RESET; success clears sessions and goes to login |
| `/verify-email` / `/verify-required` | AUTH-ME if signed in | Confirm token → AUTH-VERIFY; resend → AUTH-RESEND; verification success refetches AUTH-ME and WS-LIST |
| `/onboarding` | WS-LIST | Choose area/name/timezone → WS-CREATE; financial account setup → ACCOUNT-CREATE; add first record or import |
| `/overview` | REPORT-OVERVIEW, WS-LIST | Select area → navigation; period change → refetch with new URL filters; no mixed-scope total |
| `/w/:w/dashboard` | REPORT-SUMMARY, REPORT-CATEGORIES; due items only if visible | Period/account filters → new query keys; card/chart selection → transactions with matching filters |
| `/w/:w/transactions` | TX-LIST, ACCOUNT-LIST, CATEGORY-LIST | Search/filter/page → TX-LIST; add opens appropriate form; export → EXPORT-CREATE |
| `/w/:w/transactions/new` | ACCOUNT-LIST, CATEGORY-LIST | Income/expense → TX-CREATE; shared expense → HOUSE-SPLIT-PREVIEW then HOUSE-EXPENSE-CREATE |
| `/w/:w/transactions/:id` | TX-GET; history tab → TX-HISTORY | Edit → TX-UPDATE or HOUSE-EXPENSE-UPDATE; refund → REFUND-CREATE; void preview → TX-VOID-PREVIEW, explicit confirm → TX-VOID |
| `/w/:w/transfers/new` | ACCOUNT-LIST; explicitly chosen own destination area → its ACCOUNT-LIST | Same-area move/card repayment → TRANSFER-CREATE; edit → TRANSFER-UPDATE; own personal/freelance cross-area move → OWNED-TRANSFER-CREATE; detail/edit/void → OWNED-TRANSFER-GET / OWNED-TRANSFER-UPDATE / OWNED-TRANSFER-VOID |
| `/w/:w/accounts` | ACCOUNT-LIST | Create → ACCOUNT-CREATE; rename/archive → ACCOUNT-UPDATE using version |
| `/w/:w/accounts/:id` | ACCOUNT-GET, filtered TX-LIST | Reconcile preview → RECONCILE-PREVIEW; confirm → RECONCILE-CREATE; correct opening boundary/amount with reason → ACCOUNT-OPENING |
| `/w/:w/categories` | CATEGORY-LIST | Create → CATEGORY-CREATE; rename/archive → CATEGORY-UPDATE |
| `/w/:w/budgets` | BUDGET-LIST, CATEGORY-LIST | Month change → BUDGET-LIST; create/update/remove → BUDGET-CREATE / BUDGET-UPDATE / BUDGET-DELETE |
| `/w/:w/reports` | REPORT-SUMMARY; selected tab → REPORT-CATEGORIES / REPORT-TRENDS / FREELANCE-REPORT | Date/account/client changes → scoped refetch; table row → transaction drill-down; export → EXPORT-CREATE |
| `/w/:w/imports` | IMPORT-LIST, ACCOUNT-LIST | Choose file/account → IMPORT-CREATE; select past job → IMPORT-GET |
| `/w/:w/imports/:id` | IMPORT-GET; preview page → IMPORT-ROWS | Map → IMPORT-MAPPING; correct/skip/link → IMPORT-DECISIONS; confirm → IMPORT-COMMIT; cancel → IMPORT-CANCEL; undo preview/confirm → IMPORT-UNDO-PREVIEW / IMPORT-UNDO |
| `/w/:w/recurring` | RULE-LIST, OCCURRENCE-LIST | New → RULE-CREATE; edit → RULE-GET then RULE-UPDATE; pause/resume/stop → RULE-STATE |
| `/w/:w/recurring/:id` | RULE-GET, filtered OCCURRENCE-LIST | Record actual/link existing → OCCURRENCE-POST; skip → OCCURRENCE-SKIP; reset mistaken outcome with explanation → OCCURRENCE-RESET |
| `/w/:w/household` | HOUSE-BALANCES, MEMBER-LIST, SETTLEMENT-LIST | New shared expense → shared form; propose settlement → SETTLEMENT-CREATE; shared contribution → HOUSE-CONTRIBUTION; allowance → HOUSE-ALLOWANCE |
| `/w/:w/household/settlements/:id` | SETTLEMENT-GET | Other party confirm/dispute → SETTLEMENT-CONFIRM / SETTLEMENT-DISPUTE; proposer cancel → SETTLEMENT-CANCEL; reversal request/decision → SETTLEMENT-REVERSE / SETTLEMENT-REVERSE-DECIDE |
| Shared transaction's private funding panel | HOUSE-FUNDING-GET; user's private ACCOUNT-LIST / TX-LIST only after panel opens | Link existing/create movement → HOUSE-FUNDING-LINK; detach → HOUSE-FUNDING-UNLINK; shared screen receives no private link data |
| `/w/:w/members` | MEMBER-LIST; owner panel → INVITE-LIST; leave preview → MEMBER-STATEMENT | Invite/revoke → INVITE-CREATE / INVITE-REVOKE; remove/leave → MEMBER-REMOVE / MEMBER-LEAVE; transfer ownership → AUTH-REAUTH then OWNER-TRANSFER; dependent create/edit/archive → DEPENDENT-CREATE / DEPENDENT-UPDATE / DEPENDENT-ARCHIVE |
| `/invitations/accept` | AUTH-ME, INVITE-RESOLVE with fragment token after sign-in | Acknowledge sharing and accept → INVITE-ACCEPT; refresh WS-LIST |
| `/w/:w/history` | HISTORY-LIST | Filter/page → HISTORY-LIST; select authorized entity → its detail route |
| `/w/:w/clients` | CLIENT-LIST | Create/edit/archive → CLIENT-CREATE / CLIENT-UPDATE |
| `/w/:w/invoices` | INVOICE-LIST, CLIENT-LIST | Create tracker → INVOICE-CREATE; filters → INVOICE-LIST |
| `/w/:w/invoices/:id` | INVOICE-GET, client lookup | Edit → INVOICE-UPDATE; adjust → INVOICE-ADJUST; void → INVOICE-VOID; new/existing receipt → RECEIPT-CREATE; revise allocation → RECEIPT-ALLOCATE |
| Freelance transaction classification panel | TX-GET, CLIENT-LIST | Nature/business share/review label → BUSINESS-CLASSIFY; claim/equipment link → CLAIM-CREATE / EQUIPMENT-CREATE |
| `/w/:w/reimbursements` | CLAIM-LIST | Create claim → CLAIM-CREATE; amend/waive → CLAIM-UPDATE; allocate receipt → RECEIPT-CREATE / RECEIPT-ALLOCATE |
| `/w/:w/equipment` | EQUIPMENT-LIST | Link purchase → EQUIPMENT-CREATE; edit/disposal metadata → EQUIPMENT-UPDATE; proceeds use ordinary receipt workflow |
| `/w/:w/tax-plan/:year` | TAX-GET | Save estimate → TAX-SAVE; link/create tax payment → TAX-PAYMENT; remove mistaken worksheet link → TAX-PAYMENT-UNLINK; add/edit/remove planned date → TAX-PLAN-DATE / TAX-PLAN-UPDATE / TAX-PLAN-DELETE |
| `/notifications` | NOTICE-LIST | Mark read → NOTICE-READ; open linked record after current access check; preferences use PREF-GET / PREF-UPDATE |
| `/settings/profile` | PROFILE-GET | Display name/timezone → PROFILE-UPDATE; email change → AUTH-REAUTH then AUTH-EMAIL-START; confirmation fragment → AUTH-EMAIL-CONFIRM |
| `/settings/security` / `/settings/sessions` | AUTH-SESSIONS | Revoke session → AUTH-REVOKE; revoke others/change password → AUTH-REAUTH then AUTH-REVOKE-OTHERS / AUTH-PASSWORD |
| `/w/:w/settings` | WS-GET | Rename/timezone → WS-UPDATE; close → AUTH-REAUTH then WS-CLOSE after consequences acknowledged |
| `/settings/data` | WS-LIST, published retention guidance | Account export → AUTH-REAUTH then EXPORT-ACCOUNT; status → EXPORT-GET; download → EXPORT-DOWNLOAD; delete → AUTH-REAUTH then PRIVACY-DELETE (M18) |
| `/w/:w/exports` | WS-GET | Select kind and inclusive dates → EXPORT-CREATE; transaction/report screens also export their current filters |
| `/exports/:id` | EXPORT-GET | Visible queued/running page polls status; ready download → EXPORT-DOWNLOAD; terminal/denied state stops polling |
| `/help` / `/support` / `/privacy` / `/terms` / `/service` | Public content; SERVICE-INFO for status/limits | Submit issue → SUPPORT-CREATE; no sensitive attachment control |
| Global sign-out | None | AUTH-LOGOUT; always clear local private state; if server unavailable explain that server-side sign-out could not be confirmed |

Readonly household members see accounts/categories/budgets and shared reports, but their configuration buttons are absent. Server permission failures remain handled even when a control was visible before membership changed. A UI-hidden action is never an access control.

## 4. Save, edit, and conflict behavior

1. Load required options and the resource's version. Financial fields use text inputs with numeric input mode and explicit decimal validation; never `parseFloat` for calculations.
2. Validate locally and show an error summary plus focused field errors. Preserve entered values when the server returns validation failures.
3. Create one command UUID when the user confirms a new action. Disable duplicate submission while pending. Add If-Match for updates/transitions.
4. Submit the API mutation. Financial views do not optimistically alter balances; show a pending state until the authoritative result arrives.
5. On success, invalidate the relevant scoped tags, show a concise confirmation, and move focus to the result. Keep the server event ID for navigation.
6. On timeout/network failure, report “Save status is unknown” and provide a retry using the same command key. Do not invent a second key or claim failure before checking the authoritative resource/status.
7. On 412, fetch the latest resource and show what changed. Let the user review and reapply intended values with the new version. Never automatically replay a stale financial edit.
8. On 409 linked-record conflict, show the returned safe blockers and navigation to authorized related records. Corrections require an explanation and impact preview.

For session expiry, the financial form is cleared because private information must not remain on a signed-out screen. Tell the user that unsaved input was not saved. Do not promise offline draft recovery. Navigation away from an unsaved form asks whether to discard in-memory changes. Do not block navigation after a completed save.

CSRF failure may fetch a new token and retry once only when the server explicitly rejected the request before executing it. No generic automatic retry of mutations. GETs may retry at most twice with bounded jitter; 401/403/404/422 are not retried as transient failures. Global request timeout is 15 seconds for routine JSON calls; upload/download use a separate bounded timeout and visible progress/status. Long work returns 202 instead of extending ordinary request deadlines.

## 5. CSV import interaction

The import wizard has destination, upload, mapping, review, confirmation, and results steps. Selecting the area/account is explicit, and changing it requires a new import so already reviewed rows cannot silently move elsewhere.

- Validate extension, UTF-8 decoding, NUL content and the 5 MiB limit before upload. The server parses CSV quoting and enforces 2,000 rows, 50 columns and 2,000 characters per cell before accepting the upload; do not count newline characters as rows.
- Show raw column names/sample cells as text. Never render cells as HTML. Present date/sign/decimal interpretation with examples from the selected file.
- Fetch preview rows in pages of 100 or fewer. Show total counts and per-row errors. Invalid/duplicate/transfer candidates remain unresolved until corrected, linked, or explicitly skipped.
- Household costs require payer/share enrichment. For a joint-account statement, the selected account must pay the full row amount. Beneficiaries must be selected explicitly.
- Confirm exact import/skip/link counts. No financial record is created during upload/mapping/preview.
- During VALIDATING/COMMITTING, poll IMPORT-GET every two seconds while visible, backing off to five seconds after 30 seconds. Stop polling terminal states, hidden tabs, sign-out, or lost access. Refresh immediately on visibility return. Respect Retry-After.
- Show per-row outcomes on completion or partial completion. A failed row cannot be represented as imported. Reloading the page resumes from server job state.
- Undo starts with a paged current eligibility preview (50 entries by default, maximum 100). Each confirmation accepts up to 100 selected entries; subsequent pages remain available. Later edits or invoice/settlement links block automatic voiding. Skipped and linked pre-existing rows are never deleted by import undo.
- After the 24-hour raw/preview expiry, show retained counts and created event links; explain why raw cells are no longer available.

Download uses authenticated fetch, checks content type/status, then creates a temporary object URL and revokes it after browser download initiation. Never embed a permanent bearer URL in the DOM. If export expires or membership changed, show the reason and allow a fresh authorized request.

## 6. Household and freelance workflows

### Shared expense and settlement

The shared expense form has separate “Who paid?” and “Who benefited?” sections. Both totals must match. Equal/percentage shares display the final paise allocation before confirmation. A server preview is debounced after a valid complete input and on explicit Review; stale preview responses are ignored by request identity. Actual creation recomputes all values.

The preview lists exactly which title, notes, amounts, payers, beneficiaries, and changes household members will see. Private account linkage is a separate personal action after the shared event exists. When editing a settled expense, show the new member balances and append a correction instead of hiding the prior settlement.

Settlement suggestions show “record a payment,” not “pay now.” No payment processor is connected. A proposal stays pending until the other party confirms. The proposer cannot click their own Confirm action, and an owner cannot substitute consent. Disputes do not reduce debt. A confirmed reversal also requires the other party's decision.

### Invoice receipts and tax planning

Invoice details show original/effective invoice amount, cash allocated, recorded withholding, and remaining amount as separate fields. The receipt dialog starts with “New receipt” or “Link recorded receipt.” Selecting an existing transaction uses that same event; it must not call TX-CREATE followed by another cash-creating receipt call.

Users can split one receipt across invoices and reimbursement claims. The screen shows the unallocated remainder. A withholding-only settlement has no bank-account input and creates no cash. Allocations exceeding cash or invoice balance are blocked by both UI and server. Tax screens identify April–March dates and display user-entered liability, recorded withholding, actual payments, and planned payments separately. No UI element presents a computed statutory liability or automatically claims deductible status.

## 7. Cache invalidation and freshness

RTK Query tags include workspace and resource IDs. User-level tags include authenticated UUID, not a mutable username. A route change cancels irrelevant reads where possible. Use `refetchOnFocus` and reconnect for visible queries with a 30-second freshness threshold; this is not live collaboration. Financial saves always invalidate affected queries immediately.

| Mutation family | Required invalidation/refetch |
| --- | --- |
| Basic events, refunds, transfers, reconciliation | Transactions/detail/history, affected accounts, budgets, reports, overview |
| Shared expenses/contributions/allowances/settlements | Above plus household balances, settlements, shared history, affected own consumption view |
| Private funding link/unlink | Both authorized workspaces' own transactions/accounts/reports; never populate another member's private cache |
| Receipt allocation, invoice adjustment, classifications | Invoice/receipt/claim/equipment as applicable, freelance report, tax year, transaction detail, overview |
| Recurring rule/occurrence | Rules, occurrences, due items; actual posting also invalidates financial tags |
| Import commit/undo | Import status then financial tags on newly completed rows and terminal result; throttle refetch bursts |
| Category/account rename/archive | Options, corresponding lists/details, affected labels and reports |
| Member/owner/dependent changes | Workspace list/details, member list, balances/history; remove revoked workspace cache immediately |
| Preferences/profile | Corresponding resource, date/format views as needed; no forced recomputation of historical transaction dates |
| Logout, session expiry, account deletion | Reset every private API cache, all private UI state, token memory, and blobs across tabs |

Data reappearing after back navigation must pass the route's current authorization check. Background membership changes become visible on refocus/request; server access ends immediately. Already viewed or downloaded information cannot be remotely recalled.

## 8. Rendering, performance, and accessibility

Lazy-load each feature route and chart implementation. The dashboard initially renders summary text/table without waiting for charts. Keep the import parser/preview, invoice screens, and charts outside the authentication/onboarding critical bundle. Use stable pagination, bounded chart points, and server aggregates; never send 10,000 transactions merely to compute a chart in React.

Release budgets: first-route JS at most 250 KiB gzip, first-route CSS at most 50 KiB gzip, any lazy JS chunk at most 200 KiB gzip, and initial transferred page resources at most 500 KiB excluding intentionally loaded user exports. These are project thresholds, not tool defaults or measured current results. CI computes actual compressed production assets; a Vite chunk warning alone is insufficient. Budget exceptions require a documented tradeoff and updated performance evidence, not simply increasing warning limits.

Target p95 routine complete-page/read/save experience at most three seconds under the agreed workload/network. Also measure LCP ≤2.5 seconds, INP ≤200 ms, CLS ≤0.1 at the 75th percentile where sufficient field samples exist. Until enough public samples exist, report laboratory conditions and results as laboratory evidence. Track per-route regression from the approved baseline.

Every input has a programmatic label; errors associate with inputs; dialogs trap and restore focus; actions work by keyboard and touch; charts have equivalent tables; focus/contrast meets WCAG 2.2 AA; status changes use restrained live regions. Do not rely only on red/green or a toast for financial errors. Announce loading and results without moving focus unexpectedly. Use skeletons only where helpful, useful empty states, explicit offline/service-unavailable states, and a responsive navigation menu whose controls actually work.

## 9. Frontend verification obligations

Use Vitest/Testing Library for user behavior and formatting, MSW for contract-shaped failures, and Playwright against the integrated backend for critical flows. Cover session expiry during edits, two tabs, stale versions, unknown save outcome, duplicate import retries, revoked household membership, chart/table totals, mobile navigation, keyboard completion, and CSV download formula protection. See the [verification chapter](08-verification-and-migration.md) for release evidence and requirement mapping.

## M10 implemented routes

The lazy recurring list/detail routes and expected-date actions are implemented. See the [recurring handoff](recurring.md) for actual-versus-expected behavior, frozen command retries, explicit stale reload, current-area caches and incomplete report warnings.

## M11 implemented routes

The lazy household hub at `/w/:workspaceId/household` shows member balances and shared purchase/contribution/allowance forms. `/w/:workspaceId/household/events/:id` shows shared allocations, authorized corrections/refunds/voids and only the requester's private funding. Purchase preview is required before UI confirmation. Unknown writes retain their exact request and freeze affected source/form switching; stale corrections retain drafts until explicit reload. Transaction history renders shared allocations and participant-filtered records. Recurring plans accept HOUSEHOLD templates and preview actual splits before posting. See [household handoff](household.md) for API triggers, privacy and invalidation.

## M12 implemented routes

Under `/w/:workspaceId`, use `/household/settlements` to propose or find a payment and `/household/settlements/:id` for a decision or the party's own funding. `/history` pages shared changes. `/departure` reads the member's statement, offers a JSON download and checks exit eligibility. Owner removal requests recent password confirmation. Successful voluntary departure clears the selected area and its cached queries. See the [settlement guide](settlements.md).
