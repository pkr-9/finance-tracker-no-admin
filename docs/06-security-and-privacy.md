# 6. Security and privacy

Status: Required target controls and verification plan, not a certification that the current application is secure. All controls apply to manual entry, imports, reports, exports, reminders, jobs, and support access.

## 1. Assets, boundaries, and threats

Protect credentials, sessions, personal financial records, household membership/splits, client/invoice information, import/export files, backups, and operational secrets. The browser is untrusted. The internet-facing API is a separate trust boundary from the database and private storage. Every household is an access boundary; a personal/freelance area remains private even when its owner joins a household.

| Threat | Required mitigation | Verification |
| --- | --- | --- |
| Another user guesses an event/workspace/export ID | Actor-scoped queries, resource ownership, 404 masking, execution/download rechecks | Cross-user and revoked-member tests for every endpoint family |
| Malicious household member probes personal funding | Separate shared/private DTOs, private bridge authorization, no hidden-field serialization | Compare household responses/exports/notices for multiple members |
| Stolen browser storage or script injection | No browser token storage, HttpOnly session cookie, CSP, text rendering, dependency controls | XSS payload tests, storage inspection, headers scan |
| Cross-site requests act with a user's cookie | Synchronizer CSRF token, exact credentialed CORS, Origin checks, SameSite cookie | Cross-origin form/fetch and login-CSRF tests |
| Credential guessing/recovery abuse | Slow password hash, layered rate limits, generic recovery responses, one-use tokens | Enumeration/timing/rate tests and token replay tests |
| Replayed/concurrent financial commands | Idempotency receipts, constraints, versions, locking, immutable corrections | Crash/replay/concurrency tests with real PostgreSQL |
| Malicious or oversized CSV | Streaming bounded parsing, schema checks, no formula execution, private temporary storage | Malformed/multiline/encoding/size/column fuzz cases |
| Export used to steal data or execute formulas | Fresh authorization, no public URL, protected text-cell encoding, expiry | Membership changes during export and spreadsheet formula tests |
| Host/database/backup exposure | Network isolation, encrypted volumes/objects/backups, least privilege, key separation | Port scan, restore drill, permissions/key-access review |
| Sensitive logs or telemetry | Allowlisted structured fields, redaction, short retention, no request bodies | Automated log assertions using seeded secrets |
| Resource exhaustion/cost abuse | Caps, bounded jobs, query limits, provider budgets, registration gate | Load/abuse tests and quota alerts |

Server sessions do not eliminate XSS: a script running in the application origin could still act as the user. CSP, safe rendering, dependency review, and avoiding third-party scripts remain necessary. The operator can technically access server-side plaintext while services are running; this system does not claim end-to-end encryption or zero operator access.

## 2. Authentication and password lifecycle

Use Spring Security with Spring Session JDBC. Principal identity is immutable user UUID, never username/email. Require email verification before accessing financial features. Unverified sessions can access verification, profile/security, and sign-out only. Registration checks the 100-user launch gate atomically and avoids leaking whether an address already exists through its public acknowledgment.

New passwords accept 15–128 Unicode characters, allow spaces/password-manager paste, and have no arbitrary composition rules. Reject a maintained local common/compromised-password list without sending the password to an external service. Never truncate or log passwords. Argon2id starts at memory 19 MiB, two iterations, one degree of parallelism, with a unique salt per password; benchmark the selected host and increase cost when feasible without enabling login resource exhaustion. These minimums follow [OWASP password-storage guidance](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html). Existing BCrypt hashes can be verified through a delegating encoder and upgraded on successful login; do not force plaintext recovery or silently treat unknown hashes as valid.

Password changes, password resets, and confirmed email changes revoke **all** sessions, including the current one. Sign in again after the change. Password reauthentication grants a five-minute sensitive-action window attached to the current session, not a transferable bearer token. Require it for credential changes, revoking all other sessions, ownership transfer, workspace closure, account archive export, and account deletion. Recheck it at the command boundary.

