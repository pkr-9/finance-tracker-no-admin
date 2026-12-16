import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSelector } from 'react-redux';
import { Link, useParams } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import { ProtectedPage } from '../identity/ProtectedPage';
import { useIdentityActionMutation } from '../identity/identityApi';
import { useWorkspaceQuery } from '../workspaces/workspaceApi';
import { useCloseWorkspaceMutation } from './privacyApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';

export function Component() { return <ProtectedPage verified><ClosurePage /></ProtectedPage>; }
function ClosurePage() {
  const actorId = useSelector((s: RootState) => s.identity.session!.user.id); const { workspaceId = '' } = useParams();
  const area = useWorkspaceQuery({ actorId, workspaceId }, { skip: !isUuid(workspaceId) });
  const [reauth, authentication] = useIdentityActionMutation(); const [close, result] = useCloseWorkspaceMutation();
  const [intent, setIntent] = useState<CommandIntent>(); const [error, setError] = useState<ApiError>();
  const pending = authentication.isLoading || result.isLoading; const uncertain = !!intent && error?.saveStatus === 'unknown';
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (pending) return; const form = event.currentTarget; const fields = new FormData(form); const password = form.elements.namedItem('password') as HTMLInputElement; setError(undefined);
    try {
      try { await reauth({ action: 'reauthentication', actorId, body: { password: password.value } }).unwrap(); }
      finally { password.value = ''; authentication.reset(); }
      const command = intent ?? createCommand(`/workspaces/${workspaceId}/closure`, { reason: String(fields.get('reason')).trim(), acknowledgedRetention: fields.has('acknowledged') });
      setIntent(command); await close({ actorId, workspaceId, intent: command }).unwrap();
    } catch (problem) { setError(problem as ApiError); if ((problem as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  }
  if (!isUuid(workspaceId)) return <div className="page"><PageHeading>Area unavailable</PageHeading></div>;
  if (area.error) return <div className="page"><ErrorNotice error={area.error as ApiError} /></div>;
  if (!area.currentData) return <p className="page" role="status">Checking area access…</p>;
  const workspace = area.currentData; const closure = result.data ?? workspace.closure;
  return <div className="page narrow"><PageHeading>{`Close ${workspace.name}`}</PageHeading>
    <p>Closing stops new entries immediately. Members can read and export existing records for 30 days. The area is then removed from access and its data is deleted within the next 30 days. Closure cannot be undone.</p>
    <p><Link to={`/w/${workspaceId}/exports`}>Export this area first</Link>. Closing an area does not delete your account or other areas.</p>
    {closure?.readableUntil ? <section role="status"><h2>Closure scheduled</h2><p>Read and export until {new Date(closure.readableUntil).toLocaleString()}. Removal due by {closure.purgeDueAt ? new Date(closure.purgeDueAt).toLocaleString() : 'the scheduled deadline'}.</p></section> : workspace.role !== 'OWNER' ? <p>Only the owner can close this area.</p> : <>
      <p>{workspace.kind === 'HOUSEHOLD' ? 'Resolve outstanding balances, pending settlements, reversals and invitations before closing. If you need to delete your account instead, use account deletion; it has separate privacy rules.' : 'Detach any funding links to active households before closing this private area.'}</p>
      <form className="area-form" onSubmit={event => void submit(event)}><fieldset disabled={pending || uncertain}>
        <TextField label="Reason for closing" name="reason" required maxLength={500} hint="Do not include account numbers or personal details." />
        <label className="checkbox"><input type="checkbox" name="acknowledged" required /> I understand the read-only period, permanent removal and backup retention of up to 35 days.</label>
      </fieldset><TextField label="Confirm your password" name="password" type="password" required autoComplete="current-password" maxLength={128} disabled={pending} />
        {error && <ErrorNotice error={error} />}{uncertain && <p>Retrying checks the original closure request without creating another one.</p>}
        <Button type="submit" pending={pending}>{uncertain ? 'Retry original closure request' : 'Close this area permanently'}</Button>
      </form></>}
    <p><Link to={`/w/${workspaceId}/settings`}>Back to area settings</Link> · <Link to="/settings/privacy">Delete your account</Link></p></div>;
}
