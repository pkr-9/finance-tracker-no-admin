# Notifications, support and public guidance

M17 scoped implementation and acceptance are complete. See the [verification record](m17-verification.md) and [module handoff](module-status.md#m17--implementation-and-verification-handoff) for evidence and repository state. Public registration remains closed in production until the later launch gates are satisfied.

## API and frontend

| Operation | Contract |
| --- | --- |
| `PREF-GET` | `GET /api/v1/notification-preferences`; verified identity, strong ETag |
| `PREF-UPDATE` | `PATCH /api/v1/notification-preferences`; verified identity, Origin, CSRF, current `If-Match`; 428 missing / 412 stale |
| `NOTICE-LIST` | `GET /api/v1/notifications?unreadOnly=true&limit=20&cursor=...`; verified identity, signed cursor bound to actor and unread filter; maximum 100 |
| `NOTICE-READ` | `POST /api/v1/notifications/{id}/read`; verified identity, Origin, CSRF and `Idempotency-Key`; rechecks authorization on replay |
| `SUPPORT-CREATE` | `POST /api/v1/support-requests`; public or signed in, Origin and CSRF; accepted request returns 202 with support UUID and generic receipt |

Frontend 0.17.0 exposes lazy `/notifications`, `/settings/notifications`, `/support`, `/help`, `/privacy`, `/terms` and `/service` routes. Backend compatibility includes frontend 0.17.0 and 0.16.0. Generated OpenAPI/TypeScript are the wire contract. Query caches include the actor and clear with session changes. Uncertain read commands reuse the original key; versioned preference uncertainty requires reload; unkeyed support submissions are never automatically retried. A denied notice refresh hides cached details.

Preferences default to in-app optional notices enabled, email digest disabled, 09:00 and the profile timezone copied on first use. Later profile changes do not silently move the digest. PATCH accepts a nonempty subset of `inAppOptional`, `emailDigest`, `digestLocalTime` and `timezone`. Strict `HH:mm` and installed IANA identifiers are required. Unknown fields are rejected. `essentialSecurityMessages=true` is read-only: recovery, verification and other essential identity messages cannot be disabled here. Actor locks, expected-version updates and identifier-only audit commit together.

## Notice model and event matrix

`V17__notification_preferences.sql` is unchanged. New migrations `V17_1__notices_and_digests.sql` and `V17_2__support_queue.sql` add delivery/support tables and invoice due marking. `NoticeSource` is an application port implemented by each source module's infrastructure; notification orchestration does not query another module's financial tables. Each source returns only identifiers, version, event time, a fixed generic title and a protected frontend path.

| Event | Resolver / current-state check |
| --- | --- |
| `BUDGET_THRESHOLD_CROSSED` | Existing immutable crossing; current budget exists, alerts enabled, threshold unchanged and spending still crosses it |
| `OCCURRENCE_DUE` | Existing due occurrence; expected, not cancelled, rule not paused, due under its applied revision timezone |
| `INVOICE_DUE` | New bounded invoice scheduler emits once; non-draft, non-void, due invoice still has an outstanding balance |
| `TAX_PAYMENT_DUE` | Existing tax scheduler; planned payment remains due, undeleted and incomplete |
| `HOUSEHOLD_CHANGED` | Existing committed ledger/settlement event; latest authorized household history revision |
| `WORKSPACE_UPDATED`, `OWNER_TRANSFERRED` | Household settings/ownership audit history |
| `DEPENDENT_CREATED`, `DEPENDENT_UPDATED`, `DEPENDENT_ARCHIVED` | Household participant audit history |
| `INVITATION_ACCEPTED` | Accepted invitation and adult participant history |
| `IMPORT_FINISHED` | Terminal completed/partial/failed import, current requester security version when captured; requester only |
| `EXPORT_FINISHED` | Ready/failed export, current identity and every captured membership scope; requester only; file expiry still enforced |

Import/export state transitions and their outbox records commit atomically through migration triggers, including recovery transitions. Outbox jobs contain reference UUIDs, not message bodies. Existing undispatched events older than 30 days are suppressed. Shared history can coalesce multiple queued revisions into one current generic update because the existing job payload is a reference, not a historical snapshot. This is a review prompt, not an event-history substitute.

Fan-out rechecks a fenced job lease, active verified identity, current preferences, source state and exact membership version. Household recipients must already have joined at the event time; the actor is excluded. Private areas notify only their owner. Unique `(recipient, source type, source reference, source version)` rows prevent duplicate fan-out. List, read, archive and provider preparation recheck current access. Removal/rejoin changes membership version, so old notices cannot regain access. No amounts, account names, client names, descriptions or private funding identifiers enter shared notices or email.

Notices expire after 90 days. A read command changes only `read_at`; marking read is idempotent and never changes financial state. Pagination scans bounded retained pages; a page can be empty with a next cursor after access suppression.

## Daily digest and delivery semantics

`DigestService` schedules at most 20 opted-in identities per minute. Each digest includes at most 20 unread eligible updates from a bounded 100-row candidate scan. Invalid/inaccessible candidates are suppressed for future email so they do not permanently block older valid updates. No-data scans wait up to an hour; capacity and provider quotas can delay delivery.

The local time resolves through `java.time`: DST gaps move forward and overlaps use the earlier offset. A unique user/local-date reservation and a persisted minimum 24-hour interval both apply, including timezone edits and repeated opt-in. Schedule changes wake the next check. There is at most one logical optional digest per local day, not a guarantee that one email arrives every day.

The reservation, selected notice IDs and durable job commit together. Provider preparation rechecks active verified identity/security version, opt-in, unread state, resource and membership visibility and the 24-hour send window. A revoked, empty or expired digest becomes `SUPPRESSED`. Email contains fixed titles, ordinary protected links and a preferences link; there are no bearer credentials or financial values. Authorization remains required at each destination.

Provider I/O occurs outside the business transaction. Attempts persist `STARTED`, `RETRY`, `ACCEPTED` or `FAILED` and checkpoint under the current lease. Workers lock the identity before the job to match private purge ordering. The digest UUID is a stable provider idempotency identifier. `ACCEPTED` means provider acceptance, **not confirmed delivery**. An SMTP timeout can follow acceptance, and a retry can duplicate an email. There is no exactly-once or delivered claim. The existing job runner limits retries to five and fences expired workers; expired send windows suppress stranded work. Delivery metadata is retained for up to 90 days.

Identity and invitation handlers have priority -100, ordinary notices 0, digest 100. `QuotaEmailSender` reserves optional capacity separately: configured defaults are 90 total and 40 optional provider attempts per UTC day, shared across instances via the database rate limiter. Failures and retries consume quota. Optional mail cannot consume the essential reservation, and essential mail does not depend on optional preference state. Actual configuration appears in `SERVICE-INFO`. No recipient identifiers are metric labels.

## Support intake and operator access

The public form requires category and a message of at most 2,000 characters; reply email and an error request UUID are optional. It accepts no attachments and explicitly asks users to omit financial records, credentials, bank/card numbers and documents. The returned support UUID identifies the queue record; the optional error request ID is a separate diagnostic correlation. Signed-in requests default to that account's reply email. Anonymous requests without contact details cannot receive a personal reply.

Durable HMAC-scoped rate windows allow 5/IP/hour, 20/IP/day, 3/account/day, 3/supplied-contact/day, and 200/service/day. The peer address is used without trusting forwarded headers. A database advisory lock caps unresolved requests at 500 across instances. A full queue returns 503; rate rejection includes Retry-After. Generic responses reveal no account existence.

Message/contact JSON uses authenticated encryption with context `support:<uuid>`. Production requires `/run/secrets/support-keys.properties`, a dedicated independently generated keyring; do not grant financial object keys to support operators. Local bootstrap now creates a separate support key file without overwriting existing keys. Test-only environments can use their synthetic object cipher.

See the [support operator runbook](support-operations.md). There is no public administration endpoint or financial browsing interface. A named restricted database login can list queue metadata, decrypt a selected support envelope with the dedicated support key, and record acknowledgment/resolution. Viewing commits its audit before displaying plaintext. Database triggers validate state transitions and record the actual login (`session_user`). Routine acknowledgment target is two business days, Monday–Friday in Asia/Kolkata, with the same local submission time; this does not promise staffed 24/7 response, resolution time, or holiday adjustments.

## Data lifecycle and M18 handoff

Account ZIPs add `notification_preferences.csv`, `notifications.csv`, `digests.csv`, `digest_attempts.csv` and `support_requests.csv`. Only the requester's retained data is included. Expired/revoked notice sources have blank paths; internal source/workspace references and provider identifiers are excluded. Support bodies are decrypted only within the authorized bounded export snapshot, and CSV formula escaping still applies. Anonymous requests are not linked to accounts by matching an email string.

`NotificationRetention` and `SupportRetention` clamp expiry to the current clock and run bounded cleanup when jobs are enabled. Preferences remain until account deletion; notices/delivery metadata expire at 90 days. Support expires after 90 days or 30 days after resolution, whichever is sooner. Queue audit rows cascade with their request. `purgePrivateData` requires an identity already marked DELETING, locks it, removes bounded private rows/jobs/receipts and returns completion only after all relevant rows are gone. M18 must invoke both contributors and integrate platform audit retention, deletion sequencing and restore suppression; M17 does not expose an unfinished deletion action.

The current policy text is version `local-preview-2026-12-02` in `PolicyPage.tsx`; old acceptance records retain their version. [Archived preview policy context](local-preview-2026-11-02.md) records the previous scope. Help covers manual/CSV entry, transfers, splits, invoices/receipts, imports/undo, notifications, support and protected exports. Service status renders actual notice/capability/limit data. Final operator identity, production providers, deletion/backup proof and public policy approval remain launch prerequisites in M18–M22, not assumptions of this implementation.

## M18 retention update

[Privacy and retention](privacy-retention.md) supersedes the earlier delivery-metadata interval: delivery metadata is retained at most 30 days, in-app notices at most 90 days, and private account purge removes both sooner. Startup reconciliation suppresses stale delivery and revokes restored access before reopening.
