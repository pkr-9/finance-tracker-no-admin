import { lazy, Suspense, useState } from 'react';
import { ExportButton } from '../exports/ExportButton';
import { useSearchParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { useAccountsQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import { useReportCategoriesQuery, useReportTrendsQuery } from './reportApi';
import { reportFilters } from './filters';
import { ReportFilters } from './ReportFilters';
import { MetricValue } from './ReportContent';
import { formatDate } from '../../shared/dates';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import type { ApiError } from '../../api/errors';
const TrendChart = lazy(() => import('./TrendChart'));
export function Component() { return <FinanceArea>{scope => <Reports scope={scope} />}</FinanceArea>; }
function Reports({ scope }: { scope: Scope }) {
  const [params] = useSearchParams(); const filters = reportFilters(params); const [chart, setChart] = useState(false);
  const categories = useReportCategoriesQuery({ ...scope, filters }); const trends = useReportTrendsQuery({ ...scope, filters }); const accounts = useAccountsQuery({ ...scope, includeArchived: true });
  return <><PageHeading>Categories and trends</PageHeading><p>Refunds reduce spending on the refund date. Select an amount to see its recorded transactions.</p><ReportFilters accounts={accounts.currentData ?? []} trend />
    {!categories.error && categories.currentData && <ExportButton key={params.toString()} scope={scope} filters={{ from: categories.currentData.scope.from, to: categories.currentData.scope.to, accountId: filters.accountId }} />}
    <section className="account-section"><h2>By category</h2>{categories.error && <ErrorNotice error={categories.error as ApiError} retry={() => { void categories.refetch(); }} />}{!categories.currentData && !categories.error && <p role="status">Loading categories…</p>}
      {!categories.error && categories.currentData && (categories.currentData.items.length === 0 ? <p>No income or spending for this period.</p> : <div className="table-scroll" tabIndex={0} role="region" aria-label="Category report"><table><caption>{formatDate(categories.currentData.scope.from)} – {formatDate(categories.currentData.scope.to)}</caption><thead><tr><th scope="col">Category</th><th scope="col">Income</th><th scope="col">Spending after refunds</th></tr></thead><tbody>{categories.currentData.items.map(c => <tr key={c.categoryId}><th scope="row">{c.name}{c.archived && ' (archived)'}</th><td><MetricValue metric={c.income} label={`${c.name} income`} /></td><td><MetricValue metric={c.consumption} label={`${c.name} spending`} /></td></tr>)}</tbody></table></div>)}
    </section><section className="account-section"><h2>Over time</h2>{trends.error && <ErrorNotice error={trends.error as ApiError} retry={() => { void trends.refetch(); }} />}{!trends.currentData && !trends.error && <p role="status">Loading trends…</p>}
      {!trends.error && trends.currentData && <><p>{trends.currentData.bucket === 'DAY' ? 'Daily' : 'Monthly'} totals include periods with no activity. Partial months use only the selected dates.</p><Button onClick={() => setChart(!chart)} aria-expanded={chart}>{chart ? 'Hide chart' : 'Show chart'}</Button>{chart && <Suspense fallback={<p role="status">Loading chart…</p>}><TrendChart report={trends.currentData} /></Suspense>}
        <p>On narrow screens, scroll the table sideways to see all columns.</p><div className="table-scroll" tabIndex={0} role="region" aria-label="Trend report"><table className="trend-table"><caption>Exact trend amounts, {formatDate(trends.currentData.scope.from)} – {formatDate(trends.currentData.scope.to)}</caption><thead><tr><th scope="col">Period</th><th scope="col">Income</th><th scope="col">Spending</th><th scope="col">Period surplus</th><th scope="col">Cash inflow</th><th scope="col">Cash outflow</th><th scope="col">Net account change</th></tr></thead><tbody>{trends.currentData.items.map(t => <tr key={t.start}><th scope="row">{formatDate(t.from)}{t.to !== t.from && ` – ${formatDate(t.to)}`}</th>{(['income', 'consumption', 'periodSurplus', 'cashInflow', 'cashOutflow', 'netCashChange'] as const).map(key => <td key={key}><MetricValue metric={t[key]} label={`${t.from} ${key}`} /></td>)}</tr>)}</tbody></table></div></>}
    </section></>;
}
