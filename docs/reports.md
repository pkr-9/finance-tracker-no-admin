# Reports, dashboard and scoped search

M08 implementation handoff, 4 November 2026. See [module status](module-status.md) and [verification evidence](m08-verification.md). This guide describes implemented behavior; future module providers are not available yet.

## Ownership and entry points

`modules/reporting/application/ReportService` assembles report DTOs inside one 30-second database transaction. `ReportController` owns four authenticated, verified-user GET operations. `LedgerReportRead` is the ledger's public aggregate port; `JdbcLedgerReports` owns SQL. Reporting cannot import ledger infrastructure, JDBC or legacy analytics, enforced by architecture tests. Existing legacy analytics stays isolated for M20 migration fixtures.

| Operation | Route after `/api/v1` | Inputs |
| --- | --- | --- |
| REPORT-SUMMARY | `/workspaces/{w}/reports/summary` | `from`, `to`, optional `accountId` |
| REPORT-CATEGORIES | `/workspaces/{w}/reports/categories` | Same scope |
| REPORT-TRENDS | `/workspaces/{w}/reports/trends` | Same scope; `bucket=DAY` or `MONTH`, default MONTH |
| REPORT-OVERVIEW | `/reports/overview` | `from`, `to`; separate authorized areas, no aggregate grand total |

Each optional date defaults to the corresponding boundary of the current month in the area's IANA timezone. The overview uses the UTC month, clearly labelled, and sends one common date range to each area. Dates are inclusive ISO calendar dates; maximum 366 days. Invalid dates/ranges/buckets return 400. No timestamp conversion changes an entered financial date. Monthly buckets clip drill-down dates to the requested range; empty day/month buckets contain exact zero amounts.

Money is an exact decimal string, including negative consumption and large aggregate values. The generated `SummaryReport`, `CategoryReport`, `TrendReport`, `OverviewReport`, `Metric` and `DrillDown` types replace browser-side legacy totals. A metric carries `amount`, `available`, its definition and scoped drill-down. An unavailable future actual measure has null amount and no drill-down, not a fabricated zero.

## Canonical financial projection

Flyway V8 adds `report_effects.account_id`. Existing basic income, expense and refund effects are attributed to their originating non-reversal posting. A reversal retains the original account even if its replacement moves to another account. The migration temporarily suspends only the immutable-effect update trigger during backfill, restores it, and adds a constraint trigger requiring matching reversal account attribution. Existing workspace/account foreign keys remain enforced. New ledger writes infer the basic movement's account; specialized future writers can set an explicit account which must occur in their postings.

Three ledger-owned views form the reusable actual-report contract:

1. `ledger_report_effects`: net original and reversed effects by workspace, event, account, category, effect type and effective date; omit net-zero groups.
2. `ledger_report_movements`: net account postings by workspace, event, account, effective date and event kind; omit net-zero groups.
3. `ledger_report_contributions`: signed rows keyed by the same scope plus `report_scope=AREA|ACCOUNT` and `measure`. This is shared by SQL aggregation, report drill-down and the future export projection.

Cash direction is classified **after netting revisions**. Filtering raw postings by positive/negative sign before reversal cancellation would manufacture cash inflows/outflows from a correction. Do not do that in a consumer.

| Measure | Implemented calculation |
| --- | --- |
| Income | Signed INCOME effects; excludes openings, transfers, refunds and expectations |
| Spending / consumption | Signed CONSUMPTION effects; a refund is negative on its actual refund date |
| Period surplus | Income minus consumption; not net worth or an account balance |
| Area cash inflow/outflow | Positive / absolute negative net movements, excluding OPENING, ADJUSTMENT, TRANSFER and TRANSFER_LEG |
| Individual-account cash inflow/outflow | All positive / absolute negative net movements, including openings, transfers and adjustments |
| Net account change | All signed movements during the selected range |
| Opening / adjustment / transfer movements | Separate signed movements of those kinds; same-area transfers cancel at area scope |
| Starting position | All signed postings strictly before `from` |
| Closing position | All signed postings up to and including `to` |
| Card amount owed | `max(-closing position, 0)` for credit cards |

