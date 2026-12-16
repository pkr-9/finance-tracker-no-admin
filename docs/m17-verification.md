# M17 verification — notifications, support and public guidance

Verification date: 3 December 2026 (Asia/Kolkata). Scope: M17 in the [implementation plan](implementation-plan.md#m17--notifications-support-and-public-guidance). The [notification guide](notifications.md) and [support runbook](support-operations.md) are the implementation handoff. The earlier [preference checkpoint](m17-preferences-verification.md) remains historical evidence, not the module completion record.

## Source and repository

Implementation commit: `eae6477a07bd250c512b83996ada7fc2b6d345b3`; compatibility and timezone fixture corrections: `c4151c28f8d3e176199086673aea9b5cb60ee2cb`. Review: [PR #29](https://github.com/pkr-9/personal-finance-tracker/pull/29), based on the accepted M16/security baseline `025558f2bdb0b0ef3babc4d7597c4698d6982542`.

All four hosted workflows passed on `c4151c2`: [backend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46991703257), [frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46991702903), [contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46991702979), and [security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/46991703139). Final documentation changes are checked again on the PR before merge; GitHub records that final-head result and merged revision.

Local Maven validation uses `.artifacts/m17-verification`, an isolated copy of the backend source and POM. A SHA-256 manifest confirms all 327 source/POM files match the implementation tree. The separate runtime build contains the final production source. V17's preference migration is preserved from its committed checkpoint; new schema changes use V17.1 and V17.2. No dependency versions were changed by the M17 implementation.

SHA-256 checks against the pre-existing preservation manifest confirm that `.classpath`, `.project`, `.factorypath`, the portfolio `financetracker.json`, and `open_prs.json` are unchanged. They are excluded from this module's commits.

## Backend acceptance

The complete suite covers unit rules, architecture boundaries, PostgreSQL transactions/recovery, real local providers and all prior financial workflows. The first full run found an outdated service-info frontend version assertion and a recurring fixture using the database session date for a UTC rule. Both assertions/fixtures were corrected; production authorization/calendar behavior was unchanged. The UTC due date is now derived from the test clock, so the fixture works when India and UTC have different dates.

The M17 integration cases cover:

- Preference validation, strict ETags, concurrent updates, identity state and independent optional channels; essential mail remains enabled.
- Actual domain source resolvers, terminal import/export outbox atomicity, invoice due deduplication, current financial-state checks and generic shared messages.
- Recipient/source/version deduplication, actor exclusion, late membership, removal/rejoin suppression, signed pagination, unread filtering and authorized idempotent read replay.
- DST gap/overlap rules, local-time scheduling, minimum 24-hour spacing, timezone edits, empty/stale candidates, revoked recipients, opt-out/read suppression and the 24-hour send window.
- Stable digest delivery identifiers, persisted uncertain attempts/retries, invalid provider identifiers, essential-mail priority and shared aggregate/optional quotas. Provider acceptance is never asserted as delivery.
- Identity-before-job locking, including a concurrent lock-order regression matching deletion contributors.
- Encrypted support intake, HMAC rate limits, forwarded-address spoof resistance, global/queue capacity, restricted operator permissions, audit attribution, legal state transitions and bounded retention/purge.
- Account archive additions, stale-source redaction, size bounds and DELETING-state prerequisites for private purge contributors.

The complete hosted run passed **142 unit/architecture + 230 integration tests (372 total)** and all **fourteen coverage gates**. Locally, the complete run was followed by a successful correction run of all 142 unit/architecture tests and 47 M17/platform integration cases, retaining the other successful suite reports and coverage. Final notification coverage is **99.19% lines / 86.14% branches**; support is **90.09% / 84.13%**. Each requires at least 80% line and branch coverage; existing module thresholds remain intact. The local verification log is `.artifacts/m17-backend-recheck.log`; the complete exact-commit hosted run independently confirms all suites together.

## Frontend, contracts and security

Frontend lint, TypeScript checks, 91 unit tests, the bundle-tooling test, production build and asset budgets passed. All 14 new notification/support browser cases passed on desktop and mobile. The first expanded browser run passed 178/182; four old shell assertions still expected the retired Help labels. After correcting those selectors, all 16 shell cases passed. The hosted frontend workflows on `eae6477` and `c4151c2` passed the 182-case suite. The `c4151c2` run reported 181 first-attempt passes and one successful mobile retry: the stale-preference test changed its mock state while the request was still pending. The fixture now waits for the explicit reload/error UI before changing the mock response. All six local repetitions (three desktop, three mobile) passed without retries; final-head CI verifies the corrected test with the complete suite. Browser checks include keyboard/focus behavior, automated accessibility checks, unread/read flows, stale preference versions, sign-out/cache clearing and support validation/receipt behavior. Desktop/mobile notification screenshots were visually inspected for layout and overflow.

Final local build measurements (gzip bytes): initial JavaScript 139,190; initial CSS 2,649; initial resources 142,649. Limits are 256,000 / 51,200 / 512,000 bytes respectively; every lazy route is below its 204,800-byte budget. These are build-size measurements, not public-network performance claims.

Generated OpenAPI and TypeScript contain 144 implemented operations, with frontend compatibility 0.17.0/0.16.0. The separate approved design inventory contains 142 planned operation identifiers. The pinned `oasdiff` comparison against `025558f` reported zero breaking changes. Documentation links, module/API ownership checks and root script tests passed.

The refreshed npm audit reports zero high/critical findings and seven existing moderate development-tool findings. The backend OSV audit reports zero findings across 183 packages. The source-only Trivy scan found no secrets; unrelated local JSON/IDE files, generated output and local secret directories were excluded. Hosted security checks also passed on the implementation and fixture-correction commits. These are dated audit results, not a guarantee against future advisories.

## Packaged application and operator exercise

The packaged final-production-source JAR ran against a new uniquely named synthetic PostgreSQL database, local Mailpit and local encrypted object storage. The existing local data volumes and secrets were preserved. Through the HTTP API, the exercise:

1. Registered a synthetic account, received the real local verification email, verified the account and established a session using the deployed cookie/CSRF flow.
2. Enabled the digest, created a personal area/account/budget and recorded an expense crossing its threshold. The committed event produced an inbox notice and a real local SMTP digest. Private transaction text and bearer tokens were absent from the message.
3. Marked the notice read twice with one command key and observed the same read timestamp.
4. Submitted a support request, reauthenticated, generated and downloaded a 30-file account ZIP. It included the five M17 CSV files, the requester's support text and the accepted digest record.
5. Invoked the packaged standalone support entry point with a new named, non-superuser restricted login and the dedicated support key. `list`, `show`, `ack` and `resolve` succeeded; audit records attributed VIEWED/ACKNOWLEDGED/RESOLVED to that login. Permission checks denied identity and financial table access. The login was disabled afterwards.

The CLI recorded synthetic workflow state; it did not send an acknowledgment to an external mailbox. Mailpit has no external relay. The packaged API and compose services were stopped afterwards, preserving volumes. Safe local evidence is in `.artifacts/m17-packaged-evidence.json`; diagnostic logs, synthetic decrypted output and source manifests remain ignored local artifacts.

## Requirement and next-module boundary

M17 supplies FR-25 notifications, FR-41/42 guidance/support, FR-44 service truth, the delivery portion of FR-20, and support/quota portions of NFR-13/18. Required interfaces and all 13 domain event types are documented in the notification event matrix. The restricted operator procedure is executable and tested.

M18 must assemble `NotificationRetention` and `SupportRetention` with other contributors, invoke them only after identity enters DELETING, orchestrate retries/deadlines and shared-data handling, and implement suppression manifests/restore reconciliation. M17's bounded contributor methods do not constitute a completed account-deletion workflow.

Public policies remain explicitly versioned synthetic-development preview text (`local-preview-2026-12-02`). Production operators/providers, deletion and backup proof, public policy approval, deployment and controlled launch remain M18–M22 gates. No public deployment, guaranteed email delivery, legal/tax compliance or staffed response service is claimed by these tests.
