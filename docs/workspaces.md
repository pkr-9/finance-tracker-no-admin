# Workspaces and membership handoff (M05)

Status: implementation and local verification complete, 3 November 2026; IN_REVIEW pending hosted CI. See [M05 verification](m05-verification.md), the [module register](module-status.md) and [M05 plan](implementation-plan.md#m05--workspaces-roles-and-membership-setup).

## Ownership and limits

M05 adds 14 operations: WS-LIST/CREATE/GET/UPDATE, MEMBER-LIST, five INVITE operations, OWNER-TRANSFER and three DEPENDENT operations. Workspaces are PERSONAL, FREELANCE or HOUSEHOLD; INR is fixed. One adult can own one active personal area, one active freelance area and belong to three nonclosed households. Household limits are ten adults and ten active dependent aliases. Personal/freelance areas admit only their owner.

Pending, unexpired invitations reserve adult places. Creation locks the owner's identity and household before checking active members plus pending invitations. Acceptance locks the accepting identity before the household, checks their verified email and three-household limit, and commits membership, adult participant, token consumption, audit, outbox and receipt together. The actor lock serializes concurrent invitations accepted into different households. Expired invitations stop reserving places. Reissue creates a new invitation and secret.

Flyway V5 creates `workspaces`, `memberships`, `participants`, `invitations` and `invitation_mail`, and adds the workspace foreign key to command receipts. Partial unique indexes protect private-area uniqueness and the single active owner. A deferred owner-membership foreign key plus constraint triggers require the workspace's designated owner to have an active OWNER membership at transaction commit. Ownership transfer changes both memberships and the workspace atomically.

Dependent aliases contain no login, birth date, contact information or documents. Their responsible adult must be active in the same household. Composite foreign keys prevent cross-household references. Archiving preserves the participant row while excluding it from future choices. M11 must snapshot the responsible adult into financial entries; changing a current responsibility must never rewrite historical obligations.

## Reusable backend contracts

`WorkspaceAccess` and `ParticipantLookup` are application ports implemented by `WorkspaceService`. Call them **inside a business transaction**; they reauthorize the UUID actor through M04 and lock identity → workspace before domain resources. `requireMember` allows authorized reads, `requireWritable` also rejects closing/closed areas, and `requireOwner` requires an active owner and writable area. `ParticipantLookup.requireActive` checks scope and activity. M06 should use the writable grant and the same workspace lock before enforcing the twenty-account cap.

An inaccessible workspace/resource returns 404. An active member attempting owner actions receives 403. Member responses contain adult UUIDs/display names/roles and dependent aliases/responsibility, without email addresses. They never expose another member's private workspace or account IDs.

Command POSTs use M02 `CommandExecutor` and `RequestCommand`: UUID idempotency key, digest of the bounded exact JSON bytes plus method/path/If-Match, and an authorization callback executed again for every replay. The receipt contains only a resource reference, not a cached contact/token response. Result reads reauthorize after commit. Owner transfer also requires recent password confirmation and the workspace ETag. After transfer, an old owner cannot replay an owner-only command to recover private owner data. A successful acceptance can replay with the same key while its email and active membership still authorize it; a new key cannot reuse the consumed link.

PATCH/DELETE use ETags. A stale edit returns 412; an omitted precondition returns 428. Workspace timezone changes affect future scheduling; existing financial dates are unchanged. The list of active areas is bounded to five; active members/dependents to ten each. Invitation history uses signed actor/workspace-bound UUID cursors, default 50/max 100. `Members` has `{adults,dependents,nextCursor:null}`; invitation pages have `{items,nextCursor}`. No membership exit or closure endpoint is exposed yet.

`FinancialExitPolicy` returns blockers for outstanding balances, open settlements and dependent responsibility. M12 implements departure, owner removal and the requester's pre-exit statement. Both the membership change and private funding detachment commit in the same transaction. See the [settlement guide](settlements.md). M18 owns closure and retention orchestration.

## Invitations and delivery

Invitations last seven days. Thirty-two random bytes become a 43-character base64url token; only its SHA-256 digest is kept in the invitation row. The recipient email has a domain-separated HMAC for matching and an AES-256-GCM encrypted value bound to the invitation UUID. Lists reveal that email only to the current owner. Neither invitation creation nor list responses return the token.

`INVITATION_MAIL` jobs store only the invitation UUID. An encrypted envelope permits after-commit delivery through M02's email port. Provider calls happen outside business transactions; short transactions validate the fenced job lease. Sent, revoked, consumed and expired envelopes are cleared. Provider delivery uses the stable invitation UUID as its idempotency key; SMTP may deliver a duplicate after an uncertain timeout, but that does not permit duplicate acceptance. A delivery already in flight during revocation may reach the recipient; the server still rejects the revoked link.

Invitation creation has an actor daily quota and a shared invitation-address one-minute cooldown, in addition to identity request limits and the provider's daily email quota. Resolve is separately bounded. Expired contact ciphertext is removed thirty days after invitation expiry. Non-financial record purge and privacy orchestration remain M18. M19 must document HMAC-key rotation as invalidating pending address matches and retain encryption key versions until retained ciphertext expires.

Links use `/join-household#token=...`; fragments are copied to component memory and removed from history. Reviewing and accepting are explicit POST actions. A verified account's email must match before preview or acceptance. Anonymous/unverified visitors are told to sign in/verify and reopen the email link; no secret is persisted to continue a sign-in flow. Initial session bootstrap preserves the public link component; later identity transitions still clear it.

## Frontend and next consumers

Routes are `/areas` (also `/onboarding`), `/w/:workspaceId/settings` and `/join-household`. The chooser offers existing areas and setup. A selected area is held only in memory and always displays its name plus a private/shared label. Deep links are checked against WS-LIST and again by the backend. Owner controls include settings, invitations, dependent aliases and ownership transfer; members see shared membership information only.

All requests use the single generated-type RTK Query transport. Keys/tags include actor and workspace UUIDs. `workspaceChanged` clears query/mutation caches, aborts in-flight requests, discards CSRF and increments the presentation epoch to unmount forms. Generation guards reject late old-area responses. It preserves the authenticated identity and does not broadcast a logout to other tabs. Session loss clears the selected area too. Passive expiry checks are rescheduled on presentation changes so an area switch cannot falsely sign out the user.

`ActionForm` captures a command key/body on submission. An uncertain POST freezes its fields and offers a retry of the same intent. Rejected requests can be edited. ETag conflicts preserve the draft until explicit reload. Ownership transfer uses recent password confirmation, an existing adult member selection and explicit acknowledgment.

M05 introduced frontend 0.5.0 and WORKSPACES. M06 advances to 0.6.0 and adds [accounts/categories](ledger.md). Transactions, shared balances, departure and deletion remain future modules.

## Current verification

The [evidence record](m05-verification.md) reports 114 backend tests, 66 frontend unit/component tests, one packaging test, 38 desktop/mobile browser tests and a passing real two-account household workflow through the packaged API and Mailpit. Coverage, contracts, asset budgets and security checks pass within the documented scope. Hosted CI remains outstanding.

## Repeating the live local check

Start pinned local services with `infra/init-local.ps1` and `docker compose -f infra/compose.dev.yml up -d --wait`. Create a separate database named `finance_m05_smoke` using the local `finance_local` PostgreSQL role; preserve existing databases. Start the packaged backend with the `local` profile, the documented local secret directory and the explicit datasource override `jdbc:postgresql://127.0.0.1:54329/finance_m05_smoke`. Serve the compiled frontend at `http://localhost:5173`, using the local runtime configuration for port 8080.

From the frontend directory, set `PFT_LOCAL_WORKSPACE_SMOKE=1` and run `node scripts/workspace-live-smoke.mjs`. It creates two synthetic adults, verifies local mail, exercises household sharing and transfers ownership. Output goes to `.artifacts/m05-live-smoke.json` and a synthetic household screenshot. Repeat runs consume real local registration/mail quotas; do not bypass the controls. Stop only the task-owned preview/backend processes and Compose services afterward; preserve volumes. Never point this script at real user data.

The minimal M06 read set is this guide, M05 status/evidence, V5 migration, the three application ports, `WorkspaceService.access`, the shared command/ETag contract, workspace state/query tags, and the M06 plan. Preserve M20 legacy conversion fixtures. Use synthetic accounts only until the public policies and launch gates are complete.
