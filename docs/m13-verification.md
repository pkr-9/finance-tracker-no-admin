# M13 receivables verification

Verification began on the M12 commit `5496c41` on 17 November 2026. Its 459-file source fingerprint matched the M12 handoff. M13 implements FR-34 through FR-36 and contributes the freelance receivables and withholding measures for FR-22. The [module guide](freelance-receivables.md) identifies the production entry points.

## Acceptance cases

| Case | Executed scenario and result |
| --- | --- |
| INVOICE-01 | From a ₹10,000 open invoice, ₹9,000 cash plus ₹1,000 of dated withholding produced PAID and zero outstanding. Retrying the original receipt command produced one cash movement. Income and bank position both remained ₹9,000. |
| INVOICE-02 | Replacing those allocations with ₹4,000 cash and ₹500 withholding produced PART_PAID, ₹5,500 outstanding and a ₹5,000 unallocated advance. Both revisions remained available. |
| INVOICE-04 | A withholding-only receipt reduced an invoice and recorded dated withholding with zero change in the bank. The API rejected a withholding reference on a zero-withholding row. |
| INVOICE-05 | Two concurrent commands attempted ₹800 each against ₹1,000 outstanding. Exactly one succeeded. The other received HTTP 409. Over-allocation, repeated invoice IDs and invalid source combinations left no partial cash posting. |
| Lifecycle | Reference uniqueness is case-insensitive per client. Drafts reject allocations, opening enables settlement, and a signed credit can reduce the remaining balance to zero. Active allocations prevent invoice void and generic cash edits. An archived client retains its history. |
| Ownership and retention | Checks cover foreign invoice, client and workspace reads, cursor binding, private-area permissions, immutable revisions and bounded purge batches that preserve another owner's rows. |
| Linked cash | One existing bank payment can cover more than one invoice. A second registration is rejected. Replacing its rows adjusts advances and invoice balances without creating an additional bank movement. |

`InvoiceAmountsTest` checks exact-money boundaries. The five `freelance*` tests in `ReportsIT` exercise the HTTP API, reporting, ledger, authorization and Flyway V13 constraints against real PostgreSQL.

## Packaged application

A separate production frontend build and packaged local Spring Boot API used a fresh synthetic database, local SMTP/Mailpit and Chromium. The browser created a client and a ₹10,000 invoice, selected an existing ₹9,000 income entry and allocated ₹1,000 of withholding. It then corrected withholding to ₹500 and read both revisions. The report showed ₹500 outstanding and ₹500 withheld. Bank position and income remained ₹9,000 after both writes. The client link opened the matching ledger entry, and receipt history fit a 390-pixel viewport.

The first live run exposed a timing issue when submitting a correction before the invoice balance query completed. The form now uses a loaded balance for immediate feedback and always submits valid amounts to the server's locked balance check. The packaged workflow passed after the fix. A desktop/mobile regression holds the invoice read pending during a correction. Reproduce using the local command in the [guide](freelance-receivables.md). The log is `.artifacts/m13-live-final.log`. Both task processes and all three Compose services were stopped, with volumes preserved.

## Contract and frontend tooling

The exported contract contains 108 operations. The pinned offline oasdiff comparison against M12 returned an empty findings array. Two independent Springdoc exports enumerated a nullable schema's JSON types in different orders. The canonicalizer sorts schema type unions and preserves array order in examples. The ten repository tooling tests, frontend packaging test, TypeScript build, lint and bundle gate passed.

## Frontend regression and dependency checks

The final production build passed **132 desktop and mobile Playwright tests**, including four M13 scenarios on both viewports. These cover exact command reuse after uncertain delivery, an existing-credit allocation and advance, a correction with a pending balance read, and a stale invoice edit. See `.artifacts/m13-browser-final.log`.

All **84 frontend unit tests in 20 files** passed. Coverage on the configured scope reached 98.56% of lines and 91.42% of branches. Earlier sandboxed runs timed out starting test workers and one legacy login test exceeded its default timeout under load. The passing run used a single isolated fork with local worker access and a 20-second per-test limit. See `.artifacts/m13-unit-final.log`.

The measured initial gzip sizes are 137,639 bytes of JavaScript, 2,608 bytes of CSS and 141,057 bytes of total initial resources. The largest lazy route is recurring rule detail at 29,609 bytes. The largest freelance route is receipt detail at 23,716 bytes. The existing bundle budgets passed.

Trivy reported zero secret findings across 524 selected source and documentation paths. OSV returned zero findings for the existing 180-component Maven inventory. The backend verification used the offline cache and skipped fresh SBOM generation. npm reported nine moderate advisories in development-only lint dependencies and zero high or critical findings. M13 adds no runtime dependencies.

## Release checks

The final offline Maven `verify` passed **242 tests** in one run, comprising 88 unit/architecture and 154 integration tests with zero failures, errors or skips. All eleven JaCoCo checks passed. The freelance packages covered 331 of 335 lines and 180 of 218 branches. `InvoiceAmounts` covered all 26 branches. All 239 backend source, resource and build files in the isolated verification copy matched the workspace by SHA-256. The final database-backed OpenAPI export matched the committed-format snapshot after canonicalization. The full log is `.artifacts/m13-final-backend.log`.

Recompute the source fingerprint with `node scripts/source-fingerprint.mjs`. On the working tree based on `5496c41` it returned `abb8278df560c3cc47be38fb34d6bb29bf27d5a0e73e9f5bd07fb593ce65e065` over 484 files. See the [module register](module-status.md) for the release status. Verification uses synthetic local data. Hosted CI/review, deployment and production qualification remain open.
