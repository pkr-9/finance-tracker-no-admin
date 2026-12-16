# M12 settlement, history and departure verification

Verification date: 17 November 2026. The M11 prerequisite was commit `03094af`, whose 445-file fingerprint matched the M11 handoff. M12 is a local working-tree change. The [settlement guide](settlements.md) explains the decisions, signed balances and exit workflow.

## Financial and membership checks

| Scenario | Observed behavior |
| --- | --- |
| SPLIT-05, proposal and confirmation | A proposal leaves both balances unchanged. The other adult's confirmation appends the debtor's credit and creditor's debit. Repeating a successful command with the original key and ETag posts it once. |
| SPLIT-06, competing confirmations | Two ₹150 proposals compete against ₹200 of debt. One confirms and one receives HTTP 409. The ₹50 remaining debt, ₹1,200 of household consumption and ₹1,400 joint account balance agree. |
| SPLIT-07, subsequent changes | A household expense correction and refund retain the confirmed payment and adjust the obligation ledger. A reversal needs a separate proposal and the other party's agreement. Disputing a reversal preserves the payment. |
| Financial failure and private funding | An injected outbox failure rolls back the confirmation, receipt and financial effects. Retrying the key succeeds once. Linking an existing outgoing private expense preserves cash. Reversing a settlement also preserves the actual private movement. |
| Authorization and history | A stranger receives 404. A nonparty owner cannot decide either direction of a payment. Cursor reuse across actors fails. Household history omits the other adult's private area, bank and event IDs. |
| Departure and removal | Outstanding obligations, unresolved decisions and dependent responsibility block ordinary exit. The departing member may download their own statement. A stale membership version fails. Both departure and owner removal revoke subsequent shared reads, and remaining members retain history. |

## Packaged two-adult workflow

Separate frontend and packaged Spring Boot processes used the local PostgreSQL database `finance_m12_smoke` and Mailpit. The browser created synthetic accounts and expenses, then exercised these steps:

1. The debtor proposed the outstanding amount. The creditor confirmed and both balances became zero.
2. The creditor requested a reversal and the debtor agreed. Their earlier balances returned. The recorded private bank position stayed the same.
3. They confirmed the corrected payment. The debtor reviewed household history and downloaded a JSON statement that included the settlement reversal and excluded the other adult's private identifiers.
4. At a 390-pixel viewport the statement fit without horizontal scrolling. After leaving, the former member's existing session received HTTP 404 on household history. The remaining member saw the departure.

Reproduce from `finance-tracker-react` with the local smoke setup from the [household guide](household.md), a dedicated synthetic database and `PFT_LOCAL_HOUSEHOLD_SMOKE=1 node scripts/household-live-smoke.mjs --settlements`. The result and inspected screenshot are stored locally in `.artifacts/m12-live.json` and `.artifacts/m12-departure-mobile.png`. The API and preview processes were stopped and all three Compose providers reported exited. Their volumes were preserved.

## Contract and tooling

The backend export and TypeScript generator produced **95 implemented operations**, including all 12 M12 operations. All 142 design operations retain one implementation owner. The pinned oasdiff comparison with the committed M11 contract returned an empty findings array. Release 0.12.0 uses no M11 transition allowance. The M12 service advertises frontend 0.12.0.

Nine repository tooling tests and one frontend packaging test passed. TypeScript, lint and the production bundle gate passed. Initial JavaScript is 137,371 gzip bytes, CSS 2,608 bytes, and combined initial resources 140,790 bytes. The largest lazy route is the recurring-rule detail at 29,551 gzip bytes. The OSV check of the existing 180-component backend inventory reported zero findings. npm reported nine moderate findings, all in development-only lint dependencies, and zero high or critical findings. This module adds no dependencies.

## Regression log

All **124 desktop and mobile browser tests passed** on the final production build. The first run passed all 120 earlier checks. The four new cases initially intercepted SPA navigation with the API mock. After restricting the fixture to the API origin, all four focused checks passed, followed by the complete suite. This includes an unchanged confirmation command on uncertain retry and the nonparty owner's accessible read-only view. See `.artifacts/m12-browser-release.log`.

The final Maven `verify` passed **235 tests** in one run, comprising 86 unit/architecture tests and 149 integration tests with zero skips. All ten JaCoCo checks passed. The household packages covered 604 of 606 lines and 411 of 486 branches. The first run found a stale migration-version assertion expecting V11. The final test verifies V12 on installation and restart. All 224 backend source/resource files and the POM matched the isolated verification copy by SHA-256. Its generated OpenAPI matched the repository snapshot after canonicalization. See `.artifacts/m12-release.log` and `.artifacts/m12-release/target`.

The frontend unit suite passed **84 tests across 20 files** with 98.56% line and 91.42% branch coverage on its configured scope. Two earlier thread-pool runs timed out starting a worker. Running `npm run test:unit -- --maxWorkers=1 --pool=forks --isolate` from the frontend directory completed the suite under the existing thresholds. See `.artifacts/m12-unit-forks.log`.

The packaged workflow preceded the final history display-name and filtered-report guidance updates. The final PostgreSQL integration suite checked both changes. Trivy reported zero secret findings after scanning the 497 tracked and new files selected for verification. An initial scan traversing the workspace timed out. Maven ran offline and skipped fresh SBOM generation. The dependency audit used the existing inventory with the same backend POM.

The verified source fingerprint is `ebb695c7a2c6788b1471e8d67e87dd378147dfbc4dcecc2fab5e266db0a61afd` across 459 source and configuration files. Hosted CI and review, deployment, production load, backup/restore and launch qualification remain open.
