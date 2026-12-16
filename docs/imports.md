# CSV imports and recovery

M15 implementation guide. Updated 26 November 2026. Consult [module status](module-status.md) for acceptance evidence and the M16 handoff.

## User workflow

The area owner chooses an active account and a UTF-8 `.csv` file. Personal, freelance and household areas use the same import workflow. Uploading and building a preview create no financial records. Comma, semicolon and tab separators are supported. The download on the import screen provides an example with `date,description,amount,type,currency` columns.

Limits are 5 MiB, 2,000 data rows, 50 columns and 2,000 characters per cell. The first record must contain nonempty, unique headers. UTF-8 BOM, quoted commas, escaped quotes and multiline cells are supported. Binary/NUL, malformed encoding and malformed quoting are rejected. A user has five upload attempts per hour and one upload or validation in progress. One import commit or undo can run in an area at a time.

Map columns explicitly, including date order, decimal separator and amount interpretation. Formats are `YYYY-MM-DD`, `DD/MM/YYYY` and `MM/DD/YYYY`; there is no locale guessing. Use positive income/negative expense, a mapped direction column, or separate debit/credit columns. Amounts must be exact decimals with at most two places, without thousands separators or exponent notation. INR is the only currency. A selected default category applies only when the file has no category value; nonempty category names must match an active category of the appropriate type.

The delimiter is chosen at upload and retained for that file. Mapping rejects nonexistent columns or a changed delimiter immediately, leaving the draft available for correction. To choose another delimiter, cancel and upload again with the intended separator.

Review errors and possible duplicates/transfers. Similarity is a warning, never an automatic deletion or link. Repeated purchases can be explicitly imported. Every unresolved row must be corrected, skipped, or linked to an existing transaction. Linking requires the same destination account, actual date, signed amount and current transaction version; it creates no money.

A transfer between accounts in one area creates both postings once. When the second account statement arrives, link its matching row to that transfer. For a transfer between the owner's personal and freelance areas, record it using the existing Transfers screen first, then link both statement rows. Credit card payoffs follow transfer rules.

Household expenses require an explicit shared purchase: the selected joint account must be the sole payer for the full statement amount, with beneficiaries and a reviewed equal, exact or percentage split. This does not debit another adult's private account. Freelance imports create actual income/expenses; invoice allocation, withholding, reimbursement, equipment and tax classifications use their existing specialized workflows afterwards.

Confirmation acknowledges exact import/skip/link counts and the current version. Progress and results survive navigation and reload. Cancellation stops remaining rows after any in-flight row finishes; committed rows remain. Raw cells are rendered as text, with no spreadsheet formula execution. Open mapping/row drafts remain in memory across background refreshes and warn before navigation; a stale save requires explicit discard/reload.

Undo previews only entries created by the import. Changed/voided events, refunds, settlements, financial links, active private funding and business classification changes prevent automatic undo. Eligibility is checked again in the worker. Linked existing records are never selected for undo. Successful undo creates normal ledger reversals and retains history.

## API and state contract

All routes are under `/api/v1/workspaces/{w}/imports`; the generated [OpenAPI contract](../contracts/openapi.json) is authoritative for field names.

| Operation | Request and response |
| --- | --- |
| POST collection | Multipart `file`, `accountId`, optional `delimiter` (COMMA by default); `Idempotency-Key`; 202 with Location and ETag |
| GET collection / GET `/{id}` | Owner-only history/detail, bounded signed cursor pagination and detail ETag |
| PUT `/{id}/mapping` | `{columns, incomeCategoryId?, expenseCategoryId?}`; `If-Match`; 202 queues validation |
| GET `/{id}/rows` | `limit`, `cursor`, optional `status`; raw/normalized review before expiry, minimal receipts afterwards |
| PATCH `/{id}/decisions` | Up to 100 row decisions; `If-Match`; optional overrides and `clearTransfer`/`clearHousehold` flags |
| POST `/{id}/commit` | `{acknowledgedCounts:{import,skip,link}}`; idempotency key and If-Match; 202 |
| POST `/{id}/cancellation` | Idempotency key and If-Match; 200 |
| POST `/{id}/undo-preview` | Paged eligibility/blockers plus import version and nextCursor; 50 default, 100 maximum; no money changes |
| POST `/{id}/undo` | Up to 100 selected created `eventIds`, reason, idempotency key and If-Match; 202 |

Row filters are REVIEW, IMPORT, SKIP, LINK before processing, and IMPORTED, SKIPPED, LINKED, FAILED, CANCELLED for results. Cursors bind actor, area, import, version and filter; restart paging after changes.

