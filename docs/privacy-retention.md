# Privacy, deletion and retention

M18 implementation contract, 4 December 2026. Read [module status](module-status.md) and [verification evidence](m18-verification.md) for acceptance status. The requirements remain in [security and privacy](06-security-and-privacy.md#7-retention-deletion-and-restoration). Off-host backup expiry, recovery timing, collector retention and alert delivery are M19 acceptance work; this guide does not claim those deployments have occurred.

## User workflows and API

| Operation | Access and behavior |
| --- | --- |
| `GET /api/v1/account-deletion-preview` | Verified signed-in adult; lists accessible areas and ownership/sole-adult blockers. Preview does not reserve or delete anything. |
| `POST /api/v1/account-deletion-requests` | Verified adult, recent password authentication, Origin, CSRF and idempotency key. Requires shared-data, backup and applicable sole-adult-closure acknowledgments. Returns 202 with request ID and purge deadline. |
| `POST /api/v1/account-deletion-status` | Public receipt lookup with Origin/CSRF, ten requests per IP per minute. Body contains the 43-character base64url receipt secret. Returns only request state/dates; no identity or financial data. Unknown and expired receipts both return 404. |
| `POST /api/v1/workspaces/{w}/closure` | Current owner, recent password authentication, Origin/CSRF, idempotency key, retention acknowledgment and a reason. Returns the original read and purge deadlines on retry. |

The settings privacy page offers an account archive before deletion. A household owner with another active adult must transfer ownership first. Debt does not prevent account deletion or create a fabricated settlement. A sole remaining adult explicitly acknowledges household closure; its records are purged with that adult's private areas.

The browser generates a cryptographically random receipt before submission, requires the user to save it, and retains the original command/receipt for an uncertain response. The database stores only SHA-256 of this high-entropy secret. Successful acceptance clears the application session and navigates to the public receipt screen. A receipt in the URL fragment is removed from the address bar when read; it is never put in a query string or browser storage. A user can paste the saved secret to check later. Possession grants only status access. A lost receipt cannot be recovered through a deleted account.

Acceptance immediately marks the identity `DELETING`, increments its security version, revokes sessions and token use, suppresses delivery and removes queued private work. New file writes require an active identity. Private areas become closed; remaining household records stay available to authorized adults. The normal purge queue waits five minutes to drain bounded in-flight work, then removes batches. Public status remains `REQUESTED` throughout failures and partial erasure. Only verified manifest completion followed by database completion produces `COMPLETED`.

User-requested closure freezes ordinary writes immediately, provides 30 days of authorized read/export access, then purges within another 30 days. Household closure requires resolved balances, settlement decisions and invitations; personal/freelance closure requires detaching active household funding. Ownership transfer remains available during the read window. Access checks enforce the deadline even if a maintenance cycle is delayed.

An active household with no foreground member activity for 24 UTC calendar months enters a notice phase. Each currently active adult must have a notice accepted by the mail provider before the full 30-day notice clock starts. Failed delivery attempts retry daily. Acceptance is not proof of inbox delivery. Foreground member activity cancels the notice; background polling and workers do not extend activity. At the disclosed deadline, access closes and purge has 30 further days. Unconfirmed notices are excluded from purge-deadline metrics.

## Boundaries and persistence

`modules/privacy/application` owns the ports, service, runtime fence and worker. `infrastructure` owns the SQL queues, dependency-ordered private erasure, shared redaction, closure notices and encrypted file manifest. `api` owns the four HTTP operations. V18 adds queues and narrowly scoped privacy exceptions to immutable history guards; migrations V1–V17.2 are unchanged.

The worker uses a dedicated durable queue, not the ordinary five-attempt job limit. Each cycle considers up to 20 account and 20 area requests, at most 16 batches per request, and normally 100 rows per erasure step. Failures retain a sanitized error code and retry after 60 seconds without abandoning the request. Identity locks precede ordered area locks. Financial dependencies are deleted children first; current-head references are cleared before historical batches. Large recursive histories can require multiple cycles. Queued work is not evidence that a deadline has been met.

Private file transport runs outside business transactions. Per-object PostgreSQL session advisory locks serialize upload/delete across API and worker processes. A busy object causes retry and prevents false completion; an upload whose reservation has already disappeared is cancelled before provider I/O. The S3 adapter has a 15-second overall call timeout and no automatic SDK retry. Failed provider deletion retains discoverable metadata. Operators must investigate provider-side delayed writes during disaster recovery rather than assuming a remote timeout proves cancellation.

## Retention inventory

All durations are ceilings or scheduled targets, not promises that unavailable infrastructure can delete data while offline. Read-time expiry denies access independently of physical cleanup. M19 must alert on overdue cleanup and verify external provider policies.

| Data / tables | Rule and implementation owner |
| --- | --- |
| Identity, credentials, profile and policy acceptance | Immediate access suppression; purge after the account's private contributors and shared redaction complete, within 30 days of the request. `JdbcPrivacyStore`; `identity_users`, `identity_tokens`, `identity_mail`, `policy_acceptances`, session metadata. |
| Pending unverified identity | Becomes a deletion request after seven days. No financial access before verification. The normal durable purge queue frees its registration slot. |
| Sessions | Preserved across normal restarts and revoked on deletion or database recovery, subject to the normal session expiry policy. `spring_session` and attributes plus `session_metadata`. |
| Private ledgers | `financial_events`, revisions, postings, effects, event links, transfer groups, reconciliations, accounts/categories, budgets/crossings, recurring rules/revisions/occurrences/outcomes/pauses, counters and reservations. Erased in dependency order with their private area. |
| Freelance records | Clients, invoices/changes, receipts/revisions/allocations, claims, classifications, equipment and tax plans/payments. `FreelanceRetention` plus `JdbcAreaErasure`; purge with the private area. |
| Household records | Financial amounts, allocation participants, dates and history remain while remaining members need the area. Deleted-user identity and authored identifying text are removed; sole-adult and explicitly closed households are purged. See shared handling below. |
| Membership, invitations and aliases | Deleted membership removed after shared redaction. Consumed/expired invitations lose encrypted contact and token/email digests. Delivery envelopes are cleared on expiry/revocation; delivery metadata expires after 30 days. Closed areas remove participants, memberships and invitations. |
| Private funding bridges/history | Removed for the deleted owner, including shared links to private events/accounts. Shared obligations are not changed to imitate payment. |
| Raw imports and normalized staging | `ImportRetention`: remove within 24 hours of upload, including failed/cancelled files. Import receipts survive only with referenced retained financial data; deletion removes the uploader's staging and private metadata. |
| Generated exports | `ExportRetention`: expiry is 24 hours from request; current scope, identity and expiry checked before/after I/O. User purge removes all own exports. Closing an area also removes account archives whose captured scope contains that area. |
| Encrypted objects | `private_objects` reservation/state and provider bytes. Expiry cleanup retries deletes; user/area purge cannot complete while relevant objects remain. No public object URLs. |
| In-app notices, digest items and preferences | `NotificationRetention`: notices at most 90 days; user purge removes preferences and notices. Digest delivery metadata at most 30 days; source access rechecked; restored stale deliveries suppressed. |
| Essential mail | `identity_mail` and `invitation_mail`: minimal provider/status metadata at most 30 days; secret envelopes removed after send/expiry, token consumption, revocation or deletion. Closure notices contain no financial values. |
| Support requests and operator audit | `SupportRetention`: earliest of 90 days from submission, 30 days after closure, or private account purge. Encrypted contents and linked operator audit disappear with the request. Restricted operator identity administration remains a separate operational record. |
| Jobs, outbox and command receipts | Private purge removes matching work. Orphan cleanup uses V18's allowlisted resource view. Cached command responses expire within 24 hours; minimal command deduplication receipts last only with their parent resource. |
| Platform audit and rate windows | Platform audit at most 30 days, and sooner for a deleted actor/resource. Expired rate windows and consumed/expired tokens removed in bounded maintenance batches. No financial descriptions in these records. |
| Closure notices and queue receipts | UUID-only operational rows. Completed account/area queue records and public receipt digests expire 42 days after completed purge. Pending requests never expire merely because processing failed. |
| Manifest entries and catalog | Independent, encrypted UUID/date-only data; completed entries expire after 42 days. Pending entries remain until completed. Abandoned encrypted temporary write fragments older than 24 hours are reclaimed in bounded batches. |
| Application logs | Production Logback file appender: UTC daily/10 MiB rollover, 29 archived days plus current day, 512 MiB archive cap, cleanup on startup. M19 must mount restricted storage, expire files while the API is stopped, and apply the same 30-day ceiling to proxy/container/collector copies. Non-production console output contains synthetic data only. |
| Metrics | Aggregate counters/gauges, no identity/resource labels. M19 configures and verifies collector retention at most 90 days and actual alert delivery. |
| Database/object backups | M19 must enforce and verify every snapshot's maximum 35-day age. Deletion does not rewrite an existing encrypted snapshot; restore suppression is mandatory before reopening. |

## Shared history and free text

Redaction preserves exact signed amounts, payer/share allocations and financial relationships. Adult participants become inactive anonymous area-local participants and display as `Former member`. Pending settlements/reversals involving them are cancelled without adding a money movement; confirmed financial history remains. Dependents for whom they were responsible become inactive former dependents. An alias authored by the deleted adult but assigned to another responsible adult is replaced while that dependent remains active.

Event/revision titles, notes, reasons, reconciliation text, household-change reasons, recurring outcome text and relevant settlement text are replaced with neutral summaries. Mutable workspace/account/category/dependent/rule labels record a separate author so ownership transfer cannot hide deletion provenance. Recurring revisions record authors; their identifying title/notes are removed while financial template fields remain unchanged. Affected future plans stop and expected occurrences cancel. Shared account/category labels become non-identifying stable labels. Remaining members can rename permitted mutable labels later.

SQL history guards permit only the attributed deleting actor's allowlisted redaction fields; they continue to reject changes to retained money, dates and allocations. Full history erasure requires a closed area with a durable `PURGING` record. Ordinary corrections still follow the append-only financial workflow.

This is not a claim that all arbitrary human text is anonymous. Other members' independently authored descriptions and previously downloaded exports cannot be recalled. Pre-V18 labels are backfilled where creator/audit evidence exists; unknown legacy attribution must be reviewed during M20 conversion before any public launch. Never fabricate provenance to make a migration appear complete.

## Independent manifest and restore procedure

`FileDeletionManifest` requires `app.privacy.manifest-dir` and a separate versioned AES-GCM key file (`app.privacy.key-file`). Production uses `APP_DELETION_MANIFEST_DIR` and `/run/secrets/deletion-keys.properties`. It must be a durable restricted mount outside database snapshots, with independent recovery and key access. Do not reuse the object encryption key. The local initializer creates random independent keys and a marker only for a genuinely new directory; existing keys and manifests are preserved.

The first initialization marker is `finance-deletion-manifest-v1:NEW`; after creation of the encrypted catalog it becomes `finance-deletion-manifest-v1`. Entry filenames contain only kind/UUID. Entry contents contain subject UUID, request UUID, kind, request/read/purge dates and optional completion date. The authenticated encrypted catalog detects missing registered entries. Missing/wrong keys, malformed records, symlinks, missing catalog/marker and writer contention fail closed. Valid orphan entries from interrupted catalog updates are reconciled rather than silently ignored. Capacity is capped at 10,000 entries and requires operator investigation before exceeding it.

Writes use a process/file lock, forced temporary file, atomic replacement, Linux directory sync and verified readback. Windows local tests do not establish Linux mount durability. A verified requested entry precedes irreversible purge. A verified completion entry precedes database completion. A crash may leave an external entry after a database rollback; recovery conservatively honors the recorded deletion instead of restoring erased access. The UI treats an uncertain response as pending and offers the original receipt.

### Database recovery only

Never clear the access epoch on a routine restart or an in-place upgrade. Use this procedure when restoring a database.

1. Keep public ingress and workers closed. Recover the database and its keys, then mount the latest independent manifest and its keys. Never restore the manifest from the older database snapshot or create a new empty catalog to get past recovery failure.
2. Before the first start, migrate the restored database and clear the access epoch as described in the [VPS recovery procedure](ubuntu-vps-deployment.md#restarts-and-restores). Start the application with `app.privacy.enabled=true` and `app.privacy.startup-reconcile=true`. These are required in production. `PrivacyWorker` first closes the API/job fence and verifies the manifest.
3. The API will revoke all restored sessions/tokens, cancel pending invitations, remove stale delivery envelopes, suppress queued digests and mark old outbox events dispatched. Financial import/export recovery jobs retain their durable receipt checks.
4. Suppress every manifest subject before purging any. Re-purge private data and reapply shared redaction, including already completed entries whose records were resurrected by an old snapshot. If a snapshot predates an ownership transfer, preserve remaining adults by assigning the earliest joined active adult as successor before deleting the old owner.
5. Respect an unexpired closure read window. Expire temporary files/staging, process contributors and security retention, then verify completion records. Startup work has explicit batch caps; exhausting them leaves the service closed for operator-assisted recovery.
6. Only successful reconciliation opens the API/job fence and privacy readiness. Check health and synthetic access/financial totals before reopening ingress. While recovery is running, API requests return 503 and readiness stays down. A startup reconciliation failure aborts startup; ingress must remain closed. Never disable recovery to bypass the failure.

V21 seeds `access_epoch` on installation or an in-place upgrade. A present row preserves access on routine startup. A project database dump excludes that row. When the table is empty, the first API starter inserts a fresh epoch and revokes historical access in the same transaction. Concurrent inserts serialize on its single key. A failed transaction leaves the marker absent so the next attempt retries. A missing table is a startup error. Physical snapshots and full external dumps can retain the marker and require the explicit recovery step before startup. Both paths keep the manifest and retention checks.

## Monitoring and operator handoff

`privacy.purge.deadlines.approaching` counts incomplete purges due within 24 hours; `privacy.purge.overdue.seconds` reports oldest missed deadline. Counters record purge, maintenance and restore failures without user labels. [Privacy alert rules](../infra/privacy-alerts.yml) provide warning/critical expressions. M19 must load them into the selected monitor, route them and prove that an operator receives a simulated failure. A failed startup may need an external readiness alert because the application cannot expose its internal counters.

For retries, inspect only request IDs, states, attempts, timestamps and sanitized error codes in `privacy_deletions`/`workspace_closures`. Check object-provider availability and manifest mount/key access. Let the durable queue resume after repair. Never clear a pending entry, lower the completeness check, manufacture a `COMPLETED` receipt or restore personal content to troubleshoot.

M19 acceptance must demonstrate independent manifest survival during a real off-host database restore, 35-day backup expiry, 30-day log expiry even during shutdown, 90-day aggregate metric retention, restricted key/mount access, readiness-based ingress, failed-purge alert delivery, and storage timeout/lifecycle behavior. M20 must address legacy text provenance. M21/M22 retain public-release qualification and policy review.
