# API contracts

The [OpenAPI snapshot](../contracts/openapi.json) contains **148 implemented v1 operations**. M18 adds PRIVACY-PREVIEW, PRIVACY-DELETE, PRIVACY-STATUS and WS-CLOSE to M17's 144. The [privacy guide](privacy-retention.md) describes deletion, closure and restore suppression. The [notification guide](notifications.md) describes the complete behavior and [support operations](support-operations.md) documents the restricted operator workflow. The backend integration suite exports this contract from an isolated PostgreSQL application. The snapshot removes environment-specific server URLs and normalizes JSON Schema type unions for repeatable exports.

The API advertises frontend **0.18.0 and 0.17.0**, with PRIVACY, NOTIFICATIONS, SUPPORT, PUBLIC_GUIDANCE, EXPORTS, IMPORTS, FREELANCE_BUSINESS and the existing capabilities. M18 is additive to M17; versions older than 0.17.0 remain unsupported. See the [export guide](exports.md) and [import guide](imports.md). The matching receipt editor preserves reimbursement allocations; an older editor cannot safely replace them. See the [M14 handoff](freelance-business.md). The `FREELANCE_RECEIVABLES` capability covers invoice tracking, receipt allocation and recorded withholding. The [receivables guide](freelance-receivables.md) explains the workflows. Writes use authenticated cookie sessions, CSRF and an exact Origin. Workspace and financial command POSTs require idempotency keys. Edits and transitions require the documented ETags. A settlement confirmation uses the settlement ETag, a reversal decision uses the reversal ETag, and departure or removal uses the target membership ETag. Transaction and reconciliation previews are read-only. Refund creation serializes the remaining-amount check. Opening corrections and reconciliation use the account ETag. Money is a decimal string. See the [settlement workflow](settlements.md).

The [planned operations](../contracts/planned-operations.json) form a separate 144-operation design inventory. The [four additional reads](m21-coverage.md#additional-reads) cover receipt listing, receipt detail, business classification and business history. The `planned` labels are not runtime capability flags or completion claims.

After backend verification, run from the repository root:

```sh
node scripts/contracts.mjs --write
npm --prefix finance-tracker-react run contracts:types
node scripts/contracts.mjs
```

Review the snapshot and generated `src/api/generated/schema.ts` together. Do not hand-edit generated schemas. Identity consumers derive their DTOs from these types and narrow required response fields.

M04 deliberately retires the pre-v1 JWT/profile/financial HTTP boundary. Those endpoints cannot safely share the UUID session principal with legacy username-based authorization. M20 removed the old runtime and preserved [synthetic fixtures](legacy-fixtures.md) for conversion checks. There is no public deployment or compatibility promise recorded for the legacy runtime.

`retired-legacy-paths.json` is the exact 15-path allowance for this planned transition: 14 pre-v1 API paths and the legacy root welcome route. Contract CI removes only these paths from the previous comparison snapshot, then still rejects breaking changes to v1 or any unlisted path. The helper rejects attempts to put v1 paths in this allowance. It is not a general permission to bypass API compatibility checks. Review the explicit retirement list with M04.

## M11 pre-launch schema transition

M11 introduces the HOUSEHOLD recurrence response variant and a validated shared-refund input. It also corrects CreateRule/UpdateRule interval and day-of-month schema types from string to integer: the running API already required integer JSON. These are **15 explicitly recorded raw oasdiff errors** against the M10 snapshot, not a zero-breaking-change result. The shared-refund object was previously unsupported; ordinary refund requests remain compatible. BASIC recurrence behavior is regression tested.

`prelaunch-m11-changes.json` lists the exact IDs, methods, operation IDs, paths, messages and tool fingerprints. `scripts/contract-changes.mjs` accepts only those exact findings for frontend release 0.11.0, when the previous contract has no household-balances endpoint and the new contract does. The exception automatically stops applying once the comparison base contains M11 or the release changes. Every unlisted error fails CI. Tests alter each matching field and both endpoint/version boundaries to verify this scope. The original M04 legacy retirement helper remains restricted to its pre-v1 paths. Raw findings are retained for review; no path or schema is removed to hide M11 changes.

This is a deliberate development-contract transition within the planned M11 delivery, before recorded public-launch acceptance. At M11 the API advertised frontend **0.11.0 only** for full compatibility; older clients cannot fully interpret shared recurring templates. Review the transition file with M11. See the [independent rollback drill](m21-scale.md#independent-component-rollback-and-reactivation) for the current local evidence. Compatibility on the actual host remains a release check.
