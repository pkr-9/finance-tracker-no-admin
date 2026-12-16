import { Link, useSearchParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { useAccountsQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useReportSummaryQuery } from './reportApi';
import { reportFilters } from './filters';
import { ReportFilters } from './ReportFilters';
import { SummaryContent } from './ReportContent';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
export function Component() { return <FinanceArea>{(scope, area) => <Dashboard scope={scope} area={area} />}</FinanceArea>; }
function Dashboard({ scope, area }: { scope: Scope; area: Workspace }) {
  const [params] = useSearchParams(); const report = useReportSummaryQuery({ ...scope, filters: reportFilters(params) }); const accounts = useAccountsQuery({ ...scope, includeArchived: true });
  return <><PageHeading>{`${area.name} dashboard`}</PageHeading><p>Review recorded income, spending and balances. Dates follow {area.timezone}.</p><ReportFilters accounts={accounts.currentData ?? []} />
    {report.error && <ErrorNotice error={report.error as ApiError} retry={() => { void report.refetch(); }} />}{!report.currentData && !report.error && <p role="status">Loading report…</p>}
    {!report.error && report.currentData && <><SummaryContent report={report.currentData} /><Link to={`/w/${scope.workspaceId}/reports?${new URLSearchParams({ from: report.currentData.scope.from, to: report.currentData.scope.to, ...(report.currentData.scope.accountId ? { accountId: report.currentData.scope.accountId } : {}) })}`}>Explore categories and trends</Link></>}
  </>;
}
