import { useEffect } from 'react';
import type { ReactNode } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { Link, useNavigate, useParams } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { ProtectedPage } from '../identity/ProtectedPage';
import { useWorkspacesQuery, useWorkspaceQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { workspaceChanged } from '../workspaces/state';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { PageHeading } from '../../shared/ui/PageHeading';
import type { Scope } from './ledgerApi';

export function FinanceArea({ children }: { children: (scope: Scope, area: Workspace) => ReactNode }) {
  return <ProtectedPage verified><Boundary>{children}</Boundary></ProtectedPage>;
}
function Boundary({ children }: { children: (scope: Scope, area: Workspace) => ReactNode }) {
  const { workspaceId = '' } = useParams(); const dispatch = useDispatch();
  const actorId = useSelector((s: RootState) => s.identity.session!.user.id);
  const selected = useSelector((s: RootState) => s.workspaceScope.id);
  const areas = useWorkspacesQuery(actorId);
  const allowed = isUuid(workspaceId) && areas.currentData?.items.some(a => a.id === workspaceId);
  useEffect(() => {
    if (allowed && selected !== workspaceId) dispatch(workspaceChanged(workspaceId));
    if (areas.currentData && !allowed && selected) dispatch(workspaceChanged(null));
  }, [allowed, areas.currentData, selected, workspaceId, dispatch]);
  if (areas.error) return <div className="page"><ErrorNotice error={areas.error as ApiError} retry={() => { void areas.refetch(); }} /></div>;
  if (!areas.currentData || allowed && selected !== workspaceId) return <p className="page" role="status">Checking area access…</p>;
  if (!allowed) return <div className="page"><PageHeading>Area unavailable</PageHeading><Link to="/areas">Choose an area</Link></div>;
  return <Authorized scope={{ actorId, workspaceId }}>{children}</Authorized>;
}
function Authorized({ scope, children }: { scope: Scope; children: (scope: Scope, area: Workspace) => ReactNode }) {
  const area = useWorkspaceQuery(scope);
  const dispatch = useDispatch(); const navigate = useNavigate();
  const status = (area.error as ApiError | undefined)?.status;
  useEffect(() => { if (status === 403 || status === 404) { dispatch(workspaceChanged(null)); navigate('/areas', { replace: true }); } }, [status, dispatch, navigate]);
  if (area.error) return <div className="page"><ErrorNotice error={area.error as ApiError} retry={() => { void area.refetch(); }} /><Link to="/areas">Choose an area</Link></div>;
  if (!area.currentData) return <p className="page" role="status">Loading area…</p>;
  return <div className="page narrow"><nav className="area-navigation" aria-label="Finance area">{area.currentData.kind === 'FREELANCE' && <><Link to={`/w/${scope.workspaceId}/business`}>Business</Link><Link to={`/w/${scope.workspaceId}/claims`}>Client costs</Link><Link to={`/w/${scope.workspaceId}/equipment`}>Equipment</Link><Link to={`/w/${scope.workspaceId}/tax`}>Tax worksheet</Link><Link to={`/w/${scope.workspaceId}/clients`}>Clients</Link><Link to={`/w/${scope.workspaceId}/invoices`}>Invoices</Link><Link to={`/w/${scope.workspaceId}/receipts`}>Receipts</Link></>}{area.currentData.kind === 'HOUSEHOLD' && <Link to={`/w/${scope.workspaceId}/household`}>Household</Link>}<Link to={`/w/${scope.workspaceId}/dashboard`}>Dashboard</Link><Link to={`/w/${scope.workspaceId}/reports`}>Reports</Link><Link to={`/w/${scope.workspaceId}/budgets`}>Budgets</Link><Link to={`/w/${scope.workspaceId}/recurring`}>Recurring</Link><Link to={`/w/${scope.workspaceId}/transactions`}>Transactions</Link><Link to={`/w/${scope.workspaceId}/transfers`}>Transfers</Link>{area.currentData.role === 'OWNER' && <Link to={`/w/${scope.workspaceId}/imports`}>Import CSV</Link>}<Link to={`/w/${scope.workspaceId}/exports`}>Export data</Link><Link to={`/w/${scope.workspaceId}/accounts`}>Accounts</Link><Link to={`/w/${scope.workspaceId}/categories`}>Categories</Link><Link to={`/w/${scope.workspaceId}/settings`}>Area settings</Link><Link to={`/w/${scope.workspaceId}/history`}>Area history</Link></nav>{children(scope, area.currentData)}</div>;
}
