# M06 verification evidence

Date: 3 November 2026. Implementation and local verification complete; IN_REVIEW pending hosted CI/review. These results do not establish public-launch readiness.

The module adds the ledger foundation, eight account/category operations, opening corrections, protected category defaults and scoped frontend screens. See the [ledger handoff](ledger.md) and [module register](module-status.md).

## Verified source

M05's locally verified working tree was the prerequisite; HEAD remained `5b74106` (`M4 done`). M05 changes were preserved. M06 is also uncommitted; no push/deployment was performed.

`node scripts/source-fingerprint.mjs` reports **322 source/configuration files**, with normalized text line endings:

```text
557da02cd040382d41a2aa888c294b24067f008ab1ae43534acf1a43eec89cab
```

The script excludes documentation, secrets, dependencies, generated build output and local evidence. The fingerprint includes the implementation, tests, generated contract/types and runtime configuration; it is not a substitute for a reviewed commit.

## Results

| Check | Observed result |
| --- | --- |
| Backend final `clean verify` | BUILD SUCCESS, 3 November at 22:15 IST; **133 tests**, zero failures/errors/skips: 54 unit/architecture and 79 integration |
| Ledger tests | Five rule tests plus **11 LedgerIT scenarios** using real HTTP sessions and disposable PostgreSQL; no financial probe is shipped in main sources |
| Backend coverage | Ledger **229/229 lines (100%)**, **254/277 branches (91.69%)**; new 80% line/branch gate and all existing platform/identity/workspace/money/legacy gates pass |
| Frontend verification | Zero-warning lint, TypeScript, **66 tests in 12 files**, one packaging test, production build and asset budgets pass |
| Frontend scoped coverage | 229/233 lines (98.28%), 252/285 branches (88.42%), 293/318 statements (92.13%), 60/67 functions (89.55%) |
| Browser regression | **50 passed** on desktop/mobile Chromium, including 12 new account/category scenarios; automated accessibility checks and viewport/storage assertions pass |
| Real packaged workflow | Synthetic registration/verification, private area, card opening, explained opening correction/history, archive/restore and category create/rename all pass against packaged Java API, PostgreSQL and Mailpit |
| Contract compatibility | 41 implemented v1 operations; 142 target operations retain exactly one owner; generated TypeScript compiles; pinned oasdiff reports no breaking changes from the saved M05 contract |
| Security checks | OSV: 180 backend components, no findings; secret scan: zero findings; npm: zero high/critical, 14 existing moderate development-tool findings |
| Repository checks | Root tooling tests, actionlint, documentation links/ownership/toolchain checks, UTF-8 validation and whitespace checks pass |

Frontend coverage is scoped to the configured API/config/state/money/date and retained characterization primitives, not all UI components. Browser tests and the live smoke cover the new screens. Local checks used host process/Docker access; the sandboxed frontend workers stalled before results, so successful frontend evidence is the final host run. No test was skipped or coverage gate reduced.

## Financial and authorization evidence

Tests cover signed/zero openings and card credit/debt; strict decimal strings and calendar boundaries; opening money excluded from report effects; unknown/stale ETags; exact command replay; preserved revision history; multiple corrections and voids reversing only the current effects at their original dates; and atomic failure when the second private transfer leg refers to the wrong area's account.

PostgreSQL rejects cross-workspace references, mutations/deletions of immutable history and invalid reversal amounts. Household members read shared records but cannot configure them; removed members and foreign/private resource IDs lose access. Archived references can remain in corrections but cannot be newly selected. Names/defaults/categories retain identity and type. Two concurrent requests at the nineteenth-account boundary produce one success and one limit conflict. Reservation consumption, conflict, expiry and release are exercised together with the 10,000-event limit. Category arrays stop at 200 rows.

The browser suite verifies decimal-string submission, uncertain-save retry with the original body/key, retained stale drafts with the account ETag, archive/restore, protected defaults, member-only reading, invalid-money rejection before HTTP, and clearing drafts on area changes. The real smoke uses no HTTP API stubs and leaves no financial values in browser persistence. Its desktop screenshot was visually inspected: clear scope, signed card position, amount owed, correction fields and revision history, with no clipped controls.

## Asset measurements

| Asset budget | Gzip bytes | Gate |
| --- | ---: | ---: |
| Initial JavaScript | 134,738 | 256,000 |
| Initial CSS | 2,345 | 51,200 |
| All initial resources | 137,869 | 512,000 |
| Account-detail lazy route closure | 17,970 | 204,800 |
| Account-list lazy route closure | 17,792 | 204,800 |
| Categories lazy route closure | 4,108 | 204,800 |

Lazy closures include their shared dependencies; these values are not independent network totals to add together. Exact decimal formatting is loaded with account routes. Retired legacy modules remain excluded from the shipped bundle.

## Reproduction and remaining acceptance

Use the pinned toolchain in [development](development.md). Run backend `mvnw.cmd -B -ntp clean verify`, frontend `npm run verify` and `npm run test:e2e`. Regenerate/check contracts with `node scripts/contracts.mjs` and the frontend `contracts:types` script. Repeat the real smoke using the isolated-database procedure in the [ledger guide](ledger.md#repeating-the-local-live-check).

Ignored evidence: `.artifacts/m06-backend-verify.log`, `m06-frontend-host-verify.log`, `m06-browser.log`, `m06-live-smoke.json`, `m06-live-account.png`, `m06-backend-audit.json`, `m06-npm-audit.json`, `m06-secret-scan.json`, and `m06-before-openapi.json`. XML/JaCoCo/SBOM outputs are in backend target; frontend coverage/browser/bundle outputs are in their standard ignored directories. The test-owned API/frontend and local Compose services were stopped; volumes and synthetic database were preserved.

The 14 moderate npm findings are the pre-existing minimatch development-tool issues recorded in [M03 evidence](m03-verification.md#dependency-follow-up). M06 adds no dependencies and no audit suppression. Compatible tooling updates remain a prelaunch follow-up. Hosted workflow URLs and a reviewed revision are still required before DONE; production policies, recovery, load/cost measurements, live-data migration and launch qualification remain later gates.
