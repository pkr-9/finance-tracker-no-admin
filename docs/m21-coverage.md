# M21 qualification index

Generated with `python scripts/qualification/inventory.py --write`. Review changes before committing.

Find the [requirements](product-requirements.md), [acceptance criteria](08-verification-and-migration.md) and [measured results](m21-verification.md). Links identify relevant suites and prior evidence. All release decisions remain open until the candidate passes the corresponding criteria.

## Functional requirements

| ID | Task | Design scope | Suites to inspect |
| --- | --- | --- | --- |
| FR-01 | Register, verify email ownership, and sign in | identity / AUTH-REGISTER, AUTH-VERIFY, AUTH-LOGIN | [IdentityIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/IdentityIT.java), [identity](../finance-tracker-react/e2e/identity.spec.ts) |
| FR-02 | Recover access and change credentials safely | identity / AUTH-RECOVER, AUTH-RESET, AUTH-PASSWORD, AUTH-EMAIL-* | [IdentityIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/IdentityIT.java), [identity](../finance-tracker-react/e2e/identity.spec.ts) |
| FR-03 | Sign out and end other sessions | identity + frontend / AUTH-LOGOUT, AUTH-REVOKE, AUTH-REVOKE-OTHERS | [IdentityIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/IdentityIT.java), [identity](../finance-tracker-react/e2e/identity.spec.ts) |
| FR-04 | Set up and switch finance areas | workspace / WS-* | [WorkspaceIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/WorkspaceIT.java), [workspaces](../finance-tracker-react/e2e/workspaces.spec.ts) |
| FR-05 | Manage display preferences | identity/workspace / PROFILE-*, WS-UPDATE | [IdentityIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/IdentityIT.java), [WorkspaceIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/WorkspaceIT.java), [identity](../finance-tracker-react/e2e/identity.spec.ts), [workspaces](../finance-tracker-react/e2e/workspaces.spec.ts) |
| FR-06 | Create and archive financial accounts | ledger / ACCOUNT-* | [LedgerIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/LedgerIT.java), [accounts](../finance-tracker-react/e2e/accounts.spec.ts) |
| FR-07 | Set opening balances and reconcile records | ledger / ACCOUNT-CREATE, RECONCILE-* | [LedgerIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/LedgerIT.java), [accounts](../finance-tracker-react/e2e/accounts.spec.ts) |
| FR-08 | Add, view, edit, and remove transactions | ledger / TX-* | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [transactions](../finance-tracker-react/e2e/transactions.spec.ts) |
| FR-09 | Manage categories | ledger / CATEGORY-* | [LedgerIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/LedgerIT.java), [accounts](../finance-tracker-react/e2e/accounts.spec.ts) |
| FR-10 | Record transfers and card repayments | ledger / TRANSFER-*, OWNED-TRANSFER-* | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [transactions](../finance-tracker-react/e2e/transactions.spec.ts) |
| FR-11 | Record refunds and corrections | ledger/household / REFUND-CREATE, TX-UPDATE | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [transactions](../finance-tracker-react/e2e/transactions.spec.ts) |
| FR-12 | Search and filter records | reporting/ledger / TX-LIST | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [transactions](../finance-tracker-react/e2e/transactions.spec.ts) |
| FR-13 | Import from a documented CSV template or compatible mapped columns | dataexchange / IMPORT-CREATE, IMPORT-MAPPING | [ImportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ImportsIT.java), [CsvImportTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/CsvImportTest.java), [imports](../finance-tracker-react/e2e/imports.spec.ts) |
| FR-14 | Preview and validate imports | dataexchange / IMPORT-ROWS | [ImportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ImportsIT.java), [CsvImportTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/CsvImportTest.java), [imports](../finance-tracker-react/e2e/imports.spec.ts) |
| FR-15 | Review possible duplicates | dataexchange / IMPORT-DECISIONS | [ImportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ImportsIT.java), [CsvImportTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/CsvImportTest.java), [imports](../finance-tracker-react/e2e/imports.spec.ts) |
| FR-16 | Confirm, monitor, and review an import | dataexchange / IMPORT-COMMIT, IMPORT-GET | [ImportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ImportsIT.java), [CsvImportTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/CsvImportTest.java), [imports](../finance-tracker-react/e2e/imports.spec.ts) |
| FR-17 | Correct or undo imported records | dataexchange/ledger / IMPORT-UNDO-* | [ImportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ImportsIT.java), [CsvImportTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/CsvImportTest.java), [imports](../finance-tracker-react/e2e/imports.spec.ts) |
| FR-18 | Export authorized data | dataexchange / EXPORT-* | [ExportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ExportsIT.java), [ExportCsvTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/ExportCsvTest.java), [exports](../finance-tracker-react/e2e/exports.spec.ts) |
| FR-19 | Set and revise monthly category budgets | budget / BUDGET-* | [BudgetsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/BudgetsIT.java), [budgets](../finance-tracker-react/e2e/budgets.spec.ts) |
| FR-20 | Show budget progress and optional alerts | budget/notification / BUDGET-LIST, NOTICE-* | [BudgetsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/BudgetsIT.java), [M17IT](../finance-tracker-springboot/src/test/java/com/tracker/finance/M17IT.java), [budgets](../finance-tracker-react/e2e/budgets.spec.ts), [notifications-support](../finance-tracker-react/e2e/notifications-support.spec.ts) |
| FR-21 | Provide understandable financial summaries | reporting / REPORT-* | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [reports](../finance-tracker-react/e2e/reports.spec.ts) |
| FR-22 | Distinguish actual, expected, and outstanding amounts | reporting/freelance/recurring | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [RecurringIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurringIT.java), [reports](../finance-tracker-react/e2e/reports.spec.ts), [recurring](../finance-tracker-react/e2e/recurring.spec.ts), [freelance](../finance-tracker-react/e2e/freelance.spec.ts) |
| FR-23 | Manage recurring income and expenses | recurring / RULE-* | [RecurringIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurringIT.java), [recurring](../finance-tracker-react/e2e/recurring.spec.ts) |
| FR-24 | Review due items and record their outcome | recurring/ledger / OCCURRENCE-* | [RecurringIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurringIT.java), [recurring](../finance-tracker-react/e2e/recurring.spec.ts) |
| FR-25 | Control reminders | notification / PREF-*, NOTICE-* | [NotificationPreferencesIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/NotificationPreferencesIT.java), [M17IT](../finance-tracker-springboot/src/test/java/com/tracker/finance/M17IT.java), [notifications-support](../finance-tracker-react/e2e/notifications-support.spec.ts) |
| FR-26 | Create a household and manage membership | workspace / INVITE-*, MEMBER-*, OWNER-TRANSFER | [WorkspaceIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/WorkspaceIT.java), [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [workspaces](../finance-tracker-react/e2e/workspaces.spec.ts), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-27 | Distinguish private and shared information | workspace/household / HOUSE-FUNDING-* | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-28 | Record multiple payers and beneficiaries | household / HOUSE-EXPENSE-* | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-29 | Split shared costs | household / HOUSE-SPLIT-PREVIEW | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-30 | Show and settle member balances | household / HOUSE-BALANCES, SETTLEMENT-* | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-31 | Track shared funds and allowances | household/ledger / HOUSE-CONTRIBUTION, HOUSE-ALLOWANCE | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-32 | Preserve explainable shared history | household/workspace / HISTORY-LIST, TX-HISTORY | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java), [household](../finance-tracker-react/e2e/household.spec.ts) |
| FR-33 | Classify personal, business, and mixed-use activity | freelance / BUSINESS-CLASSIFY | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [BusinessMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/BusinessMathTest.java), [business](../finance-tracker-react/e2e/business.spec.ts) |
| FR-34 | Track clients and existing invoices | freelance / CLIENT-*, INVOICE-* | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java), [freelance](../finance-tracker-react/e2e/freelance.spec.ts) |
| FR-35 | Allocate full or partial receipts | freelance / RECEIPT-* | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java), [freelance](../finance-tracker-react/e2e/freelance.spec.ts) |
| FR-36 | Record TDS and other explicit adjustments | freelance / RECEIPT-*, INVOICE-ADJUST | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java), [freelance](../finance-tracker-react/e2e/freelance.spec.ts) |
| FR-37 | Track reimbursable client costs | freelance / CLAIM-*, RECEIPT-* | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [BusinessMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/BusinessMathTest.java), [business](../finance-tracker-react/e2e/business.spec.ts) |
| FR-38 | Identify equipment and possible deductions | freelance / EQUIPMENT-*, BUSINESS-CLASSIFY | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [BusinessMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/BusinessMathTest.java), [business](../finance-tracker-react/e2e/business.spec.ts) |
| FR-39 | Provide a tax-planning worksheet | freelance / TAX-* | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [BusinessMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/BusinessMathTest.java), [business](../finance-tracker-react/e2e/business.spec.ts) |
| FR-40 | Provide freelance summaries and exports | reporting/dataexchange / FREELANCE-REPORT, EXPORT-* | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [ExportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ExportsIT.java), [business](../finance-tracker-react/e2e/business.spec.ts), [exports](../finance-tracker-react/e2e/exports.spec.ts) |
| FR-41 | Explain product behavior and offer help | frontend help | [M17IT](../finance-tracker-springboot/src/test/java/com/tracker/finance/M17IT.java), [notifications-support](../finance-tracker-react/e2e/notifications-support.spec.ts), [shell](../finance-tracker-react/e2e/shell.spec.ts) |
| FR-42 | Provide a working feedback/support channel | platform / SUPPORT-CREATE | [M17IT](../finance-tracker-springboot/src/test/java/com/tracker/finance/M17IT.java), [notifications-support](../finance-tracker-react/e2e/notifications-support.spec.ts), [shell](../finance-tracker-react/e2e/shell.spec.ts) |
| FR-43 | Export and delete an account | privacy/dataexchange / EXPORT-ACCOUNT, PRIVACY-DELETE | [M18IT](../finance-tracker-springboot/src/test/java/com/tracker/finance/M18IT.java), [ExportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ExportsIT.java), [privacy](../finance-tracker-react/e2e/privacy.spec.ts), [exports](../finance-tracker-react/e2e/exports.spec.ts) |
| FR-44 | Publish truthful service information | frontend/platform / SERVICE-INFO | [PlatformIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/PlatformIT.java), [shell](../finance-tracker-react/e2e/shell.spec.ts) |

