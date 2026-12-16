# Authorized exports and account archives

M16 implements four export operations for frontend 0.16.0. Start with this guide and the [module handoff](module-status.md); use [verification evidence](m16-verification.md) for executed results. Exports read existing records and never create, correct or reverse financial entries.

## User workflows

Use **Export data** within a finance area to choose an inclusive date range. Individuals receive transaction CSVs; households can include shared payer/share allocations; freelancers can include invoice, recovery and withholding records. Transaction lists export their current filters, including a report drill-down measure. Reports export their displayed period and account selection. Date ranges may span retained history; ordinary report/list pagination does not truncate exports.

Use **Account settings → Export your data** to request a ZIP archive. The page explains shared household content and requires an explicit acknowledgement and password confirmation. The archive covers all retained dates in every area authorized when requested. Each area is separate, and a manifest and dictionary explain the contents. Downloaded files contain sensitive information and must be stored privately.

Requests open a status page at `/exports/:id`. It polls queued/running jobs while visible, stops after a terminal result or access denial, and offers an authenticated download when ready. Files expire 24 hours after the request, even if generation was delayed. Expired or revoked exports require a new request. An uncertain request can be retried with its original body and idempotency key; editing a draft must not silently create another request.

## HTTP contract

All paths below are relative to `/api/v1`. POSTs require a verified cookie session, CSRF, allowed Origin and `Idempotency-Key`. Reads also require the original requester and current authorization. Account archives require recent authentication at request time, including command replays.

| Operation | Request | Result |
| --- | --- | --- |
| EXPORT-CREATE | `POST /workspaces/{w}/exports` with `{kind,filters}` | 202 `ExportView`, `Location` status URL |
| EXPORT-ACCOUNT | `POST /account-exports` with `{acknowledgedSharedScope:true}` | 202 `ExportView` with kind ACCOUNT |
| EXPORT-GET | `GET /exports/{id}` | Current status and authorized scope metadata |
| EXPORT-DOWNLOAD | `GET /exports/{id}/download` | CSV or ZIP attachment, `no-store`, `nosniff`; no public storage URL |

`ExportView` contains `id`, `kind`, `status`, `scopes`, `requestedAt`, nullable `snapshotAt`, `expiresAt`, nullable `byteCount` and nullable `errorCode`. Each scope contains `workspaceId`, `kind`, `name` and `membershipVersion`. Status is QUEUED, RUNNING, READY, FAILED or EXPIRED. The generated [OpenAPI snapshot](../contracts/openapi.json) is the exact schema.

TRANSACTIONS is valid for any authorized area. HOUSEHOLD and FREELANCE require the corresponding area kind. Required filters are ISO `from` and `to`, inclusive. Transaction filters also support `accountId`, `categoryId`, `type`, `q`, `source`, `participantId`, `clientId` and `reportMeasure`, with area/type-specific validation. FREELANCE supplemental exports accept only dates and an optional client; use TRANSACTIONS for other filters. All referenced identifiers must belong to the selected area. Search text is literal, including `%`, `_` and `!`.

Another requester receives 404. Changed identity/membership scope receives 403 `EXPORT_SCOPE_REVOKED`; a not-ready file receives 409 `EXPORT_NOT_READY`; an expired file receives 410 `EXPORT_EXPIRED`. One queued/running request per identity is allowed, with five new exports per hour. Idempotent replay does not spend another request. Oversized generation fails with `EXPORT_TOO_LARGE`; a file is never silently truncated.

## Reading the CSV

CSV schema version 1 uses UTF-8, RFC 4180 quoting, CRLF lines, ISO dates, UTC timestamps and exact base-10 INR amounts. Text whose first effective character is `=`, `+`, `-` or `@` is prefixed with an apostrophe, including after whitespace, control or Unicode formatting characters. Keep that protection when using a spreadsheet. Typed numeric values retain their signs and decimal precision. An empty cell represents a missing value; zero is explicit.

Each selected-period row includes `record_type`, `snapshot_at`, `export_schema_version`, `export_workspace_id`, `export_timezone` and JSON `export_filters`. The other columns depend on the dataset. Supplemental rows have empty cells for columns that do not apply.

| Record type / columns | Meaning |
| --- | --- |
| `transactions` | Current event revision within the selected inclusive dates; includes event ID, type, status, title, notes, source, version, currency and recorded amount |
| `recorded_amount` | Current revision's amount, not an additive spending measure; historical revisions remain in the account archive |
| `income`, `consumption`, `period_surplus`, `net_cash_change`, `cash_inflow`, `cash_outflow`, business measures | Canonical report contributions within the selection, choosing AREA scope or ACCOUNT scope for an account filter; sums must be evaluated per measure |
| `report_contribution` | Present when filtering by `reportMeasure`; exact contribution to that drill-down |
| `account_movements`, `report_contributions` | Structured JSON preserving account/category/scope allocation without duplicating the event row; these describe the event's full current effects, while scalar totals respect selected account/category/date filters |
| `payers`, `shares`, `obligations` | HOUSEHOLD-only JSON allocations; obligations include net signed history and shared account IDs belong to the household |
| `invoice_positions`, `claim_positions` | FREELANCE-only full-history positions at snapshot time, including explicit draft/void/waived state; these are not selected-period cash |
| `withholding` | FREELANCE-only current allocated withholding whose own date falls within the selected period; noncash, separate from receipt cash |

