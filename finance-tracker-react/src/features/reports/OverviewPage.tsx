import { useSelector } from 'react-redux';
import { Link, useSearchParams } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { ProtectedPage } from '../identity/ProtectedPage';
import { useReportOverviewQuery } from './reportApi';
import { ReportFilters } from './ReportFilters';
import { SummaryContent, SupplementView } from './ReportContent';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
export function Component() { return <ProtectedPage verified><Overview /></ProtectedPage>; }
function Overview() {
  const actorId = useSelector((s: RootState) => s.identity.session!.user.id); const [params] = useSearchParams();
  const report = useReportOverviewQuery({ actorId, filters: { from: params.get('from') || undefined, to: params.get('to') || undefined } });
  return <div className="page narrow"><PageHeading>Your financial overview</PageHeading><p>Each area is shown separately. Shared household payments are not your personal consumption. Blank dates use the current UTC month so all areas share one period.</p><ReportFilters />
    {report.error && <ErrorNotice error={report.error as ApiError} retry={() => { void report.refetch(); }} />}{!report.currentData && !report.error && <p role="status">Loading overview…</p>}
    {!report.error && report.currentData && <>{report.currentData.areas.length === 0 && <p>No finance areas yet. <Link to="/areas">Create your first area</Link>.</p>}{report.currentData.areas.map(area => <section key={area.scope.workspaceId} className="account-section"><h2><Link to={`/w/${area.scope.workspaceId}/dashboard?${new URLSearchParams({ from: area.scope.from, to: area.scope.to })}`}>{area.scope.name}</Link></h2><p>{area.scope.kind === 'HOUSEHOLD' ? 'Shared household area' : 'Private area'}</p><SummaryContent report={area} compact /></section>)}<SupplementView section={report.currentData.householdConsumption} label="Your household consumption shares" /></>}
  </div>;
}