## Non-functional requirements

| ID | Area | Previous evidence | Remaining acceptance work |
| --- | --- | --- | --- |
| NFR-01 | Financial correctness | [M07](m07-verification.md), [M08](m08-verification.md), [M11](m11-verification.md), [M12](m12-verification.md), [M13](m13-verification.md), [M14](m14-verification.md), [M16](m16-verification.md) | Finish 28 fixtures across history, exports and concurrent edits |
| NFR-02 | Confidentiality and access | [M04](m04-verification.md), [M05](m05-verification.md), [M12](m12-verification.md), [M16](m16-verification.md), [M18](m18-verification.md) | Exercise every operation by role, membership state and resource ownership |
| NFR-03 | Account protection | [M04](m04-verification.md) | Verify credential lifecycle, revocation, cookies and limits on approved origins |
| NFR-04 | Data protection | [M18](m18-verification.md), [M19](m19-verification.md) | Prove encryption, key recovery, secret and log controls on the intended host |
| NFR-05 | Usability | [M03](m03-verification.md), [M17](m17-verification.md) | Run five unassisted trials across all three segments |
| NFR-06 | Mobile and accessibility | [M03](m03-verification.md), [M17](m17-verification.md) | Complete keyboard, screen reader, mobile and WCAG 2.2 AA review |
| NFR-07 | Responsiveness | [M07](m07-verification.md), [M08](m08-verification.md) | Measure Android p95 load, search and save under the full workload |
| NFR-08 | Import performance | [M15](m15-verification.md) | Repeat maximum preview under full mixed load with memory tracking |
| NFR-09 | Availability | [M19](m19-verification.md) | Test external probes, alerts and uptime accounting |
| NFR-10 | Recovery | [M18](m18-verification.md), [M19](m19-verification.md), [M20](m20-verification.md) | Restore off host with independent keys, recent deletions and timed recovery |
| NFR-11 | Safe failure and concurrency | [M02](m02-verification.md), [M15](m15-verification.md), [M19](m19-verification.md) | Inject failures and reconcile jobs, retry and concurrent writes |
| NFR-12 | Growth within limits | [M05](m05-verification.md), [M06](m06-verification.md), [M15](m15-verification.md) | Run 100-user seed, 20 active users, burst, soak and limit checks |
| NFR-13 | Operational visibility | [M19](m19-verification.md) | Trigger failure alerts and record operator response including billing |
| NFR-14 | Release quality | [M19](m19-verification.md), [M20](m20-verification.md) | Rerun candidate regressions, audits and review every blocker |
| NFR-15 | Independent delivery | [M19](m19-verification.md) | Deploy and roll back each candidate independently with prior clients |
| NFR-16 | Efficient delivery | [M03](m03-verification.md), [M20](m20-verification.md) | Measure delivered bytes, web vitals and route timing across core pages |
| NFR-17 | Data control and retention | [M18](m18-verification.md), [M19](m19-verification.md) | Verify retention deadlines and deletion suppression from an old backup |
| NFR-18 | Sustainable cost | [M19](m19-verification.md) | Verify quotes, reserve, taxes, provider quotas and alerts within INR 4,000 |