Never sum all contribution measures together or combine AREA and ACCOUNT scopes. Transfers/opening balances are not income or consumption. Corrections and refunds already affect canonical measures; do not add historical revision amounts to them. Voided event rows remain available with their status and zero net effects. The UI includes an expandable reading guide before and after generation.

## Full account archive

The ZIP contains `manifest.json`, `DATA_DICTIONARY.md`, `account/` and an `areas/<workspace UUID>/` folder for every included area. The manifest records schema version, snapshot timestamp, scope versions, file names, columns, types, row counts and exclusions. The dictionary explains joins, monetary measures, historical revisions, nulls and CSV protection.

Common area files cover area/timezone metadata, accounts (including archived accounts), categories, event roots, every retained revision, postings and reversals, original report effects, canonical contributions, event links, reconciliations, budgets and crossings, recurring schedules/revisions/occurrences/outcomes/pauses, and the requester's durable import receipts.

Household files add participant labels, membership roles/history, shared event revisions, payer/share allocations, obligations, settlements/reversals and shared area history. They exclude private account, event and funding-link identifiers. The account folder may include the requester's own funding bridges/history and private-area transfers only when both ends are authorized. Another member never receives these bridges.

Freelance files add clients, current invoice/claim positions, invoice changes, receipt allocation revisions (including withholding and recoveries), business classifications/history, equipment and tax worksheet settings/actual/planned payment links. Expected invoices, recovery positions and tax plans do not become cash merely by appearing in an archive.

The account folder also contains the requester's safe profile and accepted policy versions. Password hashes, credentials, recovery/session tokens, other users' private areas, security logs, temporary import source files and staged cells are excluded. Loss of access to one captured area invalidates the whole archive; there is no partial download of a stale archive.

## Generation and security boundaries

`ExportService` registers the HEAVY durable `EXPORT_GENERATE` handler. The command transaction saves a private export root and job; financial tables are read only. Identity status, verification, security version and every included membership version are checked at request, execution and download. Removal followed by rejoining does not restore an old archive's scope. New areas do not retroactively become part of an existing request.

`JdbcExportSnapshot` uses one read-only PostgreSQL REPEATABLE READ transaction across all datasets, with a four-minute deadline. SQL projections explicitly enumerate columns and bind values; adding a database column cannot accidentally publish it. JDBC fetches rows in batches of 200. One artifact is bounded to 32 MiB, ZIP source content to 128 MiB and all output datasets together to 1,000,000 rows. Plaintext remains in bounded process memory; no plaintext temporary file is written. Compression resources are closed on success or failure.

The snapshot closes before encrypted object upload. The worker checks its lease and scope before/after generation and after storage IO. The existing object-store adapter provides authenticated encryption, owner/purpose binding and private keys; M16 also records a SHA-256 artifact digest. Download checks authorization before reading storage and again immediately before returning bytes. It validates the digest and does not return corrupted content. Authorization changes cannot recall copies already downloaded.

The frontend checks status, MIME type and the 32 MiB response limit before saving, uses a generated safe filename, releases the temporary blob URL and does not cache the Blob in Redux. Authentication changes use the shared request-abort/cache-clearing boundary. Password confirmation is cleared from the form and mutation state after every attempt.

## Recovery and downstream handoff

Transient storage/worker failures retry through the existing durable job mechanism. Replayed READY jobs do not create another artifact. Abandoned uploads retain private object metadata for expiry cleanup. Exhausted jobs become FAILED through `ExportRetention`; generation failure never changes balances or event history.

`ExportRetention` runs with jobs enabled, using the shared retention poll interval (default 60 seconds). It recovers failed jobs and expires bounded batches, marking expired files inaccessible before object deletion. Deletion failures retain the object reference for retry. Cleanup removes object references, digests, byte counts and filter payloads; the root's minimal status/scope history remains until the identity purge.

M18 must call the `EXPORTS` retention contributor in repeated batches for a DELETING identity. It removes that requester's CSVs and account archives (including cached shared data), associated jobs and command receipts. This contributor does not alter the underlying shared household financial records. M18 still owns deletion orchestration, deadlines, restore suppression and the complete retention inventory.

M19 must qualify storage credentials, lifecycle/expiry, encryption key rotation, queue/retention alerts, memory/concurrency budgets, backup restore and deployment rollbacks. Observe existing durable-job metrics and `platform.retention.failures`; do not log file contents or search filters. The local bounded fixture is evidence for one export, not a public concurrent-load guarantee. Oversized account archives need an operational support path; the application never claims a partial ZIP is complete.

For M17, consume terminal export states with authorization checks and link to the protected status route. Do not embed files or bearer download links in notifications. The support channel, deletion orchestrator and production recovery qualification remain their own modules.
