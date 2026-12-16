# M11 verification evidence

Local verification completed on 16 November 2026. M11 covers shared purchases, allocations, private funding and joint funds, including their effects on the ledger, reports, budgets and recurring purchases. See the [household handoff](household.md).

## Source and scope

M10 prerequisite fingerprint matched `529d43dc86f78a023c0a9b5cf55bd67f0b63301cfcdd8c8c2392784cebf48240` (414 source/configuration files). M01–M09 remain committed at `1903eb1`; M10/M11 changes are uncommitted. The combined M10/M11 working tree has fingerprint `12280ca4a5a871fea83d00eed540960bba96dc6aef0bc8a51e2d7c78119145d2` across 445 source/configuration files. No commit or push was performed.

## Executed checks

| Check | Observed result |
| --- | --- |
| Final full backend regression | **230/230 tests passed in one Maven verify** (86 unit/architecture and 144 integration), with zero skips. All ten JaCoCo checks passed on fresh execution data. The isolated backend's generated OpenAPI matched the repository snapshot after removing the environment-specific server URL. Full log in `.artifacts/m11-backend-isolated.log` |
| Earlier full backend attempt | 227 tests executed with two transaction status assertion failures. The repaired private-area participant filter returns HTTP 400. A malformed shared-refund payload returns 400 and a valid shared payload sent to an ordinary refund endpoint returns 409 |
| Corrected transaction/recurrence verification | 30 math/architecture checks and 33 integration tests pass: 12 TransactionsIT, 16 RecurringIT, five LegacyApiIT. This run reached coverage gates; household data from recompiled classes was stale, requiring the final household run |
| Household integration follow-up | 14 real PostgreSQL scenarios pass, including null-row validation, immutable data, deferred append guards, full residual refunds and contributor funding; the final targeted Maven verify passed all 27 tests (seven math, 14 household integration, five API and one service-info) and all coverage gates |
| Frontend unit | 84 tests / 20 files pass; 274/278 lines (98.56%), 352/385 branches (91.42%); existing thresholds retained |
| Browser regression | **120/120 desktop and mobile tests passed** against the final production build, including purchase previews, revision labels, and unlink retries. The initial run had six fixture locator failures. After repairing the locators, all 46 focused household, recurrence and shell checks also passed. Full log in `.artifacts/m11-browser-release.log` |
| Frontend build | The production build, TypeScript, lint and bundle checks pass with the final generated types and revision/refund labels. Initial gzip JS is 137,105 bytes, CSS 2,608 bytes, and total resources 140,522 bytes. The largest lazy route is 28,968 bytes (recurring rule details) |
| Packaging/tooling | One packaging test; nine repository tooling tests, including exact transition matching and expiry; documentation links/ownership, actionlint and whitespace checks pass at recorded checkpoints |
| Contract | 83 implemented operations, 142 planned operations with one owner each. The regenerated contract has 15 documented findings compared with the M10 snapshot and two compared with committed HEAD. Both checks report zero unexpected errors. See transition detail below |
| Dependency audits | OSV checks 180 Maven components: zero findings. npm reports ten moderate findings, all in development-only ESLint tooling; zero high/critical. No dependency version was added or upgraded |
| Secret scan | Trivy reports zero secrets in scanned source; dependency caches, synthetic artifacts and local secrets excluded |
| Packaged local workflow | Passed all 12 recorded workflow checks with separate frontend and packaged API processes, PostgreSQL and Mailpit. See `.artifacts/m11-live-smoke.json`. Desktop/mobile screenshots were inspected |

Raw logs use `.artifacts/m11-*`. The funding-cap fixture first reached the HTTP rate limit before its 20-link assertion. Advancing its synthetic clock between requests let it exercise the persistent cap with production throttling enabled. An earlier full run on 14 November stopped during household testing. On 16 November another build rewrote the workspace's compiled classes while Maven was testing. For the successful isolated run, each backend source, test, resource and the POM was compared by SHA-256 before Maven compiled into a fresh directory. Find its test reports, coverage and generated OpenAPI in `.artifacts/m11-isolated-20261116/target`. Maven skipped SBOM generation in offline mode. The earlier verified build generated the 180-component SBOM used by the dependency audit.

The final focused backend run is in `.artifacts/m11-backend-final.log`. JaCoCo covers 383/384 household lines (99.74%) and 279/332 branches (84.04%). Split math covers 78/80 branches (97.50%). The final generated schema describes nullable template notes, payer identifiers, optional share amounts/percentages and shared allocations, as well as integer schedule fields. Both the drift check and the frontend type generation pass.

The packaged workflow used a ₹1,200 purchase funded equally from joint cash and one adult. Two adults each consumed ₹600. The owner was owed ₹300, the joint account fell from ₹2,000 to ₹1,400 and the budget recorded ₹1,200. Linking the owner's existing ₹600 payment preserved the private bank balance of ₹400. A correction detached the private link. A ₹100 refund reduced consumption to ₹1,100. A ₹50 contribution and a tracked ₹25 allowance changed account positions. The final consumption total was still ₹1,100.