User-facing MFA and social login are deferred by the product baseline. Operator accounts for source hosting, DNS, email, cloud infrastructure, storage, and monitoring require MFA and saved recovery codes before production. Separate personal developer credentials from narrowly scoped CI/deployment credentials.

### Verification, recovery, and invitation tokens

Generate at least 32 cryptographically random bytes. Store only a digest plus purpose, subject, expiry, and consumption state. Verification/email-change links expire after 24 hours, password-reset links after 30 minutes, and household invitations after seven days. Reissuing a token invalidates earlier unused tokens for that user/purpose. Token consumption uses a conditional update/lock so parallel submissions cannot both succeed.

Links carry the secret in a URL fragment to the frontend. The frontend removes it from browser history and POSTs it in a protected request body. GET requests never reset credentials, verify an address, or accept an invitation. Recovery and resend responses are generic with similar timing; unknown users do not create email jobs. Reset/verification failures share safe invalid/expired messages without revealing account existence.

A proposed email change does not replace the old email until the new address is verified and uniqueness is checked atomically. Notify the old address after a successful change without exposing the new password or token. Username is immutable in release one. Reused email addresses cannot inherit old UUID-owned financial records.

## 3. Browser session, CSRF, and CORS contract

Production frontend and API use different origins under the same owned HTTPS site: `https://app.example.com` and `https://api.example.com`. Hosting providers remain independent. This deliberate same-site arrangement avoids relying on third-party cookies across unrelated provider domains.

| Setting | Required value/behavior |
| --- | --- |
| Cookie | `__Host-PFT_SESSION`; `Secure`; `HttpOnly`; `Path=/`; `SameSite=Lax`; no Domain attribute |
| Session secret | High-entropy opaque session ID; framework-managed; never returned in JSON or logs |
| Idle expiry | 30 minutes since user activity |
| Absolute expiry | Seven days since authentication; cannot be extended by repeated requests |
| Sensitive-action freshness | Five minutes after successful password reauthentication |
| Rotation | Rotate session ID on authentication/privilege transition; invalidate pre-auth session identity |
| Storage | Spring Session JDBC with indexed user UUID and separately stored absolute expiry/reauth metadata |
| Logout/revocation | Delete/invalidate server session immediately; expire matching browser cookie on current-session logout |
| Browser access | `credentials: include` on API requests; no Authorization bearer tokens in release one |
| CSRF | Session-bound token from GET `/auth/csrf`, held in JS memory, sent as `X-CSRF-TOKEN` on every unsafe API request |
| CORS origins | Exact configured frontend origin; never `*`, arbitrary reflection, wildcard subdomains, or production preview URLs |
| CORS methods/headers | Explicit GET/POST/PUT/PATCH/DELETE/OPTIONS; allow required content, CSRF, idempotency, If-Match/If-None-Match, request-ID headers |
| CORS exposed headers | ETag, Location, Retry-After, X-Request-ID, Content-Disposition |
| Local development | Frontend `http://localhost:5173` calls API `http://localhost:8080` with exact credentialed CORS; both use the same host for cookies; distinct non-Secure local cookie name; local profile cannot start as production |

Reject a missing/untrusted Origin on browser-facing unsafe routes; trusted command-line diagnostics must obtain the same session/CSRF context and declare the configured origin, not bypass checks. CORS preflight must run before authentication and must not redirect to login. Read-only public service information does not expose session or deployment secrets.

