# Freelance clients, invoices and receipts

A freelance owner can track what a client owes, record what arrived in the bank, and explain the difference. In **Finance area → Clients**, add the client. In **Invoices**, enter a reference, issue date, due date and INR total. Save as a draft if it is still being prepared. Open invoices appear in receivables. The **Overdue only** filter uses the area's calendar day and a positive unpaid balance. Archiving a client preserves earlier invoices and payments and prevents new invoices for that client until restored.

## Recording a payment

From an open or part-paid invoice, choose **Record or link a receipt**. The **Receipts** page also accepts payments in advance of an invoice.

| What happened | What to enter | Bank and invoice effects |
| --- | --- | --- |
| Cash arrived and has never been entered | Choose **Record new cash received**, the receiving account, payment date and actual amount. | One cash posting and one income effect. Allocate all or part of it. |
| A payment already appears in Transactions | Choose **Link recorded income**. Set the date range and select the posted income entry. | Uses that existing ledger event. Its bank posting and income amount stay unchanged. |
| The client recorded withholding with no cash payment | Choose **Withholding only**, the invoice, amount withheld and withholding date. A reference is optional. | Reduces the receivable and records dated withholding. Creates zero cash postings. |

A receipt may cover several invoices. Enter separate cash and withholding amounts on each row. An invoice's available balance limits their sum. Total allocated cash cannot exceed the payment. Unallocated cash appears as an advance in the receipt list and detail. A ₹10,000 invoice paid with ₹9,000 in cash and ₹1,000 withheld has ₹0 outstanding and adds ₹9,000 to bank income. The user enters the amount withheld from their records.

## Corrections and history

- Invoice references are unique within a client after trimming and case normalization. A draft can open once. An open invoice can receive a signed adjustment with an effective date and reason. Its revised total must remain positive and cover its allocations.
- Use **Replace allocations** on the receipt to change the full distribution. Explain the correction. Its previous allocation rows remain visible in **Allocation history**. Removing all rows releases the payment as an advance. Generic transaction edits and voids are blocked while allocations are active.
- To void an invoice, clear its allocations first and give a reason. Its history and the original cash remain available. Invoices show the current client, reference, status, payments and chronological changes by revision. Client transaction links show ledger entries with current allocations to that client's invoices for the selected date range.
- The whole-area report presents receivables through its end date and withholding by the date entered. Bank income comes from signed ledger effects. Replacing an allocation revises the financial projection for the dates involved. Account-filtered reports direct the owner to the whole-area receivables.

## Implementation and handoff

The React routes are `/w/:workspaceId/clients`, `/invoices`, `/invoices/:id`, `/receipts` and `/receipts/:id` under the same workspace prefix. Pages query through `features/freelance/freelanceApi.ts` and use the shared money parser and financial command form. Cache keys include the actor and workspace. A transport failure on a keyed save preserves the submitted command for retry. Stale versions require a fresh read.

| Entry point | Contract for downstream modules |
| --- | --- |
| `FreelanceController`, `FreelanceAccess` | Owner-only freelance reads. Mutations use the writable workspace lock. Keyed commands run authorization, financial changes, audit, outbox and deduplication in the same transaction. PATCH and versioned command endpoints check a strong ETag. |
| `InvoiceService`, `ReceiptService`, `InvoiceAmounts` | Reuse the existing-receipt command after CSV import. Use a deterministic import key. Replacement accounts for the receipt's previous rows before checking remaining balances. Affected invoices are visited in UUID order inside the workspace write lock. |
| Flyway V13, `JdbcFreelanceStore` | Client/invoice ownership, versioned invoice changes, receipt revisions and their allocations. The views `current_invoice_allocations`, `invoice_positions` and `freelance_receipt_positions` expose current balances. The detail response carries the current ETag and separately paged immutable allocation history. |
| `FreelanceReferences`, `InvoiceReports` | Reuse the linked-record check before editing an allocated transaction. Reports consume the OUTSTANDING contribution `INVOICE_RECEIVABLES` in freelance areas. Existing linked payments retain their original date, category and income effect. |
| `ReceiptClaimAllocations` | M14 supplies the claim implementation inside the same receipt transaction. It must verify ownership and claim balance, replace the claim rows and classify recovered cash. The receipt's cash ceiling already includes claim cash. M14 supplies this provider through BusinessService, with immutable recovery history and final published-allocation checks. See [business records](freelance-business.md). |
| `FreelanceRetention` and outbox | Saved drafts have the same private financial record lifetime as invoices. Unsaved receipt drafts stay in the browser form. M18 calls bounded, restartable private purge only for a deleting owner. M17 can use invoice lifecycle and allocation events and the due-date index for reminders, with authorization and preferences checked at delivery. |

The eleven planned client, invoice and receipt operations and two receipt read endpoints are in the [implemented API](../contracts/openapi.json). Receipt list and detail allow an owner to rediscover an advance and retrieve its allocation versions. M14 covers reimbursement claims, business classifications, equipment and tax planning. M15 owns CSV import.

For a local end-to-end check, use the [local platform setup](platform.md#local-startup) with a fresh synthetic database, API at `localhost:8080`, preview at `localhost:5173`, and local Mailpit. From the frontend directory, set `PFT_LOCAL_FREELANCE_SMOKE=1` and run `node scripts/freelance-live-smoke.mjs`. The script creates and verifies a synthetic account and uses the packaged API and browser to check a payment, correction, report and client-filtered ledger. See the [verification record](m13-verification.md).
