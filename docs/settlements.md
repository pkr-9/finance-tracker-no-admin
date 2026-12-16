# Household settlements, history and departure

M12 lets two active adults record a payment they made outside Finance Tracker. On the household page, a negative balance means an adult owes money and a positive balance means they are owed money. Either party can propose a payment up to the smaller of those two amounts. A household owner who is outside the payment can see its shared history but cannot decide it.

For example, if B owes ₹200 and A is owed ₹300, either can propose a ₹150 payment from B to A. Their balances stay at −₹200 and +₹300 until the other adult confirms. Confirmation changes them to −₹50 and +₹150. The household's spending, budget and account positions stay the same. If two people try to confirm different ₹150 proposals against the same ₹200 debt, the second confirmation sees only ₹50 outstanding.

## Decisions and financial effects

| Current state | Who can act | Result |
| --- | --- | --- |
| Proposed | Other party | Confirm appends the two signed obligation entries. Dispute saves a shared reason and leaves balances unchanged. |
| Proposed or disputed | Proposer | Cancel with a reason. A corrected payment begins with a new proposal. |
| Confirmed | Either party | Request a reversal with a reason. The request gets its own ID and version. |
| Proposed reversal | Other party | Confirm appends the opposite obligations and marks the settlement reversed. Dispute closes this request and preserves the payment. |
| Reversed or cancelled | Members | Read the record and its history. |

M11 purchases, corrections and refunds continue to adjust obligations independently. A later refund can make a debtor a creditor. It never silently reverses an earlier confirmed payment.

The settlement and reversal commands run inside the existing command receipt transaction. The actor is reauthorized on retry. Mutations lock the workspace before checking party, state, If-Match and both outstanding balances. The ledger records zero household cash postings and zero consumption effects for these two kinds. Settlement and reversal use the existing bounded closure allowance. A funding link, if a party chooses one, links or creates that party's own private outgoing or incoming movement. Reversal and departure detach applicable links and preserve the recorded private cash.

## API and screens

Paths below are relative to `/api/v1/workspaces/{w}`. Writes use authenticated sessions, the existing Origin and CSRF checks, and command keys. Decisions and exits also take the version of the resource being changed.

| Resource | Operations and workflow |
| --- | --- |
| `/household/settlements` | GET pages by status. POST proposes the amount, payment date, parties and optional shared note. |
| `/household/settlements/{id}` | GET returns the settlement, latest reversal request, allowed actions and settlement ETag. |
| `/{id}/confirmation`, `/dispute`, `/cancellation`, `/reversal-requests` under settlements | POST with the settlement ETag. The reversal request returns its own ETag. |
| `/household/settlement-reversals/{id}/decision` | POST CONFIRM or DISPUTE with the **reversal** ETag. |
| `/history` | GET paged revision and membership changes. Private areas require their owner. A household response omits private funding references and invitation addresses. |
| `/my-departure-statement` | GET the requester's balance, membership version, exit blockers and paged changes to their shares and obligations, including dependents assigned to them when the entry was recorded. |
| `/departure`, `/members/{userId}/removal` | POST using the target membership ETag. Removing someone requires ownership, recent password confirmation and a reason. |

The frontend links the household hub to the settlement list and details, area history and departure statement. A saved decision preserves its target, amount, body, command key and version across an uncertain retry. A stale draft requires reloading the saved record. Before departure, a member can explicitly download the pages of their own statement as JSON. An interrupted download produces an error instead of a partial file.

## Membership and reporting boundaries

Departure and removal check the current balance, pending or disputed settlements, pending reversals and active dependent responsibility. The owner must transfer ownership before leaving. After a successful exit, the membership and adult participant are inactive and protected reads reject the former member. Shared history remains available to current members. An authorized reinvitation follows the existing workspace acceptance workflow. Privacy deletion and pseudonymization belong to M18.

The OUTSTANDING report contribution reads signed obligation entries through the report end date. It provides the requester's position separately for each authorized household, independent of actual income, spending and expectations. An account filter excludes household obligations because they cannot be attributed to a single bank account. Freelance invoice receivables belong to M13.

## Handoff

- **Backend.** Start at `SettlementService`, `SettlementStore`, `JdbcSettlementStore`, `SettlementController`, `HouseholdHistoryService` and `SettlementReports`. `FinancialExitPolicy` connects household policy to the workspace membership transaction. `PrivateFundingService` verifies settlement direction and party ownership.
- **Storage.** Flyway V12 adds `settlements`, `settlement_reversals`, `household_changes`, the scoped history view, and database checks on settlement transitions and zero-sum financial effects. Obligation entries and financial revisions remain in the existing immutable ledger.
- **Downstream work.** M15 must use the existing domain commands and reference checks for imported payments. M16 can build authorized server exports from the projections. M17 must recheck current membership before delivering an outbox notification. M18 must include settlement, reversal, audit, participant and private funding dependencies in its purge policy.
- **Verification.** See the [M12 local evidence](m12-verification.md) and [module register](module-status.md).
