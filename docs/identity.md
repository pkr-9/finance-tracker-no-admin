# Identity and account-security handoff (M04)

Status: implementation and local verification complete on 3 November 2026; IN_REVIEW pending hosted CI acceptance. See [M04 verification](m04-verification.md) for executed results and limitations.

This module owns AUTH-* and PROFILE-* in the [API catalog](03-api-contract.md). It consumes the [platform](platform.md) and [frontend](frontend.md) foundations. Financial APIs remain unavailable until their UUID/workspace authorization modules arrive.

## Server boundaries

The new `modules/identity` package owns `identity_users`, policy acceptance, token digests, session metadata, login throttles and encrypted pending email. The original `users` table and financial fixtures are retained for M20 conversion; creating an identity account does not adopt legacy financial records. M20 must explicitly preserve legacy UUIDs and review collisions. Bare BCrypt and `{bcrypt}` hashes can be checked and upgraded to `{argon2}` after successful authentication. Unknown hashes fail closed; BCrypt inputs above its 72-byte limit are rejected instead of silently truncated.

Spring Session JDBC owns opaque cookies and its two framework tables; Flyway V4 creates them. Production cookies use `__Host-PFT_SESSION`, Secure, HttpOnly, Path=/, SameSite=Lax and no Domain. Local HTTP uses `PFT_LOCAL_SESSION`. Production defaults to closed registration. The [operator switch](ubuntu-vps-deployment.md#enable-or-disable-user-registration) enables new accounts up to the 100-account limit. Changing registration or restarting the API preserves valid sessions, pending verification and reset links, and invitations. The [restore procedure](ubuntu-vps-deployment.md#restarts-and-restores) invalidates historical access before the restored database serves requests. Keep public access restricted pending launch qualification and published policies.

The security chain denies legacy `/api/*` routes. The old auth/JWT implementation and immediate profile-delete endpoint are removed. Legacy financial services remain only for characterization and future conversion. OpenAPI exposes implemented `/api/v1` operations; archived behavior is not advertised as an available API.

`ActorContext` is the downstream authorization port. In a business transaction, call `requireUser()`, `requireVerified()` or `requireRecent()` as appropriate. These recheck current identity status, security version, metadata and expiry, locking identity before session metadata. Workspace policy must then authorize the requested workspace; an actor UUID alone is not workspace authorization. Use this same order for future sensitive commands and reauthorize idempotency replays.

Session listing exposes a separate public UUID, never a cookie/session secret. Login replaces pre-auth state, caps each identity at 20 sessions and evicts the oldest excess sessions. Thirty-minute user idle and seven-day absolute expiry are enforced independently of Spring Session’s access timestamp. `X-User-Activity: 1` can advance the server-owned activity timestamp only after validating the previous deadline; updates are coalesced to 30 seconds. Job polling and passive session checks omit that header. Device labels use a small browser-family allowlist, not raw user-agent strings.

Password confirmation grants five minutes on the current session. Password changes, resets and confirmed email changes revoke all sessions. Email verification also revokes existing sessions to require a fresh authenticated security context. Revocation is authoritative in metadata even if an in-flight request attempts to save old framework session state.

## Email and token lifecycle

Tokens contain 32 random bytes, encoded as 43 base64url characters. The token table stores SHA-256 digests, purpose, actor UUID, deadline and consumption state. Verification/new-email links last 24 hours; reset links last 30 minutes. Reissue invalidates earlier tokens of the same purpose. Consumption locks identity then token and checks deadline/consumption before applying changes. Credential changes invalidate outstanding token links.

Links use frontend fragments, with explicit POST confirmation. GET never consumes a token. Proposed email addresses replace current addresses only after verification and an atomic uniqueness check; the old address receives a notice after a successful change.

Identity transactions enqueue `IDENTITY_MAIL` through the M02 durable job store. The pending mail envelope is AES-256-GCM encrypted with the platform key ring and bound to its delivery UUID. This is the only durable representation containing a recoverable token; token rows contain digests only. Envelopes are cleared on successful delivery, reissue or expiry. Delivery uses the stable UUID as the provider idempotency key. Provider I/O occurs outside business transactions; fenced lease checks and checkpoints use short transactions. SMTP cannot guarantee exactly-once delivery after an uncertain timeout; duplicate delivery of the same link does not make it reusable.

Generic acknowledgments do not promise delivery. Unknown recovery addresses create no job. Recovery/resend/email-change share address/IP quotas and a one-email-per-address-per-minute ceiling. Login and reauthentication share an actor failure budget so switching between email and username cannot evade it. Rate counters use keyed digests; caller-supplied forwarding headers do not establish source identity. On the VPS only Caddy’s fixed edge address is trusted. Keep DNS records direct and follow the [network setup](ubuntu-vps-deployment.md#4-add-frontend-delivery-in-the-new-copy).

## Browser integration

The active app uses cookie credentials and in-memory CSRF only. The CSRF endpoint returns `{token, headerName:"X-CSRF-TOKEN"}`. Every unsafe identity request sends that header and the exact browser Origin; login and recovery are included. Authentication changes clear the cached CSRF token before another write. Identity actions and idempotent session revocation are explicit unkeyed requests; profile PATCH requires its ETag.

The identity slice holds only the current session view. RTK Query profile/session-list keys include actor UUIDs. `sessionEstablished()` is for passive bootstrap; `sessionEstablished(true)` is for explicit sign-in/actor replacement. M05's very first bootstrap uses `sessionEstablished(false,true)` to preserve the public fragment-link component while no previous private view exists; later transitions cannot use that exemption. Routine session refresh updates the identity view without resetting all forms. `sessionCleared` clears identity, aborts requests, discards cache/CSRF and unmounts private forms. Foreign-tab notifications trigger a passive recheck without rebroadcast. Expected bad-login 401 responses display inline errors rather than resetting the login form. M05 adds the separate [workspace-switch lifecycle](workspaces.md#frontend-and-next-consumers).

Routes: `/sign-in`, `/register`, `/recover-password`, `/resend-verification`, `/reset-password`, `/verify-email`, `/confirm-email`, `/account`, `/terms`, `/privacy`. Recovery secrets are read into component memory and removed from history; submission requires an explicit button. No token is written to persistent storage. Password fields are cleared after submission, and completed credential mutation handles are reset.

`ProtectedPage` waits for identity resolution, redirects anonymous users to sign-in and optionally requires verified email. Account controls remain usable before verification. The shell contains actual sign-out and a session-expiry check. Only trusted pointer/keyboard events can supply the short-lived browser activity signal; passive bootstrap/polling cannot extend idle expiry.

Registration compares the displayed policy version with both API versions and submits that displayed version. The operator details default to a restricted trial. Complete the [production checklist](ubuntu-vps-deployment.md#12-before-anyone-uses-real-data) before opening the site. See [account deletion](privacy-retention.md).

## Verification and next-module use

The [M04 evidence record](m04-verification.md) reports 94 backend tests, 64 frontend unit/component tests, one packaging test, 28 browser tests and a passing real packaged API/browser/Mailpit smoke. Identity integration tests use real HTTP cookies, isolated PostgreSQL and Mailpit, and synthetic accounts. Frontend browser tests use explicit API fixtures; these complement, rather than replace, real server tests.

M05 should start from `ActorContext`, the session lifecycle above, generated OpenAPI DTOs, and actor-scoped query tags. M05 must enforce workspace membership on every resource and use `requireRecent()` for ownership transfer.

Password hashing is limited to two concurrent operations per API instance (about 38 MiB of Argon2 working memory at the current settings). Excess work fails fast with `AUTHENTICATION_BUSY` and Retry-After, instead of queuing unbounded expensive work. This supplements identifier/IP rate limits. Benchmark the deployment host before increasing hash cost or this concurrency limit.

## Repeating the real local smoke test

Use only synthetic data. Start the pinned services with `infra/init-local.ps1` and `docker compose -f infra/compose.dev.yml up -d --wait`. Create the separate PostgreSQL database `finance_m04_smoke` using the local `finance_local` role. Start the packaged backend with profile `local` and explicitly override `spring.datasource.url` to `jdbc:postgresql://127.0.0.1:54329/finance_m04_smoke`; do not point this script at a real user database.

Serve the compiled frontend on `http://localhost:5173` with its local runtime config pointing to `http://localhost:8080/api/v1`. From the frontend directory, set `PFT_LOCAL_IDENTITY_SMOKE=1` and run `node scripts/identity-live-smoke.mjs`. It creates one synthetic adult, verifies local Mailpit delivery, edits a profile, changes credentials, checks another tab, and recovers access. Results go to `.artifacts/m04-live-smoke.json` and a synthetic account screenshot. The script prints neither passwords nor email-link secrets. Stop the test servers and Compose services afterward; preserve existing volumes.