Starting position plus net account change equals closing position. Period surplus excludes future capital, tax and reimbursable-cost classifications; each remains a distinct actual measure when its owning module integrates. Neither expected receipts nor outstanding obligations enter actual totals. Archived accounts/categories retain historical activity; category labels come from current metadata. Credit-card repayment is a transfer, so a purchase is counted once as spending. These area cash figures describe recorded account movements, including card charges/refunds, rather than a bank-only cash-flow statement. A bank/cash account filter includes that account's repayments and other transfers on their actual dates; the UI discloses this distinction.

## Authorization and consistency

Every read rechecks the current verified actor, session and active membership inside the transaction. Foreign/closed areas and foreign accounts return 404 without details. Summary, categories and trends reauthorize through `WorkspaceAccess`; household adults can read the shared area, never another adult's private accounts. Account selection does not grant access.

The overview lists only authorized areas, acquires their workspace locks in UUID order, then reads each separately. It never combines private and household totals. Its household-consumption extension is separate from payer cash. Mutations use the existing actor/workspace locking order, so aggregate totals and positions are consistent within a response. No report endpoint writes financial records or persists browser financial data.

## Drill-down and search

`GET /workspaces/{w}/transactions` accepts optional `reportMeasure` from `LedgerReportRead.Measure` alongside the existing dates/account/category/title/type/source filters. It joins canonical contributions, groups by event, excludes zero contributions, and returns a signed decimal `reportContribution` beside the ordinary positive transaction amount. Cursors bind actor, area, range, measure and filters; switching measure invalidates a cursor. Page size stays capped at 100. An October purchase and November refund therefore drill into separate periods, with a negative November contribution.

Ordinary account/category filters now ignore reversed rows on posted current revisions. Voided records still retain their history filters. This prevents a corrected transaction moved to another account/category appearing under its former classification.

The frontend keeps allowed search filters in URL parameters, including pagination and report measure. Reload/back navigation preserves them. Applying ordinary filters preserves the report measure; an explicit button clears it. Extra title/type/source filters narrow the selected measure, so a narrowed page is not labelled as the full report total.

## Frontend routes and API triggers

| Route / action | Calls and behavior |
| --- | --- |
| `/overview` | Verified actor; REPORT-OVERVIEW, common range, separate area sections; links to area dashboard with explicit dates |
| `/w/:workspaceId/dashboard` | FinanceArea authorization, account selector including archives, REPORT-SUMMARY; linked metric cards and historical position table |
| `/w/:workspaceId/reports` | Authorized area, REPORT-CATEGORIES and REPORT-TRENDS; date/account/interval URL filters, exact tables and drill-downs |
| Show chart | Loads `TrendChart` lazily; no extra financial request and no all-record aggregation |
| Metric click | Navigates to transaction list using server-provided range/account/category/measure |
| Ledger write | Invalidates Reports tags for every affected area, including both sides of an owned transfer and overview subscriptions |
| Area change / session change | Existing store listener aborts requests and clears private caches; `currentData` avoids showing another filter's data |
| Area metadata/membership write | Workspaces tags refresh scoped report metadata and overview |

`reportApi` derives its types from generated OpenAPI. Cache keys include the actor and workspace. Overview subscribes to the actor's area-list tag and each returned area's report tag. Charts use Decimal ratios and convert only bounded display coordinates to JavaScript numbers. The SVG is decorative beside the complete table, with labelled colors and negative-value direction. Tables have captions, row/column headers and keyboard-scrollable regions. Routes and the optional chart have separate chunks; no new dependency was added.

## Extension contract for later modules

`ReportContribution` supplies `id`, section `group`, optional `actualMeasures` capabilities, and a bounded `read(Context)` result. Context includes the verified actor and resolved report scope; overview context has a null workspace ID. Providers must own any additional authorization and private-account masking, use the caller transaction, and avoid duplicate counting. At most 100 items per provider; duplicate source IDs fail closed. No provider is installed by M08.

