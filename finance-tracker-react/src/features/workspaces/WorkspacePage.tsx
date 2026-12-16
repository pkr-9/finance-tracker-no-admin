import { useEffect, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { Link, useNavigate, useParams } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { ProtectedPage } from '../identity/ProtectedPage';
import { useIdentityActionMutation } from '../identity/identityApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { workspaceChanged } from './state';
import { ActionForm } from './ActionForm';
import { useWorkspacesQuery, useWorkspaceQuery, useMembersQuery, useInvitationsQuery } from './workspaceApi';
import type { Workspace, Adult, Participant } from './workspaceApi';

export function Component() { return <ProtectedPage verified><WorkspaceBoundary /></ProtectedPage>; }
function WorkspaceBoundary() {
  const { workspaceId = '' } = useParams(); const dispatch = useDispatch();
  const actor = useSelector((state: RootState) => state.identity.session!.user.id);
  const selected = useSelector((state: RootState) => state.workspaceScope.id);
  const areas = useWorkspacesQuery(actor);
  const allowed = isUuid(workspaceId) && areas.currentData?.items.some(area => area.id === workspaceId);
  useEffect(() => {
    if (allowed && selected !== workspaceId) dispatch(workspaceChanged(workspaceId));
    if (areas.currentData && !allowed && selected) dispatch(workspaceChanged(null));
  }, [allowed, areas.currentData, selected, workspaceId, dispatch]);
  if (areas.error) return <div className="page"><ErrorNotice error={areas.error as ApiError} retry={() => { void areas.refetch(); }} /></div>;
  if (areas.isLoading || allowed && selected !== workspaceId) return <p className="page" role="status">Checking area access…</p>;
  if (!allowed) return <div className="page"><PageHeading>Area unavailable</PageHeading><p>This area is not available to your account.</p><Link to="/areas">Choose an area</Link></div>;
  return <Area actorId={actor} workspaceId={workspaceId} />;
}
function Area({ actorId, workspaceId }: { actorId: string; workspaceId: string }) {
  const area = useWorkspaceQuery({ actorId, workspaceId });
  const dispatch = useDispatch(); const navigate = useNavigate();
  const denied = (area.error as ApiError | undefined)?.status;
  useEffect(() => { if (denied === 403 || denied === 404) { dispatch(workspaceChanged(null)); navigate('/areas', { replace: true }); } }, [denied, dispatch, navigate]);
  if (area.error) return <div className="page"><ErrorNotice error={area.error as ApiError} /><Link to="/areas">Choose an area</Link></div>;
  if (!area.currentData) return <p className="page" role="status">Loading area…</p>;
  const workspace = area.currentData;
  return <div className="page narrow"><p className="eyebrow">{workspace.kind === 'HOUSEHOLD' ? 'Shared household' : 'Private area'}</p><PageHeading>{workspace.name}</PageHeading>
    <p>{workspace.role === 'OWNER' ? 'You own this area.' : 'You are a household member.'} Currency: INR. Manage this area's settings and membership below.</p>
    {workspace.closure && <section className="account-section" role="status"><h2>{workspace.closure.state === 'NOTICE' ? 'Inactivity notice' : 'This area is closing'}</h2><p>{workspace.closure.state === 'NOTICE' ? 'Opening this area counts as member activity. The inactivity notice will clear after the next maintenance check.' : 'New entries are disabled. Export the records you need before access ends.'}</p>{workspace.closure.readableUntil && <p>Access ends {new Date(workspace.closure.readableUntil).toLocaleString()}. Removal due by {workspace.closure.purgeDueAt && new Date(workspace.closure.purgeDueAt).toLocaleString()}.</p>}<Link to={`/w/${workspaceId}/exports`}>Export this area</Link></section>}
    {workspace.role === 'OWNER' && <p><Link to={`/w/${workspaceId}/closure`}>{workspace.status === 'ACTIVE' ? 'Close this area' : 'View closure dates'}</Link></p>}
    <nav className="area-navigation" aria-label="Finance area"><Link to={`/w/${workspaceId}/accounts`}>Accounts</Link><Link to={`/w/${workspaceId}/categories`}>Categories</Link></nav>
    {workspace.role === 'OWNER' && workspace.status === 'ACTIVE' && <section className="account-section"><h2>Area settings</h2><p>A timezone change affects future schedules. It does not change the dates of existing records.</p>
      <ActionForm key={workspace.version} label="Save area settings" path={`/workspaces/${workspaceId}`} workspaceId={workspaceId} method="PATCH" version={workspace.version} body={data => ({ name: data.get('name'), timezone: data.get('timezone') })}>
        <TextField label="Area name" name="name" required maxLength={100} defaultValue={workspace.name} /><TextField label="Timezone" name="timezone" required maxLength={64} defaultValue={workspace.timezone} />
      </ActionForm><Button onClick={() => { void area.refetch(); }}>Reload saved settings</Button><p>Reloading replaces the form. Copy unsaved changes you want to keep first.</p></section>}
    {workspace.kind === 'HOUSEHOLD' && <Household actorId={actorId} workspace={workspace} />}
    {workspace.kind === 'HOUSEHOLD' && <p><Link to={`/w/${workspaceId}/departure`}>My statement and membership</Link></p>}
  </div>;
}
function ResponsibleSelect({ adults, value }: { adults: Adult[]; value?: string }) {
  return <label>Responsible adult<select name="responsibleAdultParticipantId" required defaultValue={value ?? adults[0]?.participantId}>{adults.map(adult => <option key={adult.participantId} value={adult.participantId}>{adult.displayName}</option>)}</select></label>;
}
function Dependent({ dependent, adults, workspace }: { dependent: Participant; adults: Adult[]; workspace: string }) {
  const [editing, setEditing] = useState(false); const [archiving, setArchiving] = useState(false);
  return <article className="member-row"><h3>{dependent.displayName}</h3><p>Responsible adult: {adults.find(a => a.participantId === dependent.responsibleAdultParticipantId)?.displayName ?? 'Unavailable'}</p>
    <Button onClick={() => setEditing(!editing)}>Edit {dependent.displayName}</Button> <Button onClick={() => setArchiving(!archiving)}>Archive {dependent.displayName}</Button>
    {editing && <ActionForm label="Save dependent" path={`/workspaces/${workspace}/dependents/${dependent.id}`} workspaceId={workspace} method="PATCH" version={dependent.version} body={data => ({ alias: data.get('alias'), responsibleAdultParticipantId: data.get('responsibleAdultParticipantId') })} onSuccess={() => setEditing(false)}>
      <TextField label="Dependent alias" name="alias" required maxLength={100} defaultValue={dependent.displayName} /><ResponsibleSelect adults={adults} value={dependent.responsibleAdultParticipantId ?? undefined} /><p>Responsibility changes apply to future entries. Existing obligations retain their recorded adult.</p>
    </ActionForm>}
    {archiving && <><p>Archiving removes this alias from future choices and preserves historical allocations.</p><ActionForm label="Confirm archive" path={`/workspaces/${workspace}/dependents/${dependent.id}`} workspaceId={workspace} method="DELETE" version={dependent.version} /></>}
  </article>;
}
function Household({ actorId, workspace }: { actorId: string; workspace: Workspace }) {
  const members = useMembersQuery({ actorId, workspaceId: workspace.id });
  const owner = workspace.role === 'OWNER'; const writable = workspace.status === 'ACTIVE';
  return <><section className="account-section"><h2>Household members</h2><p>Members see this household’s shared records. Personal and freelance areas remain private.</p>
    <Button onClick={() => { void members.refetch(); }}>Refresh members</Button>
    {members.error && <ErrorNotice error={members.error as ApiError} retry={() => { void members.refetch(); }} />}
    {!members.currentData && !members.error && <p role="status">Loading members…</p>}
    {members.currentData && <><ul>{members.currentData.adults.map(adult => <li key={adult.userId}>{adult.displayName} — {adult.role === 'OWNER' ? 'Owner' : 'Member'}</li>)}</ul>
      <h3>Dependent aliases</h3><p>Use an alias only. Do not enter birth dates, contact information or identity documents.</p>
      {members.currentData.dependents.length === 0 && <p>No dependent aliases yet.</p>}
      {members.currentData.dependents.map(dependent => owner && writable ? <Dependent key={`${dependent.id}:${dependent.version}`} dependent={dependent} adults={members.currentData!.adults} workspace={workspace.id} /> : <p key={dependent.id}>{dependent.displayName} · responsible adult: {members.currentData!.adults.find(a => a.participantId === dependent.responsibleAdultParticipantId)?.displayName}</p>)}
      {owner && <>{writable && <ActionForm label="Add dependent alias" path={`/workspaces/${workspace.id}/dependents`} workspaceId={workspace.id} body={data => ({ alias: data.get('alias'), responsibleAdultParticipantId: data.get('responsibleAdultParticipantId') })}>
        <TextField label="New dependent alias" name="alias" required maxLength={100} /><ResponsibleSelect adults={members.currentData.adults} />
      </ActionForm>}<Ownership workspace={workspace} adults={members.currentData.adults.filter(adult => adult.userId !== actorId)} /></>}
    </>}</section>{owner && writable && <Invitations actorId={actorId} workspaceId={workspace.id} />}</>;
}
function Invitations({ actorId, workspaceId }: { actorId: string; workspaceId: string }) {
  const [cursor, setCursor] = useState<string>();
  const invitations = useInvitationsQuery({ actorId, workspaceId, cursor });
  return <section className="account-section"><h2>Invitations</h2><p>Only the owner sees invited email addresses. Pending invitations reserve adult places for seven days.</p>
    <Button onClick={() => { void invitations.refetch(); }}>Refresh invitations</Button>
    <ActionForm label="Send invitation" path={`/workspaces/${workspaceId}/invitations`} workspaceId={workspaceId} body={data => ({ email: data.get('email') })}>
      <TextField label="Adult’s email address" name="email" type="email" required maxLength={254} autoComplete="off" />
    </ActionForm>{invitations.error && <ErrorNotice error={invitations.error as ApiError} retry={() => { void invitations.refetch(); }} />}
    {invitations.currentData?.items.map(invite => <article className="member-row" key={invite.id}><h3>{invite.email ?? 'Expired contact removed'}</h3><p>{invite.status} · expires {new Date(invite.expiresAt).toLocaleString()}</p>
      {invite.status === 'PENDING' && <ActionForm label="Cancel invitation" path={`/workspaces/${workspaceId}/invitations/${invite.id}`} workspaceId={workspaceId} method="DELETE" version={invite.version} />}</article>)}
    {cursor && <Button onClick={() => setCursor(undefined)}>First invitations</Button>} {invitations.currentData?.nextCursor && <Button onClick={() => setCursor(invitations.currentData?.nextCursor ?? undefined)}>Next invitations</Button>}
  </section>;
}
function Ownership({ workspace, adults }: { workspace: Workspace; adults: Adult[] }) {
  const dispatch = useDispatch();
  const [reauth, state] = useIdentityActionMutation(); const [confirmed, setConfirmed] = useState(false);
  if (adults.length === 0) return <p>Ownership can be transferred after another adult joins.</p>;
  return <section className="account-section"><h3>Transfer ownership</h3><p>The selected adult becomes owner. You stay a member and lose access to invitations and owner settings.</p>
    <form onSubmit={event => { event.preventDefault(); const input = event.currentTarget.elements.namedItem('password') as HTMLInputElement; const password = input.value; input.value = ''; void reauth({ action: 'reauthentication', body: { password } }).unwrap().then(() => setConfirmed(true)).catch(() => setConfirmed(false)); }}>
      <TextField label="Confirm your password for transfer" name="password" type="password" required autoComplete="current-password" />
      {state.error && <ErrorNotice error={state.error as ApiError} />}<Button type="submit" pending={state.isLoading}>Confirm password for transfer</Button>
    </form>{confirmed && <p role="status">Password confirmed for five minutes.</p>}
    <ActionForm label="Transfer household ownership" path={`/workspaces/${workspace.id}/ownership-transfer`} workspaceId={workspace.id} version={workspace.version} body={data => ({ newOwnerUserId: data.get('newOwnerUserId') })} onSuccess={() => dispatch(workspaceChanged(workspace.id))}>
      <label>New owner<select name="newOwnerUserId" required>{adults.map(adult => <option key={adult.userId} value={adult.userId}>{adult.displayName}</option>)}</select></label>
      <label className="checkbox"><input type="checkbox" required /> I understand that I will become a member.</label>
    </ActionForm>
  </section>;
}