## Financial examples

The pilot column identifies selected actions in [the journeys](../scripts/qualification/journeys.py). Every case still requires a complete cross-surface review.

| ID | Action | Related suites | Pilot |
| --- | --- | --- | --- |
| MONEY-01 | Bank opens at 5,000; salary 20,000; groceries 750.25 | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Selected |
| MONEY-02 | Transfer 2,000 from bank to cash | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Selected |
| MONEY-03 | Credit-card purchase 1,000, then full bank repayment | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Selected |
| MONEY-04 | Expense 1,000 in October, refund 250 in November | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Pending |
| MONEY-05 | Correct expense 100 to 120, then retry correction response | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Pending |
| MONEY-06 | Expense with amount 0, exponent notation, >2 decimal places, foreign currency, or JSON number | [TransactionsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/TransactionsIT.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Selected |
| SPLIT-01 | A pays 1,000; A/B/C share equally | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-02 | A pays 700, B pays 300; each consumes 500 | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-03 | Expense 1,200: A pays 600, joint account pays 600; A/B/C consume 400 each | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Selected |
| SPLIT-04 | Dependent consumes 100; nominated adult B is responsible | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-05 | B proposes paying A 200, then A confirms twice | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Selected |
| SPLIT-06 | Two concurrent 150 confirmations against only 200 remaining | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-07 | Refund after confirmed settlement | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-08 | Link A's existing personal debit to shared purchase | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-09 | Contribute 500 to joint account, spend it later | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| SPLIT-10 | Allowance 100 to tracked pocket account, then spend 60 | [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java), [HouseholdMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdMathTest.java) | Pending |
| INVOICE-01 | Invoice 10,000; cash 9,000 and withholding 1,000 | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java) | Selected |
| INVOICE-02 | Invoice 10,000; cash 4,000 and withholding 500 | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java) | Pending |
| INVOICE-03 | Imported receipt 12,000; allocate 9,000 to invoice and 1,000 to reimbursement | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java) | Pending |
| INVOICE-04 | Withholding-only 500 allocation | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java) | Pending |
| INVOICE-05 | Concurrent allocations exceed outstanding invoice or receipt cash | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [InvoiceAmountsTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/InvoiceAmountsTest.java) | Pending |
| TAX-01 | Estimate 50,000; recorded withholding 10,000; paid tax 15,000; planned payment 5,000 | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [BusinessMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/BusinessMathTest.java) | Pending |
| TAX-02 | Actual recorded credits/payments exceed estimate | [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java), [BusinessMathTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/BusinessMathTest.java) | Pending |
| TIME-01 | Monthly day 31 across January/February/March, leap year | [RecurringIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurringIT.java), [RecurrenceCalendarTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurrenceCalendarTest.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Pending |
| TIME-02 | Same occurrence posted concurrently and retried after restart | [RecurringIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurringIT.java), [RecurrenceCalendarTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurrenceCalendarTest.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Pending |
| TIME-03 | Transaction date near UTC/India midnight | [RecurringIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurringIT.java), [RecurrenceCalendarTest](../finance-tracker-springboot/src/test/java/com/tracker/finance/RecurrenceCalendarTest.java), [ReportsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/ReportsIT.java) | Pending |
| BUDGET-01 | Budget 1,000; spending 800, then 200, then 0.01 | [BudgetsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/BudgetsIT.java) | Pending |
| BUDGET-02 | Budget added after purchases; refund; zero-limit budget | [BudgetsIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/BudgetsIT.java) | Pending |

## Operation review queue

The [design inventory](../contracts/planned-operations.json) and [role rules](03-api-contract.md) supply 144 operation IDs and routes matched to [OpenAPI](../contracts/openapi.json). Four additional owner reads are listed separately. Each row needs runtime allow and deny evidence. Use the owning module for request prerequisites. All routes share the `/api/v1` prefix.

### Planned operations

| ID | Module | Required access | Method and route |
| --- | --- | --- | --- |
| AUTH-CSRF | [M04](m04-verification.md) | Public | `GET /auth/csrf` |
| AUTH-REGISTER | [M04](m04-verification.md) | Public | `POST /auth/register` |
| AUTH-LOGIN | [M04](m04-verification.md) | Public | `POST /auth/login` |
| AUTH-ME | [M04](m04-verification.md) | User | `GET /auth/session` |
| AUTH-LOGOUT | [M04](m04-verification.md) | User | `POST /auth/logout` |
| AUTH-RECOVER | [M04](m04-verification.md) | Public | `POST /auth/password-recovery` |
| AUTH-RESET | [M04](m04-verification.md) | Public | `POST /auth/password-reset` |
| AUTH-VERIFY | [M04](m04-verification.md) | Public | `POST /auth/email-verification` |
| AUTH-RESEND | [M04](m04-verification.md) | Public | `POST /auth/email-verification/resend` |
| AUTH-REAUTH | [M04](m04-verification.md) | User | `POST /auth/reauthentication` |
| AUTH-SESSIONS | [M04](m04-verification.md) | User | `GET /auth/sessions` |
| AUTH-REVOKE | [M04](m04-verification.md) | User | `DELETE /auth/sessions/{sessionId}` |
| AUTH-REVOKE-OTHERS | [M04](m04-verification.md) | User + Recent | `POST /auth/sessions/revoke-others` |
| AUTH-PASSWORD | [M04](m04-verification.md) | User + Recent | `POST /auth/password-change` |
| AUTH-EMAIL-START | [M04](m04-verification.md) | User + Recent | `POST /auth/email-change` |
| AUTH-EMAIL-CONFIRM | [M04](m04-verification.md) | Public | `POST /auth/email-change/confirm` |
| PROFILE-GET | [M04](m04-verification.md) | User | `GET /profile` |
| PROFILE-UPDATE | [M04](m04-verification.md) | User | `PATCH /profile` |
| SERVICE-INFO | [M02](m02-verification.md) | Public | `GET /service-info` |
| SUPPORT-CREATE | [M17](m17-verification.md) | Public/User | `POST /support-requests` |
| PRIVACY-PREVIEW | [M18](m18-verification.md) | Verified | `GET /account-deletion-preview` |
| PRIVACY-STATUS | [M18](m18-verification.md) | Public + Origin/CSRF + rate limit | `POST /account-deletion-status` |
| PRIVACY-DELETE | [M18](m18-verification.md) | Verified + Recent | `POST /account-deletion-requests` |
| WS-LIST | [M05](m05-verification.md) | Verified | `GET /workspaces` |
| WS-CREATE | [M05](m05-verification.md) | Verified | `POST /workspaces` |
| WS-GET | [M05](m05-verification.md) | Member | `GET /workspaces/{w}` |
| WS-UPDATE | [M05](m05-verification.md) | Owner | `PATCH /workspaces/{w}` |
| WS-CLOSE | [M18](m18-verification.md) | Owner + Recent | `POST /workspaces/{w}/closure` |
| MEMBER-LIST | [M05](m05-verification.md) | Member | `GET /workspaces/{w}/members` |
| INVITE-CREATE | [M05](m05-verification.md) | Owner | `POST /workspaces/{w}/invitations` |
| INVITE-LIST | [M05](m05-verification.md) | Owner | `GET /workspaces/{w}/invitations` |
| INVITE-REVOKE | [M05](m05-verification.md) | Owner | `DELETE /workspaces/{w}/invitations/{id}` |
| INVITE-RESOLVE | [M05](m05-verification.md) | Verified | `POST /invitations/resolve` |
| INVITE-ACCEPT | [M05](m05-verification.md) | Verified | `POST /invitations/acceptance` |
| MEMBER-REMOVE | [M12](m12-verification.md) | Owner + Recent | `POST /workspaces/{w}/members/{userId}/removal` |
| MEMBER-LEAVE | [M12](m12-verification.md) | Member | `POST /workspaces/{w}/departure` |
| MEMBER-STATEMENT | [M12](m12-verification.md) | Member | `GET /workspaces/{w}/my-departure-statement` |
| OWNER-TRANSFER | [M05](m05-verification.md) | Owner + Recent | `POST /workspaces/{w}/ownership-transfer` |
| DEPENDENT-CREATE | [M05](m05-verification.md) | Owner | `POST /workspaces/{w}/dependents` |
| DEPENDENT-UPDATE | [M05](m05-verification.md) | Owner | `PATCH /workspaces/{w}/dependents/{id}` |
| DEPENDENT-ARCHIVE | [M05](m05-verification.md) | Owner | `DELETE /workspaces/{w}/dependents/{id}` |
| HISTORY-LIST | [M12](m12-verification.md) | Member | `GET /workspaces/{w}/history` |
| ACCOUNT-LIST | [M06](m06-verification.md) | Member | `GET /workspaces/{w}/accounts` |
| ACCOUNT-CREATE | [M06](m06-verification.md) | Owner | `POST /workspaces/{w}/accounts` |
| ACCOUNT-GET | [M06](m06-verification.md) | Member | `GET /workspaces/{w}/accounts/{id}` |
| ACCOUNT-UPDATE | [M06](m06-verification.md) | Owner | `PATCH /workspaces/{w}/accounts/{id}` |
| ACCOUNT-OPENING | [M06](m06-verification.md) | Owner | `POST /workspaces/{w}/accounts/{id}/opening-correction` |
| RECONCILE-PREVIEW | [M07](m07-verification.md) | Owner | `POST /workspaces/{w}/accounts/{id}/reconciliation-preview` |
| RECONCILE-CREATE | [M07](m07-verification.md) | Owner | `POST /workspaces/{w}/accounts/{id}/reconciliations` |
| CATEGORY-LIST | [M06](m06-verification.md) | Member | `GET /workspaces/{w}/categories` |
| CATEGORY-CREATE | [M06](m06-verification.md) | Owner | `POST /workspaces/{w}/categories` |
| CATEGORY-UPDATE | [M06](m06-verification.md) | Owner | `PATCH /workspaces/{w}/categories/{id}` |
| TX-LIST | [M07](m07-verification.md) | Member | `GET /workspaces/{w}/transactions` |
| TX-GET | [M07](m07-verification.md) | Member | `GET /workspaces/{w}/transactions/{id}` |
| TX-CREATE | [M07](m07-verification.md) | Owner | `POST /workspaces/{w}/transactions` |
| TX-UPDATE | [M07](m07-verification.md) | Owner | `PATCH /workspaces/{w}/transactions/{id}` |
| TX-VOID-PREVIEW | [M07](m07-verification.md) | Author | `POST /workspaces/{w}/transactions/{id}/void-preview` |
| TX-VOID | [M07](m07-verification.md) | Author | `POST /workspaces/{w}/transactions/{id}/void` |
| TX-HISTORY | [M07](m07-verification.md) | Member | `GET /workspaces/{w}/transactions/{id}/history` |
| REFUND-CREATE | [M07](m07-verification.md) | Owner/Author | `POST /workspaces/{w}/transactions/{id}/refunds` |
| TRANSFER-CREATE | [M07](m07-verification.md) | Owner | `POST /workspaces/{w}/transfers` |
| TRANSFER-UPDATE | [M07](m07-verification.md) | Owner | `PATCH /workspaces/{w}/transfers/{id}` |
| OWNED-TRANSFER-CREATE | [M07](m07-verification.md) | Verified, both private owners | `POST /owned-area-transfers` |
| OWNED-TRANSFER-UPDATE | [M07](m07-verification.md) | Both private owners | `PATCH /owned-area-transfers/{id}` |
| OWNED-TRANSFER-VOID | [M07](m07-verification.md) | Both private owners | `POST /owned-area-transfers/{id}/void` |
| OWNED-TRANSFER-GET | [M07](m07-verification.md) | Both private owners | `GET /owned-area-transfers/{id}` |
| BUDGET-LIST | [M09](m09-verification.md) | Member | `GET /workspaces/{w}/budgets?month=YYYY-MM` |
| BUDGET-CREATE | [M09](m09-verification.md) | Owner | `POST /workspaces/{w}/budgets` |
| BUDGET-UPDATE | [M09](m09-verification.md) | Owner | `PATCH /workspaces/{w}/budgets/{id}` |
| BUDGET-DELETE | [M09](m09-verification.md) | Owner | `DELETE /workspaces/{w}/budgets/{id}` |
| REPORT-SUMMARY | [M08](m08-verification.md) | Member | `GET /workspaces/{w}/reports/summary` |
| REPORT-CATEGORIES | [M08](m08-verification.md) | Member | `GET /workspaces/{w}/reports/categories` |
| REPORT-TRENDS | [M08](m08-verification.md) | Member | `GET /workspaces/{w}/reports/trends` |
| REPORT-OVERVIEW | [M08](m08-verification.md) | Verified | `GET /reports/overview` |
| HOUSE-SPLIT-PREVIEW | [M11](m11-verification.md) | Member | `POST /workspaces/{w}/household/split-preview` |
| HOUSE-EXPENSE-CREATE | [M11](m11-verification.md) | Member | `POST /workspaces/{w}/household/expenses` |
| HOUSE-EXPENSE-UPDATE | [M11](m11-verification.md) | Author | `PATCH /workspaces/{w}/household/expenses/{id}` |
| HOUSE-BALANCES | [M11](m11-verification.md) | Member | `GET /workspaces/{w}/household/balances` |
| HOUSE-FUNDING-GET | [M11](m11-verification.md) | Member | `GET /workspaces/{w}/household/events/{id}/my-funding` |
| HOUSE-FUNDING-LINK | [M11](m11-verification.md) | Member | `POST /workspaces/{w}/household/events/{id}/my-funding` |
| HOUSE-FUNDING-UNLINK | [M11](m11-verification.md) | Link owner | `DELETE /workspaces/{w}/household/events/{id}/my-funding/{linkId}` |
| HOUSE-CONTRIBUTION | [M11](m11-verification.md) | Member | `POST /workspaces/{w}/household/contributions` |
| HOUSE-ALLOWANCE | [M11](m11-verification.md) | Owner | `POST /workspaces/{w}/household/allowances` |
| SETTLEMENT-LIST | [M12](m12-verification.md) | Member | `GET /workspaces/{w}/household/settlements` |
| SETTLEMENT-GET | [M12](m12-verification.md) | Member | `GET /workspaces/{w}/household/settlements/{id}` |
| SETTLEMENT-CREATE | [M12](m12-verification.md) | Party | `POST /workspaces/{w}/household/settlements` |
| SETTLEMENT-CONFIRM | [M12](m12-verification.md) | Other party | `POST /workspaces/{w}/household/settlements/{id}/confirmation` |
| SETTLEMENT-DISPUTE | [M12](m12-verification.md) | Other party | `POST /workspaces/{w}/household/settlements/{id}/dispute` |
| SETTLEMENT-CANCEL | [M12](m12-verification.md) | Proposer | `POST /workspaces/{w}/household/settlements/{id}/cancellation` |
| SETTLEMENT-REVERSE | [M12](m12-verification.md) | Party | `POST /workspaces/{w}/household/settlements/{id}/reversal-requests` |
| SETTLEMENT-REVERSE-DECIDE | [M12](m12-verification.md) | Other party | `POST /workspaces/{w}/household/settlement-reversals/{id}/decision` |
| CLIENT-LIST | [M13](m13-verification.md) | Owner | `GET /workspaces/{w}/clients` |
| CLIENT-CREATE | [M13](m13-verification.md) | Owner | `POST /workspaces/{w}/clients` |
| CLIENT-UPDATE | [M13](m13-verification.md) | Owner | `PATCH /workspaces/{w}/clients/{id}` |
| INVOICE-LIST | [M13](m13-verification.md) | Owner | `GET /workspaces/{w}/invoices` |
| INVOICE-CREATE | [M13](m13-verification.md) | Owner | `POST /workspaces/{w}/invoices` |
| INVOICE-GET | [M13](m13-verification.md) | Owner | `GET /workspaces/{w}/invoices/{id}` |
| INVOICE-UPDATE | [M13](m13-verification.md) | Owner | `PATCH /workspaces/{w}/invoices/{id}` |
| INVOICE-ADJUST | [M13](m13-verification.md) | Owner | `POST /workspaces/{w}/invoices/{id}/adjustments` |
| INVOICE-VOID | [M13](m13-verification.md) | Owner | `POST /workspaces/{w}/invoices/{id}/void` |
| RECEIPT-CREATE | [M13](m13-verification.md) | Owner | `POST /workspaces/{w}/receipts` |
| RECEIPT-ALLOCATE | [M13](m13-verification.md) | Owner | `POST /workspaces/{w}/receipts/{eventId}/allocations` |
| BUSINESS-CLASSIFY | [M14](m14-verification.md) | Owner | `PATCH /workspaces/{w}/transactions/{id}/business-classification` |
| CLAIM-LIST | [M14](m14-verification.md) | Owner | `GET /workspaces/{w}/reimbursement-claims` |
| CLAIM-CREATE | [M14](m14-verification.md) | Owner | `POST /workspaces/{w}/reimbursement-claims` |
| CLAIM-UPDATE | [M14](m14-verification.md) | Owner | `PATCH /workspaces/{w}/reimbursement-claims/{id}` |
| EQUIPMENT-LIST | [M14](m14-verification.md) | Owner | `GET /workspaces/{w}/equipment` |
| EQUIPMENT-CREATE | [M14](m14-verification.md) | Owner | `POST /workspaces/{w}/equipment` |
| EQUIPMENT-UPDATE | [M14](m14-verification.md) | Owner | `PATCH /workspaces/{w}/equipment/{id}` |
| TAX-GET | [M14](m14-verification.md) | Owner | `GET /workspaces/{w}/tax-plans/{year}` |
| TAX-SAVE | [M14](m14-verification.md) | Owner | `PUT /workspaces/{w}/tax-plans/{year}` |
| TAX-PAYMENT | [M14](m14-verification.md) | Owner | `POST /workspaces/{w}/tax-plans/{year}/payments` |
| TAX-PAYMENT-UNLINK | [M14](m14-verification.md) | Owner | `POST /workspaces/{w}/tax-plans/{year}/payments/{id}/unlink` |
| TAX-PLAN-DATE | [M14](m14-verification.md) | Owner | `POST /workspaces/{w}/tax-plans/{year}/planned-payments` |
| TAX-PLAN-UPDATE | [M14](m14-verification.md) | Owner | `PATCH /workspaces/{w}/tax-plans/{year}/planned-payments/{id}` |
| TAX-PLAN-DELETE | [M14](m14-verification.md) | Owner | `DELETE /workspaces/{w}/tax-plans/{year}/planned-payments/{id}` |
| FREELANCE-REPORT | [M14](m14-verification.md) | Owner | `GET /workspaces/{w}/reports/freelance` |
| RULE-LIST | [M10](m10-verification.md) | Member | `GET /workspaces/{w}/recurring-rules` |
| RULE-CREATE | [M10](m10-verification.md) | Owner | `POST /workspaces/{w}/recurring-rules` |
| RULE-GET | [M10](m10-verification.md) | Member | `GET /workspaces/{w}/recurring-rules/{id}` |
| RULE-UPDATE | [M10](m10-verification.md) | Owner | `PATCH /workspaces/{w}/recurring-rules/{id}` |
| RULE-STATE | [M10](m10-verification.md) | Owner | `POST /workspaces/{w}/recurring-rules/{id}/state` |
| OCCURRENCE-LIST | [M10](m10-verification.md) | Member | `GET /workspaces/{w}/occurrences` |
| OCCURRENCE-POST | [M10](m10-verification.md) | Owner | `POST /workspaces/{w}/occurrences/{id}/posting` |
| OCCURRENCE-SKIP | [M10](m10-verification.md) | Owner | `POST /workspaces/{w}/occurrences/{id}/skip` |
| OCCURRENCE-RESET | [M10](m10-verification.md) | Owner | `POST /workspaces/{w}/occurrences/{id}/outcome-reset` |
| NOTICE-LIST | [M17](m17-verification.md) | Verified | `GET /notifications` |
| NOTICE-READ | [M17](m17-verification.md) | Verified | `POST /notifications/{id}/read` |
| PREF-GET | [M17](m17-verification.md) | Verified | `GET /notification-preferences` |
| PREF-UPDATE | [M17](m17-verification.md) | Verified | `PATCH /notification-preferences` |
| IMPORT-CREATE | [M15](m15-verification.md) | Owner | `POST /workspaces/{w}/imports` |
| IMPORT-LIST | [M15](m15-verification.md) | Owner | `GET /workspaces/{w}/imports` |
| IMPORT-GET | [M15](m15-verification.md) | Owner | `GET /workspaces/{w}/imports/{id}` |
| IMPORT-MAPPING | [M15](m15-verification.md) | Owner | `PUT /workspaces/{w}/imports/{id}/mapping` |
| IMPORT-ROWS | [M15](m15-verification.md) | Owner | `GET /workspaces/{w}/imports/{id}/rows` |
| IMPORT-DECISIONS | [M15](m15-verification.md) | Owner | `PATCH /workspaces/{w}/imports/{id}/decisions` |
| IMPORT-COMMIT | [M15](m15-verification.md) | Owner | `POST /workspaces/{w}/imports/{id}/commit` |
| IMPORT-CANCEL | [M15](m15-verification.md) | Owner | `POST /workspaces/{w}/imports/{id}/cancellation` |
| IMPORT-UNDO-PREVIEW | [M15](m15-verification.md) | Owner | `POST /workspaces/{w}/imports/{id}/undo-preview` |
| IMPORT-UNDO | [M15](m15-verification.md) | Owner | `POST /workspaces/{w}/imports/{id}/undo` |
| EXPORT-CREATE | [M16](m16-verification.md) | Member | `POST /workspaces/{w}/exports` |
| EXPORT-ACCOUNT | [M16](m16-verification.md) | Verified + Recent | `POST /account-exports` |
| EXPORT-GET | [M16](m16-verification.md) | Requester | `GET /exports/{id}` |
| EXPORT-DOWNLOAD | [M16](m16-verification.md) | Requester | `GET /exports/{id}/download` |

### Additional reads

| ID | Module | Required access | Method and route |
| --- | --- | --- | --- |
| RECEIPT-LIST | [M13](m13-verification.md) | Owner | `GET /workspaces/{w}/receipts` |
| RECEIPT-GET | [M13](m13-verification.md) | Owner | `GET /workspaces/{w}/receipts/{eventId}` |
| BUSINESS-GET | [M14](m14-verification.md) | Owner | `GET /workspaces/{w}/transactions/{id}/business-classification` |
| BUSINESS-HISTORY | [M14](m14-verification.md) | Owner | `GET /workspaces/{w}/business-history/{id}` |
