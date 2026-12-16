# Personal Finance Tracker

**One login for personal money, shared expenses and freelance work.** A person can record a grocery purchase, settle a household bill and track a client payment while keeping private accounts out of the household view.

The first release is designed for adults tracking money in India. It uses INR, supports manual entry and CSV statements, and is intended to be free. Automatic bank synchronization, sending money, issuing invoices and calculating statutory tax are outside this release. The ₹4,000 monthly operating budget is a planning limit. Actual costs still need verification.

**Status on 13 December 2026** — The application has passed an integrated local workload using synthetic records. Public registration is on hold. No live service, customer count or production uptime is claimed.

## Three questions the product answers

These examples come from the [local financial journeys](m21-verification.md#cross-feature-results).

| User question | What the user does | What the numbers show |
| --- | --- | --- |
| Did I count my card payment twice? | Record ₹750.25 of groceries and a ₹1,000 card purchase. Transfer ₹2,000 to a wallet and pay off the card. | Spending is ₹1,750.25. Moving money between accounts and repaying the card add no spending. |
| Who still owes money for the groceries? | Three adults share a ₹1,200 purchase. One adult pays ₹600, the joint fund pays ₹600. A member proposes a ₹200 settlement. | The three positions stay at +₹400, −₹200 and −₹200 until the other party confirms. They then become +₹200, zero and −₹200. Private account details stay private. |
| Why is a ₹10,000 invoice paid when only ₹9,000 arrived? | Allocate a ₹9,000 receipt and record ₹1,000 of tax deducted at source. | The client owes zero. Cash income is ₹9,000. Repeating the same confirmation leaves one receipt. |

## What else is implemented

- **Plan and review.** Track accounts, categories, budgets, recurring commitments, refunds and reconciliations. Compare what was expected with what actually happened.
- **Share selectively.** Invite adults, split costs across multiple payers and beneficiaries, manage allowances and joint funds, and retain a history of corrections and settlements.
- **Manage freelance records.** Track clients, existing invoices, partial payments, business use, reimbursements and equipment. The planning worksheet uses the user's own tax estimate.
- **Import and take data away.** Map CSV columns, preview and review possible duplicates, confirm selected rows, and review the effects of undoing an import. Request scoped exports or an account archive.
- **Control access.** Verify email, revoke sessions, manage reminders, contact support and request deletion. Shared history has different retention rules from private data.

## How it works

A React and TypeScript website calls a separately deployable Spring Boot API. PostgreSQL holds financial history, sessions and background work. One backend application keeps related financial changes in the same database transaction. This simplifies recovery and limits operating costs for a small launch. It also makes database performance and recovery from host loss important release risks.

Consider a lost network response after saving a purchase. The browser keeps the original request identifier. Retrying that same request lets the server find the existing result. A local test deliberately lost the response for a ₹13.57 purchase and found one debit after retrying.

## What testing established

| Local check | Result | Limit of the result |
| --- | --- | --- |
| 20 simultaneous simulated users | 27,981 actions over a 30-minute mixed workload, one-minute burst and two-hour endurance test. Zero unexpected errors and all financial totals matched. | One machine and synthetic data. |
| Large ledgers | An earlier run had 17 failed searches. After correcting the database query, all 494 repeated common-title searches completed. | The largest tested areas held 10,000 events each. |
| CSV import | A 5 MiB file reached preview in 3.865 seconds. Confirmation took 260.447 seconds and yielded 2,000 distinct transactions even after a retry. | Preview and completed posting are separate milestones. |
| Rollback and recovery | The frontend and API were rolled back separately. Restoring an encrypted backup retained 31,836 events and excluded a subsequently deleted user and old sessions. | The restore used the same host. Recovery after losing that host is unverified. |

The evidence includes [earlier failures and the final run](m21-scale.md#final-local-workload-on-13-december). Before launch, the team still needs real-user trials, assistive technology and physical-device checks, financial and access reviews, independent hosted recovery, and provider and cost evidence. See the [release decision](m21-release-review.md) for the full list.

For more detail, continue with the [requirements](product-requirements.md), [technical walkthrough](system-walkthrough.md) or [documentation index](README.md).