The screenshots captured the packaged workflow before the final wording adjustment. A title-only correction displayed a ₹0 change for each adult. Saved revisions now label this as a revision change, and refunds identify who received money and whose spending decreased. The regression suite distinguishes the preview and saved-revision headings. At final cleanup verification the recorded API/frontend processes were absent and all three development Compose containers were stopped. The synthetic database and volumes were retained.

## Financial, security and interface evidence

- Seven split-math tests cover canonical UUID tie order across the signed boundary, equal/exact/percentage modes, zero and maximum amounts, joint/member separation, dependent responsibility, invalid shapes and 1,000 deterministic generated allocation cases.
- Shared HTTP fixtures use real sessions, Origin/CSRF and PostgreSQL. Stranger/wrong-area references, unauthorized authors, archived participants, wrong categories/dates, missing/stale ETags, invalid splits and refund limits are rejected.
- Mixed ₹600 adult/₹600 joint funding yields ₹1,200 household consumption and +₹400/−₹200/−₹200 obligations. Personal shares and household budgets agree without a second private debit.
- Existing private expense linkage preserves the cash position and removes ordinary private consumption; unlink retains the funding classification until an explicit transaction correction. Same-key replay, unique private-event references, own-payer limits and 20-link cap are covered. Another member cannot read or unlink these bridges.
- Shared detail, history, balances and reports contain no private area/account/event/link identifiers or private account names. Shared corrections detach bridges consistently while preserving private cash and historical responsible-adult snapshots.
- Partial refunds recalculate residual obligations, return joint money to the original account, and cap each payer/share. Full paise refunds clear every obligation. Refund voids run in reverse creation order; purchase void restores joint cash/consumption without erasing history.
- Contributions and tracked allowances produce funding/transfer only; untracked allowances consume once. Owner/member policy and private contributor linkage are tested.
- Same-key concurrent creation produces one event. Injected HOUSEHOLD_CHANGED outbox failure rolls back money, obligations and receipt. Shared recurring posting/reset/link preserves exactly one actual purchase; no plan automatically changes money.
- PostgreSQL rejects allocation mutation and unbalanced payer/obligation/posting appends even without a financial-event update. These checks complement application authorization; they do not qualify production SQL access or arbitrary database-administrator behavior.
- Browser checks include axe WCAG scans and overflow on desktop/mobile, explicit preview/sharing acknowledgement, frozen unknown-save body/key/version/target, stale draft/reload behavior, own funding/unlink, refunds/void, permissions, shared recurrence and readable allocation history.

SPLIT-01–04 and SPLIT-08–10 have local evidence. SPLIT-05–07 require M12's two-party settlements and reversals. M17 notifications, M18 purge, M19 load/deployment/recovery and M21–M22 release/launch remain separate work.

## Contract transition and release boundary

Raw oasdiff identifies nine shared recurrence response-union additions, four corrections of schedule number schemas to integer, and two required fields inside the previously unsupported shared-refund object. The API still accepts ordinary refunds and BASIC recurrence; tests verify those existing workflows. This is not a claim of zero breaking-schema findings.

The [contract policy](api-contracts.md#m11-pre-launch-schema-transition) records the exact 15 findings. CI accepts them only when moving from a baseline without HOUSE-BALANCES to the M11 contract at frontend release 0.11.0. Matching includes ID, method, operation ID, path, complete text and fingerprint. It expires after the M11 baseline or another release, and all other errors fail. The original pre-v1 retirement allowance is unchanged. The service advertises 0.11.0 as its compatible development frontend; earlier clients are not claimed to understand shared templates. Hosted CI/review must review this deliberate pre-launch transition.

## Reproduction and remaining qualification

Use the pinned development toolchain. Backend full command is Maven `verify`; final focused verification covers HouseholdMathTest, HouseholdIT, LegacyApiIT and PlatformIT's service-info case. Preceding corrected transaction/recurrence run covers ArchitectureTest, TransactionsIT and RecurringIT. JaCoCo aggregate coverage must use execution data matching current class files; no threshold was lowered.

Frontend: `test:unit -- --maxWorkers=1 --pool=threads --isolate`, `test:e2e`, lint, build, test:tooling and check:bundle. Export/check contracts with `node scripts/contracts.mjs`, generate types with `contracts:types`, and run the pinned oasdiff JSON output through `scripts/contract-changes.mjs`. Repository tests include `scripts/contract-changes.test.mjs`.

`finance-tracker-react/scripts/household-live-smoke.mjs` requires `PFT_LOCAL_HOUSEHOLD_SMOKE=1`, local packaged API at 8080 (management readiness 9090), frontend at 5173, Mailpit/providers and the isolated synthetic `finance_m11_smoke` database. It creates synthetic adults and exercises invitation, mixed shared purchase, private funding, correction, refund, contribution and tracked allowance through the real frontend/API. Artifacts use `.artifacts/m11-live-*`. All local volumes must be preserved during cleanup.

Hosted CI/review, public deployment, real-data ownership/migration, load/lock-contention, backup/restore and launch readiness remain unverified. Local correctness evidence cannot substitute for those gates.
