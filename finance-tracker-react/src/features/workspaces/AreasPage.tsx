import { useEffect } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { Link, useNavigate } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { ProtectedPage } from '../identity/ProtectedPage';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { useWorkspacesQuery } from './workspaceApi';
import type { Workspace } from './workspaceApi';
import { workspaceChanged } from './state';
import { ActionForm } from './ActionForm';

export function Component() { return <ProtectedPage verified><ChooserBoundary /></ProtectedPage>; }
function ChooserBoundary() {
  const dispatch = useDispatch(); const id = useSelector((state: RootState) => state.workspaceScope.id);
  useEffect(() => { if (id) dispatch(workspaceChanged(null)); }, [id, dispatch]);
  return id ? <p className="page" role="status">Clearing the previous area…</p> : <Areas />;
}
function Areas() {
  const actor = useSelector((state: RootState) => state.identity.session!.user.id);
  const areas = useWorkspacesQuery(actor); const navigate = useNavigate();
  return <div className="page narrow"><p className="eyebrow">Separate spaces, one account</p><PageHeading>Your finance areas</PageHeading>
    <p>Keep personal and freelance records private. A household is shared with the adults who accept your invitation.</p>
    {areas.isLoading && <p role="status">Loading your areas…</p>}
    {areas.error && <ErrorNotice error={areas.error as ApiError} retry={() => { void areas.refetch(); }} />}
    {areas.currentData && <><section className="area-cards" aria-label="Available finance areas">{areas.currentData.items.length === 0 && <p>Start by creating your personal area, or choose another area below.</p>}
      {areas.currentData.items.map(area => <article key={area.id}><h2><Link to={`/w/${area.id}/settings`}>{area.name}</Link></h2><p><Link to={`/w/${area.id}/dashboard`}>Open dashboard</Link></p><p>{area.kind === 'HOUSEHOLD' ? 'Shared household' : area.kind === 'PERSONAL' ? 'Private personal area' : 'Private freelance area'} · {area.role === 'OWNER' ? 'Owner' : 'Member'}</p></article>)}</section>
      <section className="account-section"><h2>Create an area</h2><p>One personal area, one freelance area, and up to three households. Each household has room for ten adults and ten dependent aliases.</p>
        <ActionForm label="Create area" path="/workspaces" body={data => ({ kind: data.get('kind'), name: data.get('name'), timezone: data.get('timezone') })} onSuccess={data => navigate(`/w/${(data as Workspace).id}/settings`)}>
          <label>Area type<select name="kind" defaultValue={areas.currentData.items.some(a => a.kind === 'PERSONAL') ? 'HOUSEHOLD' : 'PERSONAL'}>
            <option value="PERSONAL" disabled={areas.currentData.items.some(a => a.kind === 'PERSONAL')}>Personal — private</option><option value="FREELANCE" disabled={areas.currentData.items.some(a => a.kind === 'FREELANCE')}>Freelance — private</option><option value="HOUSEHOLD">Household — shared</option>
          </select></label><TextField label="Area name" name="name" required maxLength={100} /><TextField label="Timezone" name="timezone" required maxLength={64} defaultValue="Asia/Kolkata" hint="Use an IANA timezone, such as Asia/Kolkata." />
        </ActionForm></section></>}
    <p>Open an area to set up its accounts and categories. Use its dashboard to review income, spending and balances.</p>
  </div>;
}
