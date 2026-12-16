# Personal Finance Tracker Product Scope and Requirements

Version: 1.0

Created: 30 October 2026

Status: Finalized first-release product baseline

Audience: Project owner, prospective users, contributors, and reviewers

This document describes the intended Personal Finance Tracker in non-technical language. It defines the users, problems, scope, behavior, and quality expectations for a free public product serving solo individuals, households, and freelancers. The first release will support manual entry and CSV imports, with an approximate monthly operating budget of ₹4,000.

The project owner authorized adoption of the proposed defaults and resolution of the remaining details on 30 October 2026. This version establishes the first-release product baseline. Requirements and quality targets describe acceptance conditions, not features already implemented or performance already measured. Changes to this baseline require a recorded scope decision.

## Contents

1. [Confirmed decisions and launch defaults](#1-confirmed-decisions-and-launch-defaults)
2. [Product purpose and objectives](#2-product-purpose-and-objectives)
3. [User types and their needs](#3-user-types-and-their-needs)
4. [Roles and access boundaries](#4-roles-and-access-boundaries)
5. [Release scope and feature list](#5-release-scope-and-feature-list)
6. [Functional requirements](#6-functional-requirements)
7. [Core user workflows](#7-core-user-workflows)
8. [Financial and privacy rules](#8-financial-and-privacy-rules)
9. [Non-functional requirements](#9-non-functional-requirements)
10. [Operating budget and service limits](#10-operating-budget-and-service-limits)
11. [Release acceptance and success measures](#11-release-acceptance-and-success-measures)
12. [Resolved product decisions](#12-resolved-product-decisions)
13. [Glossary](#13-glossary)
14. [References and change history](#14-references-and-change-history)

## 1. Confirmed decisions and launch defaults

### Confirmed decisions

| ID | Decision |
| --- | --- |
| C-01 | The product will serve solo individuals, households, and freelancers. All three groups belong in the first-release planning scope. |
| C-02 | The first release will support both manual financial entry and CSV imports. |
| C-03 | Automatic bank synchronization is a future implementation. |
| C-04 | The product will be available to users free of charge. |
| C-05 | The operating budget is approximately ₹4,000 per month for a small public launch. |
| C-06 | The user-facing website and the service that manages its data must remain independently deployable and may be hosted on different platforms. |
| C-07 | The project should demonstrate substantial engineering ability as the owner's primary résumé project, while working reliably for real users. |
| C-08 | Project documentation will be maintained as Markdown files in a dedicated documentation directory. |

### Accepted launch defaults

- Launch for India-focused use, with English, INR, Indian number/date presentation, and Asia/Kolkata as the default timezone. Users may select another timezone; account currency remains INR. Budgets use calendar months; the tax-planning year runs from April through March.
- A person has one private personal area, may create one private freelance area, and may belong to up to three households. A household supports up to ten adult members plus ten dependent aliases. User types can overlap under one login.
- Login accounts are for adults aged 18 or above. Adults may track dependent allowances without child logins; no dependent birth dates, contact details, or identity documents are collected.
- Freelancer support includes existing-invoice tracking, receipts, recorded withholding, reimbursements, equipment records, and a worksheet using a user-supplied annual tax estimate. Statutory tax calculation is future scope.
- Begin with a controlled rollout of up to 100 registered users. Validate a workload of 100 daily active users, 20 simultaneously active users, and 10,000 active financial events per area before expanding. These are release test conditions, not verified current capacity.

## 2. Product purpose and objectives

The product should help users answer: What came in? What went out? Where is my money? What do I owe or expect to receive? How much can I spend within my plan?

| ID | Objective | Evidence of success |
| --- | --- | --- |
| O-01 | Make everyday record keeping quick enough to sustain | Users can add and correct a routine transaction without assistance |
| O-02 | Produce trustworthy financial totals | Balances, budgets, reports, and exports agree for the same records and period |
| O-03 | Support shared household finances without sacrificing personal privacy | Members can understand shared costs and settlements while private records remain private |
| O-04 | Give freelancers visibility into receipts and outstanding client money | Invoice balances, cash received, recorded TDS, and reimbursements remain distinguishable |
| O-05 | Protect users' information and preserve their control over it | Access controls, recovery, export, and deletion work as described |
| O-06 | Operate sustainably as a free product | Normal launch operations fit the agreed budget and growth is monitored |
| O-07 | Demonstrate professional project quality | Requirements can be traced to working features and verified release outcomes |

The résumé objective should be supported by clear decisions and demonstrable results. Feature count alone is not a success measure.

## 3. User types and their needs

| User type | Typical transactions | Main workflows | Information the product must distinguish |
| --- | --- | --- | --- |
| Solo individual | Salary, groceries, rent, transfers between own accounts, credit-card purchases and repayments | Record income or spending, categorize it, manage accounts, and monitor monthly limits | The account affected, transaction purpose, category, date, and whether money moved internally |
| Household | Shared utilities, joint groceries, child allowances, member contributions, reimbursements | Record who paid and who benefited, split costs, settle balances, and control sharing | One shared purchase may have several payers and several beneficiaries, with separate amounts for each |
| Freelancer | Client receipts after TDS, outstanding invoices, reimbursable expenses, equipment purchases | Separate business and personal spending, link receipts to invoices, follow up unpaid amounts, and plan for taxes | Cash received, recorded withholding, outstanding client amounts, business-use share, and tax-review classification |

A freelancer may also manage a household and personal spending. Switching context must not duplicate transactions or accidentally share private financial details.

## 4. Roles and access boundaries

User type describes a person's needs. Role describes what that person is allowed to do in a particular finance area. The following roles apply to the first release.

| Role | Allowed responsibilities | Boundaries |
| --- | --- | --- |
| Visitor | Read the product description, privacy information, support information, and register or sign in | Cannot access financial records |
| Registered user | Manage their login, personal settings, private records, exports, and account deletion | Cannot access another user's private areas |
| Household owner | Create a household, manage invitations and membership, maintain shared settings, transfer ownership, and manage shared records | Ownership does not reveal members' private accounts, balances, or transactions |
| Household member | View household-shared records, add shared spending, manage their own contributions, and participate in settlements | Cannot change membership or freely overwrite another member's entries |
| Freelancer | Manage their own freelance area, client records, invoice tracking, and financial classifications | Does not gain administrator rights or access to another freelancer's information |
| Service operator | Maintain service health and handle support requests | Has no routine product permission to browse users' private finances; any exceptional operational access must be restricted and recorded |

Members may correct their own shared entries; the owner may correct shared entries with visible history and notice to affected members. A settlement is proposed by one adult party and confirmed by the other; the owner cannot confirm on another person's behalf. A dispute leaves that settlement unapplied. Corrections after confirmation create an explained adjustment rather than erasing settlement history.

An invitation grants no access until accepted. Removing a member ends future access promptly while preserving the shared financial history needed by remaining members. Ownership must be transferred before the sole household owner leaves, unless the household is being closed.

## 5. Release scope and feature list

**First-release scope** is the accepted launch requirements baseline. These features include unfinished or new work and must pass acceptance checks before being described as available.

| Area | First-release features | Later possibilities |
| --- | --- | --- |
| Access and onboarding | Registration, email verification, sign-in/out, password recovery, profile settings, finance-area setup | Additional sign-in providers and optional stronger sign-in methods |
| Accounts and records | Cash, bank, wallet, credit-card accounts; opening balances; income, expenses, transfers, refunds, and categories | Investments, richer debt management, automatic reconciliation |
| Data entry | Manual entry, editable records, documented CSV template, column mapping, preview, duplicate review | Automatic bank synchronization, statement PDF parsing, receipt recognition |
| Budgets and insights | Monthly category budgets, progress, threshold notices, date/account/category filters, clear reports | Rollover budgets, savings goals, richer forecasting |
| Recurring commitments | Recurring income and expenses, due dates, reminders, paid/skipped/paused states | Automatic matching against synchronized bank activity |
| Household finances | Invitations, joint accounts, multiple payers and beneficiaries, splits, reimbursements, settlements, private records | Multiple custom access roles, accountant/guest access, direct child accounts |
| Freelance finances | Client and invoice tracking, partial payments, recorded TDS, business/personal classification, reimbursements, equipment records, tax-planning worksheet | Statutory tax calculation, automated depreciation, GST workflows, invoice issuance and payment collection |
| Data control and support | CSV export, deletion, visible history for material shared changes, help, feedback, and privacy information | Additional report formats, attachments, richer support tools |
| Service quality | Accessible mobile use, secure access, verified backups, performance checks, monitoring, and controlled releases | Expanded capacity and more demanding availability commitments |

Automatic bank synchronization is explicitly future scope. The following are also excluded from the first release: moving real money, collecting bank credentials, filing tax returns, submitting government forms, guaranteed tax advice, native mobile applications, offline editing, live currency conversion, investment recommendations, and AI-generated financial decisions.

The application may record that a payment or settlement occurred elsewhere. Recording it does not execute that payment.

## 6. Functional requirements

Requirement identifiers provide a stable reference for later design, implementation, and acceptance checks. Unless stated otherwise, the following are first-release requirements.

### Access and onboarding

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-01 | Register, verify email ownership, and sign in | A new user can establish an account and receives clear guidance when verification is incomplete |
| FR-02 | Recover access and change credentials safely | Reset links expire after a documented period and cannot be reused; changing credentials has a clear effect on existing sessions |
| FR-03 | Sign out and end other sessions | Signing out removes private information from the active view; the user can revoke other active sessions |
| FR-04 | Set up and switch finance areas | The user chooses personal, household, or freelance activities and can add another area later without another login |
| FR-05 | Manage display preferences | Currency, date presentation, timezone, and reporting period are visible and consistent within the supported launch scope |

### Accounts and transactions

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-06 | Create and archive financial accounts | Users can distinguish cash, bank, wallet, and credit-card balances; archiving preserves existing history |
| FR-07 | Set opening balances and reconcile records | Starting money is distinguishable from newly earned income; corrections are identifiable rather than hidden changes |
| FR-08 | Add, view, edit, and remove transactions | Records have amount, date, account, type, category where applicable, and optional notes; destructive changes explain their effect |
| FR-09 | Manage categories | Users can create, rename, and archive categories without losing the meaning of historical records |
| FR-10 | Record transfers and card repayments | Money moving between tracked accounts does not create new income or duplicate spending; fees are recorded separately |
| FR-11 | Record refunds and corrections | Users can link a refund to the original purchase and see the corresponding effect on spending and budgets |
| FR-12 | Search and filter records | Date range, account, category, type, text, and relevant household/client filters work together and show the selected scope |

### CSV imports and exports

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-13 | Import from a documented CSV template or compatible mapped columns | Users choose the destination area/account and map dates, descriptions, amounts, and income/expense direction before saving |
| FR-14 | Preview and validate imports | Invalid dates, missing amounts, unsupported currencies, and unmapped values are explained against the affected rows |
| FR-15 | Review possible duplicates | Repeated files and likely matches against existing records are identified; ambiguous matches need user review and are not silently discarded |
| FR-16 | Confirm, monitor, and review an import | No financial records are created before confirmation; the result states exactly which rows were imported, skipped, or failed |
| FR-17 | Correct or undo imported records | Imported records remain identifiable; an undo shows which records can be removed and flags later edits, invoice links, or settlements requiring review |
| FR-18 | Export authorized data | Users can export selected records and periods to CSV; shared exports respect the same privacy boundaries as the on-screen view |

First-release import coverage includes ordinary account transactions in all three finance areas. Household split details, invoice allocations, and tax classifications are completed after import. Dedicated bulk templates for those richer details are deferred. Files must be UTF-8 CSV, at most 5 MiB (5,242,880 bytes) and 2,000 data rows, with a documented header and explicit date/amount interpretation.

The same physical movement must be linked to an existing transfer, invoice receipt, or settlement when appropriate, rather than recorded twice. The product must provide a review path when it cannot identify the relationship confidently.

### Budgets, reporting, and recurring commitments

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-19 | Set and revise monthly category budgets | A user selects a finance area and month, sees existing spending immediately, and cannot accidentally create conflicting duplicate budgets |
| FR-20 | Show budget progress and optional alerts | Spent, remaining, and exceeded amounts are clear; reaching the limit and exceeding it are distinct states |
| FR-21 | Provide understandable financial summaries | Income, spending, account balances, and period comparisons use explicit dates and scope; users can open the records behind a total |
| FR-22 | Distinguish actual, expected, and outstanding amounts | Forecasts, unpaid invoices, and unsettled household balances are visibly separate from cash already received or paid |
| FR-23 | Manage recurring income and expenses | Users can set an amount, frequency, start/end, and due day; edit future occurrences; and pause or stop a schedule |
| FR-24 | Review due items and record their outcome | An occurrence can be marked paid, received or skipped, and becomes overdue when its local due date passes; it creates or links to an actual transaction only once |
| FR-25 | Control reminders | Users choose supported in-app/email reminders, can disable optional notices, and can identify why a notice was sent |

The initial recurring frequencies are daily, weekly, monthly, and annual. A schedule due on a day absent from a particular month uses that month's final day, with the rule shown to the user. A forecast communicates its source and does not claim to predict all future spending.

### Household finances

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-26 | Create a household and manage membership | Owners can invite, remove, and transfer ownership; invitations can expire or be cancelled |
| FR-27 | Distinguish private and shared information | Personal records stay private by default; sharing requires an explicit action that explains which details will be visible |
| FR-28 | Record multiple payers and beneficiaries | A single shared purchase can have different payment contributions and consumption shares without becoming several separate purchases |
| FR-29 | Split shared costs | Equal, exact-amount, and percentage splits are supported; displayed shares must add up to the purchase total |
| FR-30 | Show and settle member balances | Members can see amounts owed and due, record partial settlements, and review confirmation or dispute status |
| FR-31 | Track shared funds and allowances | Joint funds, member contributions, and adult-recorded dependent allowances are distinguishable from consumption and personal advances |
| FR-32 | Preserve explainable shared history | Material edits, refunds, membership changes, and settlements identify who changed what and when without revealing unrelated private data |

Hiding a title alone does not make a transaction private. Private amounts, notes, categories, account balances, and identifying details must also be excluded from shared search, totals, exports, and notifications unless explicitly shared. If a member chooses to share an amount while hiding a description, the application must clearly describe that as limited disclosure.

A payment from a joint account uses household funds and does not automatically make an individual member a creditor. Member contributions to joint funds are internal funding movements, not consumption and not personal receivables. Joint-funded purchases allocate consumption to beneficiaries without making an adult member a creditor. Dependents have a responsible adult for any resulting obligation. An allowance moved into a tracked pocket account is an internal movement; an allowance paid to an untracked recipient is categorized once when paid.

Private spending should use private financial accounts. When an account and its balance are shared, hiding a purchase description cannot conceal every movement in that balance. The product must explain this limit before offering any masking option; it must not promise complete privacy for activity within a shared account.

### Freelance finances

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-33 | Classify personal, business, and mixed-use activity | Users can record a business-use share and keep private spending outside freelance reports |
| FR-34 | Track clients and existing invoices | Users can record client, invoice reference, date, due date, amount, and status; tracking an invoice does not itself record cash received |
| FR-35 | Allocate full or partial receipts | Receipts link to invoice balances, support multiple payments, and distinguish unallocated advances or overpayments |
| FR-36 | Record TDS and other explicit adjustments | Gross invoice settlement, cash received, and user-recorded withholding remain separate; recorded TDS is not presented as government-verified credit |
| FR-37 | Track reimbursable client costs | Users link an expense to a client, track the expected reimbursement, and link its recovery without losing the original cost |
| FR-38 | Identify equipment and possible deductions | Equipment purchases, business-use percentages, and user-selected tax-review labels are retained; the label does not automatically establish tax eligibility |
| FR-39 | Provide a tax-planning worksheet | Users record an estimated annual liability, withholding, tax payments, and planned payment dates, with the remaining planning amount and assumptions clearly shown |
| FR-40 | Provide freelance summaries and exports | Cash receipts, outstanding invoices, recorded withholding, business costs, reimbursements, and equipment purchases can be reviewed separately |

The FR-39 worksheet uses a user-entered annual tax estimate, potentially supplied by an accountant. It does not choose tax rates, claim legal eligibility for deductions, or compute statutory advance-tax instalments. Income-based statutory tax calculation is deferred. It will require a separate scope decision, supported taxpayer situations, and maintained tax-year rules.

Invoice tracking in this release refers to recording invoices issued elsewhere. Formal invoice generation, GST accounting, automated depreciation, government filing, and collection of client payments are outside the initial scope.

### Data control and user support

| ID | Requirement | Expected outcome |
| --- | --- | --- |
| FR-41 | Explain product behavior and offer help | Users can find guidance for imports, transfers, splits, forecasts, invoice receipts, and common errors |
| FR-42 | Provide a working feedback/support channel | Users can report an issue without sending passwords or an entire financial history; response expectations are published |
| FR-43 | Export and delete an account | Users can export first, understand consequences, and request deletion; shared-record handling and backup retention are disclosed |
| FR-44 | Publish truthful service information | Privacy information, terms, limits, and service notices are reachable; no placeholder control or unsupported marketing claim is presented as a working feature |

## 7. Core user workflows

### A. Start using the product

1. Register, verify email ownership, and sign in.
2. Choose relevant finance areas and review their privacy boundaries.
3. Create an account and enter its starting balance.
4. Add the first transaction or import a CSV file.
5. Review the resulting balance and optionally set a budget.

Completion: the user understands which area and account contain the record and can find it again. Unfinished onboarding can be resumed.

### B. Record and correct a personal expense

1. Select the account, amount, date, and category; optionally add notes.
2. Save and wait for a clear success or failure result.
3. Review the updated account balance, spending summary, and relevant budget.
4. Correct or remove the record if necessary and inspect the revised totals.

Completion: all affected views agree. A failed save preserves entered information and supports a safe retry.

### C. Import a CSV statement

1. Choose the destination account and upload a supported file.
2. Review column mapping, amount direction, and date interpretation.
3. Resolve invalid rows and review suspected duplicates or transfer matches.
4. Confirm the chosen rows; display progress where needed.
5. Review imported, skipped, and failed counts and find the resulting records.

Completion: users can account for every submitted row. Retrying after an interruption does not silently repeat completed entries. Choosing to import only valid rows must be explicit.

### D. Split and settle a household purchase

1. Create a shared purchase for ₹1,200.
2. Record that A paid ₹800 and B paid ₹400.
3. Record that A and B benefited by ₹300 each and C by ₹600.
4. Show A is due ₹500, B is due ₹100, and C owes ₹600 for this purchase.
5. Record and confirm C's settlements of ₹500 to A and ₹100 to B.

Completion: the purchase remains ₹1,200 of household spending, the settled obligations become zero, and unrelated private account details remain hidden. The product records settlements made elsewhere.

### E. Track a freelance invoice paid after withholding

1. Record an existing invoice for ₹10,000.
2. Record a receipt of ₹9,000 and link it to that invoice.
3. Record ₹1,000 as withholding reported by the user, with an optional reference.
4. Review ₹10,000 accounted for against the invoice, ₹9,000 cash received, and ₹1,000 recorded withholding.
5. If the cash receipt was imported, link that record instead of adding a second receipt.

Completion: cash and recorded withholding remain distinct, and the invoice balance is explainable. The figures are illustrative and do not prescribe a TDS rate or verify a tax credit.

### F. Plan for tax payments

1. Select the planning year and enter the user's estimated annual tax liability.
2. Review recorded withholding and tax payments already made.
3. Show the remaining planning amount, with its inputs and calculation visible.
4. Let the user enter planned payment dates and optional reminders.
5. Recalculate when the user updates the estimate or records another payment.

Completion: the worksheet shows its assumptions and separates an estimate from a filing or official demand. Excess recorded payments are shown separately and are not promised as a refund.

### G. Leave a household or delete an account

1. Show the user's membership, ownership, and unsettled shared obligations.
2. Explain export options and the effect on personal and shared history.
3. Transfer household ownership or close the household where necessary.
4. End the relevant access and confirm the action's status.
5. For account deletion, apply the disclosed deletion and retention policy and provide completion information.

Completion: a former member loses future household access, private data follows the deletion policy, and retained shared records do not expose deleted private details. An unsettled balance must not create indefinite account lock-in.

## 8. Financial and privacy rules

| ID | Rule |
| --- | --- |
| BR-01 | Each report clearly states its finance area, time period, and included accounts. Combined views count each underlying financial event only once. |
| BR-02 | Opening balances, transfers between the user's accounts, and household funding movements are distinguished from new income or consumption. |
| BR-03 | Credit-card purchases create spending; repayment reduces the card amount owed and the paying account balance without repeating that spending. Interest and fees are separate expenses. |
| BR-04 | Money uses the currency's supported smallest unit consistently. Split-rounding differences are assigned transparently so the shares equal the total. |
| BR-05 | Total payer contributions and total beneficiary shares each equal the shared purchase amount. Paying and benefiting are separate facts. |
| BR-06 | Confirmed household settlements reduce obligations; they do not create a second shared purchase. Proposed or disputed settlements remain distinguishable and do not appear fully settled. A later refund or correction visibly adjusts affected balances. |
| BR-07 | Shared and personal views of one purchase are linked. A member's payment contribution and their share of consumption must not both be added as personal spending. |
| BR-08 | A future recurring occurrence is a plan until an actual transaction is recorded or linked. Repeating the same action cannot create another copy of that occurrence. |
| BR-09 | An invoice amount, cash receipt, recorded withholding, and unpaid balance are separate measures. Imported receipts must be linkable to existing invoices and payments. |
| BR-10 | Reimbursements retain the original cost and its recovery. Equipment cost and a tax deduction are not assumed to be identical. |
| BR-11 | The tax worksheet shows the annual estimate minus user-recorded withholding and tax already paid; negative results are displayed as an excess planning amount. It does not calculate statutory instalment liability. |
| BR-12 | Account balances include opening money and subsequent movements. Income minus expenses is labelled as a period surplus/deficit and is not presented as full net worth. |
| BR-13 | Dates retain the user's intended transaction day. Budgets and recurring rules use the agreed reporting timezone and calendar rules. |
| BR-14 | Household membership does not imply access to personal or freelance finances. Privacy rules apply equally to screens, searches, totals, exports, reminders, and support access. |
| BR-15 | Financial records cannot become accessible to another person because a username or email changes or is reused. |
| BR-16 | Users are warned before changes affecting shared obligations or previously linked records. The resulting financial history remains understandable. |

## 9. Non-functional requirements

These requirements describe how well the product must work. Numerical values are adopted release acceptance targets, not measured achievements or public service guarantees. Launch requires evidence that they are achievable within the operating budget.

| ID | Quality requirement | Acceptance condition |
| --- | --- | --- |
| NFR-01 | Financial correctness | All agreed money examples and rounding cases produce exact, consistent balances, reports, budgets, and exports |
| NFR-02 | Confidentiality and access | Verification with separate users and households finds no unauthorized access or private-data disclosure through any supported workflow |
| NFR-03 | Account protection | Recovery, credential changes, sign-out, sensitive actions, and repeated failed sign-in attempts behave according to documented security rules |
| NFR-04 | Data protection | Private information is protected during transfer and storage, including backups; secrets and detailed financial records are excluded from routine diagnostics |
| NFR-05 | Usability | A new user can complete onboarding, record an expense, and understand the resulting balance without developer assistance; common data-entry errors receive useful guidance |
| NFR-06 | Mobile and accessibility | Core tasks work with touch, keyboard, and assistive reading tools; target WCAG 2.2 Level AA, including clear focus, labels, contrast, and errors |
| NFR-07 | Responsiveness | At the agreed launch workload, at least 95% of routine page loads, searches, and saves finish within 3 seconds on a representative mid-range Android phone with 10 Mbps download, 2 Mbps upload, and 150 ms round-trip latency |
| NFR-08 | Import performance | Preview and validate a supported CSV of up to 2,000 rows and 5 MiB within 60 seconds, with visible progress |
| NFR-09 | Availability | Service availability target of 99.5% per calendar month, measured against agreed critical user journeys and including scheduled service downtime |
| NFR-10 | Recovery | Daily recoverable backups, with at most 24 hours of records at risk after a major failure and restoration targeted within 8 hours; a successful recovery exercise is required before launch |
| NFR-11 | Safe failure and concurrency | Interrupted saves/imports do not silently lose or duplicate records; conflicting edits are explained rather than silently overwriting another person's changes |
| NFR-12 | Growth within limits | Performance is verified against an agreed volume of records and simultaneous activity; limits are visible and reaching them preserves existing records and export access |
| NFR-13 | Operational visibility | Service failures, repeated errors, unusual usage, backup failures, and costs are detectable; the operator has a documented response procedure |
| NFR-14 | Release quality | Every released feature has documented acceptance evidence; unresolved defects causing wrong financial totals, unauthorized access, or data loss block public release |
| NFR-15 | Independent delivery | The website and its data-management service can be hosted and updated separately while preserving agreed user behavior and compatibility |
| NFR-16 | Efficient delivery | Page-download size and loading performance are checked before release; significant regressions are investigated rather than accepted without explanation |
| NFR-17 | Data control and retention | Export, deletion, shared-history retention, temporary imports, and backup expiry follow published rules; no indefinite retention is implied |
| NFR-18 | Sustainable cost | Normal operations target approximately ₹4,000 per month, including taxes, domain renewal averaged monthly, and contingency; spending beyond this baseline needs a recorded funding decision |

The accessibility reference for NFR-06 is the [W3C WCAG 2.2 quick reference](https://www.w3.org/WAI/WCAG22/quickref/). Meeting this target requires verification; referencing the standard does not establish compliance.

The number of registered users alone is not a capacity target. The launch test workload is 100 daily active users and 20 simultaneously active users, with up to 10,000 active events and 20 financial accounts per area. Include a mixture of reads, writes, reports, and one maximum-size import. Expand registration beyond 100 only after reviewing measured performance, costs, and support demand.

## 10. Operating budget and service limits

The confirmed operating budget is approximately ₹4,000 per month. It is a funding constraint for a small public launch, not a guarantee of unlimited usage or a particular number of users.

Planning should account for website hosting, the running application service, financial-data storage, backups, essential emails, basic monitoring, domain renewal, and any applicable fees or taxes. Treat ₹4,000 as the all-inclusive monthly planning limit, including applicable taxes, renewal costs averaged monthly, and contingency. Development time and optional paid development tools are separate from this operating estimate.

Priority goes to protecting financial data, preserving recoverability, keeping core workflows available, and supporting account-recovery messages. Optional high-volume notifications, larger imports, richer reports, and expanded access should remain within measured capacity.

Any usage limits must be stated in plain language before users encounter them. Reaching a limit must not silently delete records. Increasing spending beyond the agreed budget requires an explicit project-owner decision; growth must not create an unannounced financial commitment.

## 11. Release acceptance and success measures

### Public-release acceptance

- All three user groups can complete their agreed first-release journeys.
- Manual entry and CSV import both work through creation, correction, failure recovery, and export.
- Transfers, refunds, household splits, settlements, invoice receipts, and recorded withholding pass the financial examples in this document.
- Private information stays private when a person belongs to multiple finance areas or leaves a household.
- Sign-out, recovery, credential changes, and deletion are verified with realistic user histories.
- Every visible control and advertised feature works; unfinished features are not advertised as available.
- Accessibility, responsiveness, and capacity checks use the agreed launch conditions.
- Backups have been restored successfully and support/incident responsibilities are known.
- Monthly cost has been estimated for the measured workload and fits the agreed budget.
- The resolved decisions below are reflected consistently in the released product, user guidance, and service policies.

### Product success measures

| Measure | What to observe |
| --- | --- |
| First-use completion | Whether a new user can create an account and record or import useful data |
| Continued usefulness | Whether users return to record activity and review budgets or outstanding amounts |
| Import reliability | Confirmed imports completed accurately, rejected-row clarity, and duplicate problems |
| Household usefulness | Whether members understand balances and resolve settlements without external explanations |
| Freelancer usefulness | Whether users can explain invoice balances, receipts, withholding, and recoverable costs |
| Trust | Financial-correction reports, privacy complaints, recovery failures, and unresolved support issues |
| Sustainability | Actual monthly spend, service availability, and whether capacity limits are being approached |

Before public launch, at least 4 of 5 representative participants must complete onboarding and a core task without developer assistance, with every user group represented. Track continued use over the first 30 days to establish a retention baseline rather than inventing a retention guarantee. Measurement should use the minimum necessary information and should not collect transaction descriptions or amounts merely for product analytics.

## 12. Resolved product decisions

All decisions D-01 through D-12 are resolved under the project owner's authorization. These defaults complete the first-release baseline. Future changes belong in the change history rather than an untracked implementation exception.

| ID | Topic | Adopted decision |
| --- | --- | --- |
| D-01 | Region, language, currency | India-focused, English, INR; default Asia/Kolkata; calendar-month budgets and April–March planning years |
| D-02 | Finance areas and membership | One personal area, one optional freelance area, up to three households per adult; ten adult members and ten dependent aliases per household; twenty financial accounts per area |
| D-03 | Imports | UTF-8 CSV only, maximum 2,000 data rows and 5 MiB; generic column mapping; richer split/invoice metadata completed after import; no PDF/spreadsheet-binary imports |
| D-04 | Tax planning | User-entered annual tax estimate, recorded withholding/payments, and user-chosen reminder dates; no statutory liability, instalment, GST, or depreciation calculation |
| D-05 | Household rules | Members edit their entries, owner manages shared entries with history; two-party confirmation for settlements; no owner override of another person's confirmation; joint contributions create no member receivable; dependent obligations belong to a nominated adult |
| D-06 | Deletion and retention | Revoke access immediately on deletion request; purge private active data within 30 days; backups expire within 35 days of creation; shared records use a non-identifying former-member label after deletion. Retain shared history while the household is active; after 24 months without member activity, give 30 days' notice then close and purge within 30 days. Raw imports expire within 24 hours, generated exports within 24 hours, and non-financial security logs within 30 days. Publish these limits before collecting real data |
| D-07 | Dependents | Adult accounts only; dependent aliases and responsible-adult links, with no child login or sensitive child identity collection |
| D-08 | Reminders | In-app notices and opt-in email; one optional email digest per user per day, with lower aggregate sending limits when required by the provider; security/recovery messages take priority; no SMS or push notifications initially |
| D-09 | Budget | Approximately ₹4,000/month including taxes, averaged annual renewal, and reserve; no automatic spending increase |
| D-10 | Launch and capacity | Start at 100 registered users; test 100 daily active and 20 simultaneously active users, 10,000 active events/area, and maximum-size imports; larger access requires capacity and cost review |
| D-11 | Authentication | Email verification, secure password recovery, session revocation, and recent password reauthentication for sensitive actions; optional multi-factor/social sign-in deferred; service-operator provider accounts require multi-factor protection |
| D-12 | Support and success | Project owner operates support; acknowledge routine requests within two business days, handle security/data-loss incidents as priority work when alerted; no 24/7 support promise. Require 4/5 successful independent user trials, track first-30-day usage, and keep zero unresolved release-blocking correctness/privacy defects |

Deletion does not erase amounts other household members need to understand their shared records, but private financial-account links and personal identity are removed. Already downloaded exports and information previously seen by another authorized member cannot be recalled. This is explained before sharing and before deletion.

## 13. Glossary

| Term | Meaning in this product |
| --- | --- |
| Finance area | A personal, household, or freelance collection of financial records with clear access boundaries |
| Financial account | A tracked cash holding, bank account, wallet, or credit-card account; distinct from the login account |
| Payer | The person or shared fund that supplied money for a purchase |
| Beneficiary or consumer | The person assigned a share of the benefit or cost of a purchase |
| Settlement | A recorded payment that reduces an amount owed between household members |
| Reimbursement | Recovery of a cost initially paid on behalf of another person or client |
| Receivable | An amount still expected from a client |
| TDS | Tax deducted at source; the product records the amount reported by the user and does not independently verify government credit |
| Capital purchase | Equipment or another longer-lived business purchase tracked separately for review; tax treatment is not inferred solely from this label |
| Tax-planning worksheet | A planning view based on declared inputs, separate from a statutory tax calculator or tax return |
| CSV | A text-based table file commonly exported from spreadsheets and financial services |
| Acceptance condition | An observable result used to decide whether a requirement has been met |

## 14. References and change history

Product scope comes primarily from the project owner's decisions and examples. External references provide context and do not turn this specification into tax advice or a compliance certification.

- [W3C guidance for meeting WCAG 2.2](https://www.w3.org/WAI/WCAG22/quickref/) informs the accessibility target.
- [Income Tax Department guidance on tax payments](https://www.incometax.gov.in/iec/foportal/help/all-topics/e-filing-services/tax-payments) distinguishes withholding and advance/self-assessment payments and identifies applicable-year considerations. This document intentionally specifies no statutory rates, thresholds, or due dates. Any future automated tax calculation must use applicable official guidance for its supported year and user circumstances.

References reviewed on 30 October 2026. Recheck time-sensitive tax information before implementing or publishing tax calculations.

| Version | Date | Change |
| --- | --- | --- |
| 0.1 | 30 October 2026 | Initial non-technical product scope and requirements draft covering all three user groups, first-release manual/CSV entry, future bank synchronization, and the approximate ₹4,000 monthly operating budget |
| 1.0 | 30 October 2026 | Finalized all twelve product decisions under owner authorization; adopted launch limits, retention rules, tax-worksheet scope, support expectations, and quality targets; technical specification added separately |