Normal state progression: UPLOADING → UPLOADED → VALIDATING → READY or REVIEW_REQUIRED → COMMITTING → COMPLETED or PARTIAL. FAILED, CANCELLED and EXPIRED retain any durable results. Eligible completed/partial/cancelled/failed/expired imports can enter UNDOING. A version increases for mapping, review, state changes and each committed checkpoint. The frontend polls only active work, every two seconds initially then five seconds, pauses when hidden, respects Retry-After, and stops on terminal states or authorization denial.

## Transactions, authorization and storage

`ImportService` orchestrates application ports. `CommonsCsvReader` uses Apache Commons CSV 1.14.1 and incrementally consumes records from a byte-bounded UTF-8 input. `CsvNormalizer` has no framework or database dependency. `JdbcImportStore` owns V15 import metadata, staging and result persistence. The existing ledger/household services own financial posting and reversal policy.

Preview loads candidate postings once for the authorized area and the file's date range, extended by three days. A request-local `CandidateIndex` matches exact signed amounts, dates, account direction and nearby titles, returning at most ten suggestions per row in deterministic date/UUID order. This avoids a ledger query for every CSV row. The snapshot is bounded at 220,000 nonzero event/account postings (11,000 event slots including refund closure capacity, across at most 20 accounts); exceeding it returns `IMPORT_MATCH_LIMIT` instead of accepting truncated results. Matching never posts or links automatically. Confirmation and workers still recheck the selected event version and current financial policy.

An HTTP session authorizes upload/mapping/review/confirmation. Workers use an internal `BackgroundActor` principal unavailable to HTTP requests. Every financial transaction rechecks the identity's ACTIVE status, verified email, confirmed security version, current area membership, ownership and writability. Import content remains limited to its original uploader who is still the owner; household members and replacement owners cannot read another uploader's raw file. No object URL is exposed.

Upload bytes are encrypted using M02's authenticated private object store. Object I/O happens outside business transactions. A durable UPLOADING root allows recovery of an uncertain upload with the same key; a racing unused object is deleted. The request fingerprint binds area, destination account, delimiter and SHA-256 bytes. File hashes and row fingerprints are scoped duplicate signals, not global matching identifiers.

Commit reserves capacity for new rows before queueing a HEAVY durable job. Every row uses a deterministic key derived from import ID and row number. The normal financial command, import provenance, durable receipt and progress checkpoint commit in one transaction. A retry skips rows with receipts. The job lease is fenced inside the same transaction, so a superseded worker cannot post. Semantic row failures are recorded and remaining rows continue; service/storage failures use bounded durable retries. Expired/revoked work stops and releases capacity. A retention tick reconciles exhausted jobs into FAILED/PARTIAL and releases their reservations.

Temporary objects, raw cells, normalized input, mapping and headers expire 24 hours from upload. Reads hide expired staging even before cleanup. `ImportRetention` deletes staging transactionally, then deletes private objects outside that transaction; failed object cleanup is retryable. Minimal per-row outcomes, event IDs/versions, fingerprints and safe error codes survive for history and undo. Financial events retain source CSV and import/row provenance. Private-data purge requires a DELETING identity; household records remain for the coordinated M18 retention policy.

An open detail screen refreshes at the expiry deadline. Once the server reports expiry, the screen hides raw cells, normalized amounts/titles, candidates and open correction forms even if the separate row refresh fails. Saved transaction links and undo remain available under current authorization.

## Files and next-module reuse

- Backend: `modules/dataexchange/{api,application,domain,infrastructure}`, V15 migration, `CsvImportTest`, `CandidateIndexTest`, `ImportsIT`, import ArchUnit boundaries and coverage gate.
- Frontend: `features/imports`, lazy list/detail routes, scoped RTK Query caches, generic template, mapping/row/undo controls and draft guard.
- Shared changes: identity background actor; imported ledger/household commands; financial provenance; runtime version 0.15.0 and IMPORTS capability; private-data retention contributor.

M16 should reuse private object encryption, authorization checks, durable jobs, bounded polling, pagination and cleanup. Export snapshots and requester-only downloads are separate work; an export must not reuse an import command or expose an import's private staging data. M18 will coordinate purge contributors and retained shared history. M19/M21 still own hosted recovery, production monitoring and the public mixed-load qualification.

## Verification record

Current acceptance work is recorded in [M15 verification](m15-verification.md). Do not infer that a passing parser test establishes household, import recovery or production-load acceptance.