Use the Spring Security SPA CSRF integration deliberately: deferred tokens must be materialized for the CSRF endpoint, and token rotation on authentication/logout must be followed by a fresh fetch. Do not disable CSRF because a frontend is “stateless”; this design uses cookies. Consult the official [CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html) and [CORS](https://docs.spring.io/spring-security/reference/servlet/integrations/cors.html) integration guidance when implementing.

Background polling should not keep an unattended browser authenticated indefinitely. Track meaningful user activity separately from job polling and enforce the 30-minute idle boundary in session metadata; server-issued session refresh alone cannot reset it. The frontend reports activity only alongside genuine user-triggered requests, and the server bounds/validates that signal. Absolute expiry is always enforced independently.

## 4. Authorization and least privilege

All resource reads/writes include a workspace predicate and current actor policy. Do not load an arbitrary record and rely on a later UI check. Composite foreign keys enforce same-workspace references for accounts, categories, invoices, participants, and allocations. Explicit private/shared bridges are the only cross-workspace exception and authorize both sides inside the transaction.

Household owners manage shared accounts, categories, budgets, invitations, and settings. Members can see shared records, create shared expenses, and correct their own shared entries. Owners may correct shared entries with an audit reason and notice. Settlement confirmation belongs to the other party only. Owner status grants no access to another member's personal/freelance workspace, private account IDs, funding bridges, or private notification content.

Background jobs execute with an original actor/resource context, recheck current authorization, and stop if access has ended. Notifications containing revoked workspace references are hidden on read and suppressed before delivery. Exports are authorized at request, execution, and download. Idempotency replays also reauthorize; they cannot return a cached private response after revocation.

Use distinct PostgreSQL roles: schema migrator, runtime application, backup reader, and restricted monitoring. Runtime cannot create/drop schema or grant roles. No database, SSH, management endpoint, or object bucket is publicly readable. The initial database uses application-enforced workspace access plus constraints and comprehensive tests; it does **not** claim PostgreSQL row-level security is already implemented. A future RLS layer requires a separate pooled-connection context design and tests.

There is no product administrator screen for browsing all users' finances. Operational support starts with request IDs, job states, and sanitized metrics. Exceptional production data access requires a recorded purpose, minimal scope, time-bounded credentials, and an audit event; never use real financial data in demos, screenshots, AI prompts, tests, or public bug reports.

## 5. Data protection and deployment hardening

- Use TLS for browser/API, email/storage connections, and PostgreSQL connections. PostgreSQL clients use certificate verification (`sslmode=verify-full`) with an internal DNS name matching the certificate, even on the private container network.
- Keep database files and backup staging on an encrypted data volume (LUKS2 or a verified equivalent). The volume must be unlocked with a key kept outside the volume/host backup. Manual unlock after reboot is acceptable at this scale and must be included in the recovery drill. Do not claim provider disk encryption protects against a compromised running server.
- Encrypt backups with restic before sending them to a separate provider/account boundary. Use TLS transport and separate write/read/prune credentials where supported. Store the recovery key in the operator's password manager with an offline recovery copy; never in Git or the backup archive itself.
- Encrypt temporary CSV/export objects before upload using authenticated encryption (AES-256-GCM through a reviewed library), unique nonce per object, and versioned keys supplied outside the object store. Disable public access and apply lifecycle deletion as a second control in addition to application cleanup. Upload/download streams must not create plaintext temp files on an unencrypted root filesystem.
- Verify an object's authentication tag before releasing decrypted content to a parser or download response. Large downloads may decrypt into a restricted file on the encrypted staging volume, verify, then stream and remove it. Do not stream unauthenticated plaintext to a user while waiting for a final GCM tag. Bind object type/owner/key version as authenticated metadata.
- Mount runtime secrets as restricted files. Docker Compose secret files are a delivery mechanism, not an encrypted secret manager; their source files need host permissions and exclusion from source control/backups. CI secrets use the platform secret store and environment protections.
- Bind PostgreSQL and application ports only to private networks. Expose Caddy on 80/443; restrict SSH to the operator's allowed address/VPN with key authentication, no password/root login. Restrict management port access to the monitoring network.
- Run application containers as a non-root user, read-only root filesystem where compatible, bounded temporary storage, dropped Linux capabilities, `no-new-privileges`, memory/CPU limits, and no Docker socket mount. Pin release images by digest; scan dependencies and images.
- Trust forwarded headers only from the configured reverse proxy. Caddy must overwrite, not blindly append/trust, client-supplied forwarding identity. Rate-limit IP extraction cannot use an arbitrary `X-Forwarded-For` sent by the client.
- Disable SQL parameter/body logging, production stack traces, exposed environment/configuration endpoints, directory listings, and interactive production API explorers. Keep source maps private as build artifacts.

Frontend response headers include a tested CSP: scripts from self only, no `unsafe-eval`, API connection to the exact backend, fonts/assets self, `object-src 'none'`, `base-uri 'none'`, `frame-ancestors 'none'`, and `form-action 'self'`. Avoid inline scripts. If the chart/UI library requires inline style attributes, permit them narrowly for styles and document that exception; it does not justify inline scripts. Add `X-Content-Type-Options: nosniff`, restrictive Permissions-Policy, and `Referrer-Policy: no-referrer`. Enable HSTS after HTTPS works across the intended subdomains; do not preload blindly before verifying all domain services.

## 6. Abuse controls and resource ceilings

These are initial limits to implement/test, not measured production tuning. Enforce atomically in PostgreSQL or at a trusted proxy with equivalent durable policy. Store short-lived keyed digests of IP/email identifiers instead of raw values where possible. Return 429 with Retry-After and avoid permanent account lockout that attackers could trigger.

| Action | Initial limit |
| --- | --- |
| Login / reauthentication | Five failed attempts per identifier per 15 minutes; 30 attempts per trusted source IP per 15 minutes; exponential short delays; success resets identifier failure state |
| Registration | Five attempts/IP/hour; 100 concurrent registered launch accounts; controlled registration pause available |
| Recovery / verification resend / email change | Three requests/address/hour and 20/IP/hour; at most one delivered token email/address/minute |
| Token verification | Ten attempts/IP/15 minutes plus token one-use/expiry checks |
| Ordinary API reads | 120/minute/user, with a small burst allowance; bounded pagination and query duration |
| Ordinary writes | 30/minute/user; bulk import worker uses its own bounded command path |
| JSON bodies | 512 KiB maximum outside bounded multipart upload; nested depth and collection lengths bounded per schema |
| CSV uploads | Five/hour/user; one upload/validation active per user, one committing import/workspace; 5 MiB/2,000 rows maximum |
| Exports | Five/day/user, one pending/running/user; maximum one heavy job executing per API instance |
| Invitations | 20/day/household within membership cap; seven-day token expiry |
| Support | Five submissions/IP/hour; message maximum 2,000 characters; no attachments |
| Optional email | One digest/user/day; app-wide quota below provider limits, reserving capacity for essential mail |

At the initial email provider's free quota, configure a lower optional-mail cap (for example 50/day) and reserve the remainder for essential mail. The exact account quota is checked before launch and monitored; [Resend's published pricing](https://resend.com/pricing) currently lists a 100/day free transactional limit. App-wide sends, including retries and verification, count against the provider limit. Recovery request acceptance must not falsely promise email delivery when the provider is unavailable; show generic delivery guidance and alert the operator.

No permanent blacklist or spending increase is triggered automatically. Suspicious bursts can temporarily suspend new registrations/imports while preserving legitimate existing access, data export, and recovery as far as capacity permits. Document and audit operator interventions.

## 7. Retention, deletion, and restoration

The executable M18 contracts, table inventory and recovery procedure are in [privacy and retention](privacy-retention.md). External backup/collector expiry and alert delivery require M19 evidence.

| Data | Retention and deletion behavior |
| --- | --- |
| Active private financial records | Retained while account/area is active; private purge completed within 30 days after account deletion request |
| Login/session access after deletion | Revoked immediately; stop queued user jobs and optional notifications |
| Shared household records | Keep amounts/history needed by remaining members, remove personal identity/private links, use a non-identifying former-member label |
| Inactive households | After 24 months without member activity, send 30 days' notice; close then purge within 30 more days; background polling/jobs do not count as member activity |
| User-requested workspace closure | Freeze writes; give members 30 days of authorized read/export access; purge within the following 30 days; disclose exact dates |
| Raw uploads and normalized preview rows | Delete within 24 hours of upload, including failed/cancelled jobs; durable result receipts contain no raw financial description |
| Generated exports | Delete within 24 hours of creation; download checks expiry even if storage deletion is delayed |
| Financial revision/audit history | Same lifetime as parent financial data; never retained indefinitely in a separate analytics system |
| Security/application logs | At most 30 days, with tighter size rotation; no raw financial data or secrets |
| Metrics | Aggregate, non-identifying operational metrics up to 90 days within provider limits; no user/workspace labels |
| Email delivery metadata | Minimal status/provider ID retained at most 30 days; delete token material on expiry/consumption |
| In-app notices | At most 90 days, or earlier when parent/user data is purged; current access always rechecked |
| Expired security tokens and rate counters | Remove within 24 hours after their effective expiry; digests are not kept indefinitely |
| Pending unverified accounts | No financial access; remove after seven days without verification, freeing the launch slot; disclose during registration |
| Support requests | Delete personal content 30 days after closure, 90 days after submission, or at private account purge, whichever is earliest; preserve only anonymized issue statistics |
| Command response cache | Maximum 24 hours; minimal financial command receipts remain only with their referenced retained records |
| Backups | Every snapshot expires within 35 days of creation; pruning/expiry is monitored and verified, not assumed |
| Deletion suppression manifest | Encrypted UUID-only tombstones outside database backups, retained at most 42 days after completed purge to cover the 35-day restore window plus operational margin |

Account deletion is a clearly disclosed action. The user can first request an export. An owner with remaining active household adults must transfer ownership to an existing adult before deletion; this never grants the successor access to private finances. A sole remaining adult can close the household as part of deletion, with shared records purged under the closure/deletion schedule; no settlement with a nonexistent account is required. Ordinary leave/removal balance restrictions do not block privacy deletion. Shared records retain only the non-identifying amounts/roles required by remaining members, not emails, usernames, private account IDs, or private bridges.

Free-text titles/notes can contain identifying information. Shared deletion processing must remove the deleted user's profile/contact references and review/redact explicit identifying free text supplied by that user where necessary; a pseudonymous actor ID alone is not a guarantee of anonymization. Preserve financial meaning in a safe summary where possible. Explain that other members' downloaded exports and information already seen cannot be recalled. The product does not promise that arbitrary narrative text is automatically anonymous.

Write the user's deletion tombstone to the separate durable manifest before reporting purge completion; verify the write, then complete the database purge/status transaction. Retry idempotently if either system fails. The manifest records requested and completed states so a crash between these steps cannot permit restoration of deleted access. Expiry is based on completed purge, not the earlier request date.

Before a database restore is opened to users, apply the separate deletion suppression manifest, re-purge matching private records, reapply shared pseudonymization, delete expired temporary data, and revoke all restored sessions/tokens. Do not resurrect access tokens, erased accounts, cancelled invitations, or stale email jobs from a backup. Reconcile pending financial jobs using durable receipts before resuming them. If the deletion manifest cannot be recovered, keep the restored service closed until deletion state is reconstructed from an independent audited record.

Daily backups plus 35-day expiry define the maximum backup retention, not immediate erasure from an already encrypted snapshot. Publish this distinction. Account deletion confirmation messages must distinguish request acceptance from completed active-data purge.

## 8. Security response and verification

Suspected unauthorized access, wrong financial effects, leaked secrets, or backup compromise is a release-blocking/high-priority incident. The operator disables the affected surface, preserves sanitized evidence, revokes exposed credentials/sessions, assesses affected records, repairs the cause, and verifies restoration. Use the operations runbook for availability response and record user communications without unsupported claims. Applicable privacy/legal notice duties must be reviewed for the actual launch entity and processing locations before publishing terms; this design does not assert legal certification.

Before launch, verify cookie flags, CSRF/login CSRF, CORS/preflight, identifier enumeration, password/token limits, all role/resource boundaries, formula/XSS payloads, dependency findings, external ports, secrets, encrypted backup restore, and deletion-after-restore. Scan with OWASP ZAP against an isolated synthetic environment and manually test business authorization. A clean scanner result cannot replace household/private-data or concurrency tests.

Security changes require regression evidence. Critical exploitable findings, any cross-user disclosure, wrong financial totals, and unbounded deletion/backup retention block launch. Maintain a dated security checklist with evidence and remediation owner in the implementation repository, never a statement that controls are complete solely because this chapter exists.