| Owner | Integration required |
| --- | --- |
| M09 budgets | Read canonical signed consumption for category/month; keep budgets separate from report totals |
| M10 recurrence | EXPECTED provider for due/expected items; no automatic addition to actual money |
| M11 household | HOUSEHOLD_SHARES provider for the actor's consumption allocation, independent of payer cash; account-filtered share section is explicitly excluded |
| M12 settlements | HOUSEHOLD_OBLIGATIONS reports the requester's signed balance through the end date. Confirmed payments affect obligations. Linked private cash remains in its own account. |
| M13 invoices | Outstanding receivables/provider; actual receipts through canonical ledger effects |
| M14 classifications | Enable actual reimbursement/capital/tax/reimbursable-cost measures and verify cash/consumption exclusions |
| M16 exports | Reuse authorized canonical contribution queries in one export snapshot; verify signed totals against report and drill-down fixtures |

`Supplement.status` is AVAILABLE, NOT_AVAILABLE or EXCLUDED_BY_ACCOUNT_FILTER. Providers must not query missing tables before their module ships. Their writes must invalidate every dependent personal/shared report cache, including personalized projections that read another authorized area. M11–M14 own regression evidence for their new contributions, particularly private funding and account-attribution semantics.

## Verification and operations

`ReportsIT` uses real sessions/PostgreSQL to verify exact totals, corrections/reclassification, voids, actual-date refunds, card payments, owned transfers, positions, archived names, leap dates/timezones, membership removal and cursors. It upgrades a V7 fixture with a moved correction to V8 and checks immutable/exact reversal constraints. A 10,000-event fixture checks daily response cardinality, 100-item drill pages, export-ready contribution sums and an indexed selective query plan. `target/report-query-plan.json` is a local evidence artifact, not a user-data export.

Run the normal backend `clean verify`, contract regeneration, frontend lint/typecheck/unit/build/budgets and Playwright suites. `reports-live-smoke.mjs` requires `PFT_LOCAL_REPORT_SMOKE=1`, the local-profile packaged API with isolated `finance_m08_smoke` database, PostgreSQL/Mailpit providers, frontend on localhost:5173 and the pinned browser. It creates synthetic adults and records only; never point it at live user data. See the evidence file for executed results rather than treating this reproduction procedure as proof.

Report SQL is bounded by launch limits (20 accounts, 10,000 normal active events, closure reserve); responses are aggregates rather than ledger dumps. The selective plan fixture is not a production load benchmark. M19/M21 still own deployed performance, monitoring, capacity and recovery qualification. No public deployment, CSV export, budget or future provider is claimed here.

## M10 expected contribution update

The [recurring provider](recurring.md) now supplies EXPECTED income/expense separately from actuals. Each source includes `complete` and nullable `coverageNote`. The UI warns about pending or beyond-horizon totals. M10 reauthorizes area access and scopes amounts/coverage by account and applied revision; no expected row enters ledger/budget totals.

## M11 shared projections

HOUSEHOLD_SHARES is now provided by HouseholdReports for personal-area and overview contexts, using current household membership and recorded responsible-adult snapshots. It is separate from private ledger consumption and excluded for account filters. Joint contributions, tracked allowances and private funding are funding/transfer movements, not ordinary area income/consumption. See the [household handoff](household.md) and the [M12 outstanding balance definition](settlements.md#membership-and-reporting-boundaries).

## Freelance receivables (M13)

The whole freelance workspace summary includes two amounts in OUTSTANDING. Invoice receivables use the report end date. User-recorded withholding uses the allocation's withholding date within the inclusive report period. Income still comes from actual ledger effects. Linking an existing cash receipt therefore leaves income unchanged. See the [freelance guide](freelance-receivables.md).

## Freelance business projections (M14)

The canonical `ledger_report_effects` projection now applies freelance cost classification and excludes reimbursement recovery from cash revenue. The invoice-only linkage rule above still applies; allocating receipt cash to a claim changes its revenue/recovery split while preserving its bank posting. Operating consumption uses the rounded business-use share. Equipment, tax and reimbursable costs have separate measures, available only for FREELANCE areas. Category budgets and transaction contribution views use the same projection. Backdated refunds recalculate cumulative business-share rounding and notify the affected budget months.

The Business page adds exact client allocation sums, equipment share, personal-use costs and claim balances. Its current claim balance and report-end invoice balance have different time bases, which are stated in the metric definitions. A client cost filter follows the explicit classification, including linked refunds. See [business records](freelance-business.md) for rounding, correction, worksheet and export contracts.
