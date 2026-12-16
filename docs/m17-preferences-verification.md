# M17 preference foundation verification

2 December 2026. **M17 remains IN_PROGRESS.** This record covers the preference foundation only, on `codex/m17-notifications-support`, based on merged M16 plus the verified security fix at `025558f`. It is not acceptance evidence for notification delivery, support or the complete module.

Implementation checkpoint `fa0f7f18693811b0ccb4a44b96189baf9b14c5d5` is preserved in [draft PR #29](https://github.com/pkr-9/personal-finance-tracker/pull/29). The follow-up checkpoint-record commit changes documentation only. Full hosted results are tracked on that PR and are not substituted for the explicitly scoped local results below.

## Implemented scope

- `PREF-GET` and `PREF-UPDATE`, migration V17 and generated OpenAPI/frontend types.
- Actor-scoped persisted defaults, optional email off by default, independent essential security messages and a stable timezone copied from the initial profile.
- Strict time/zone validation, CSRF/Origin and verified-session checks, optimistic concurrency and atomic audit rollback.
- A guarded, repeatable preference purge contributor for M18; no scheduled delivery, notification frontend or public capability is enabled.
- Three architecture rules and an additional 80% line/branch coverage gate for the notification module. Existing coverage thresholds are unchanged.

The [notification guide](notifications.md) is the contract and continuation read set. V17 is an additive migration; subsequent M17 tables need new migrations rather than changing this checksum.

## Executed checks

| Check | Evidence |
| --- | --- |
| Source identity | 291 source/POM files match the isolated verification copy; zero mismatches in `.artifacts/m17-source-copy.json` |
| Unit/architecture | 132 tests passed, no failures/errors/skips; includes 19 time/zone cases and the new architecture rules. `.artifacts/m17-preferences-final.log` and isolated Surefire XML |
| Legacy/API and migration | Five `LegacyApiIT` cases and the clean-install/restart `PlatformIT` case passed; schema version 17 is validated without repeated migrations |
| Preference integration / coverage | Final corrected six-case PostgreSQL run passed with no failures/errors/skips. Notification coverage: 68/69 lines (98.55%) and 36/38 branches (94.74%); the 80% gate passed. `.artifacts/m17-preferences-accepted.log` and isolated JaCoCo XML |
| API compatibility | 141 implemented operations; generated snapshot and TypeScript agree. Pinned oasdiff reports `[]` against merged main; `.artifacts/m17-api-changes.json` |
| Frontend | Clean install, lint/typecheck passed. Local unit run: 90 passed and one legacy login case hit its five-second timeout under load; that unchanged test passed in isolation with the normal timeout. Tooling, production build and asset budgets passed after generating types. No frontend runtime/UI change |
| Asset budget | Initial JavaScript 139,027 gzip bytes, CSS 2,608 bytes, total initial resources 142,445 bytes; within configured limits |
| Repository tooling | Ten contract/audit-helper tests passed. Documentation links, 23 module specifications and all 142 planned API owners validated |

The accepted frontend full-suite result for the dependency-only fix is the hosted PR #28 run: frontend, backend, contracts/docs and security all passed, as did the subsequent main runs at `025558f`. M17's own hosted review is separate and follows its first checkpoint push. No full M17 completion or production-load result is claimed here.

## Findings resolved during verification

The first startup test caught a final `@Repository` class that Spring could not proxy. The JDBC adapter now follows the existing non-final repository pattern. A deletion fixture initially expected the profile endpoint's 401 behavior; the existing verified-route guard returns `403 ACTION_FORBIDDEN` for the revoked request. The corrected test checks that exact denial and then verifies that `/auth/session` returns 401, before testing repeated cleanup and preservation of another user's row.

An interrupted test run has no accepted result. The next attempt could not start because Docker was stopped; the local engine was restarted before the final targeted run. Neither attempt is counted as passing evidence. Application security behavior and test timeouts were not weakened to resolve these findings.

## Reproduction and remaining work

Use the pinned Java 21/Maven toolchain, synthetic Testcontainers PostgreSQL and `application-test.yml`. The normal hosted command remains `./mvnw -B -ntp verify`. For the targeted foundation run, compile tests and run `NotificationPreferencesIT`, `LegacyApiIT` and `PlatformIT#migrationsStartOnEmptyDatabaseAndValidateOnRestart`; the notification gate is `jacoco:check@notification-coverage-gate` after unit/integration coverage and `jacoco:report`.

At this historical checkpoint, the complete M17 event/read/digest pipeline, frontend, support/operator workflow, public guidance, account-archive integration and broader privacy retention remained open. The [completed M17 handoff](module-status.md#m17--implementation-and-verification-handoff) and [full verification record](m17-verification.md) now supersede those remaining-work notes. Preserve unrelated IDE metadata, `open_prs.json` and `financetracker.json`.
