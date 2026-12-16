import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSelector } from 'react-redux';
import { Link, useNavigate } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { ProtectedPage } from '../identity/ProtectedPage';
import { useIdentityActionMutation } from '../identity/identityApi';
import { useWorkspacesQuery } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { useCreateExportMutation } from './exportApi';
import { ExportGuide } from './ExportGuide';

export function Component() { return <ProtectedPage verified><Data /></ProtectedPage>; }
function Data() {
  const actorId = useSelector((state: RootState) => state.identity.session!.user.id); const areas = useWorkspacesQuery(actorId);
  const [reauth, authentication] = useIdentityActionMutation(); const [create, result] = useCreateExportMutation(); const [intent, setIntent] = useState<CommandIntent>(); const [authenticationError, setAuthenticationError] = useState<ApiError>(); const navigate = useNavigate();
  const error = result.error as ApiError | undefined; const frozen = !!intent && error?.saveStatus === 'unknown'; const pending = authentication.isLoading || result.isLoading;
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (pending) return; const form = event.currentTarget;
    const password = form.elements.namedItem('password') as HTMLInputElement;
    setAuthenticationError(undefined);
    try {
      await reauth({ action: 'reauthentication', actorId, body: { password: password.value } }).unwrap();
    } catch (problem) { setAuthenticationError(problem as ApiError); return; }
    finally { password.value = ''; authentication.reset(); }
    try {
      const command = intent ?? createCommand('/account-exports', { acknowledgedSharedScope: true }); setIntent(command);
      const job = await create({ actorId, intent: command }).unwrap(); navigate(`/exports/${job.id}`);
    } catch (problem) { if ((problem as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  }
  return <div className="page narrow"><PageHeading>Your data</PageHeading><p>Download a ZIP archive of your profile, notification preferences, retained notices and signed-in support requests, alongside complete retained financial history in the areas you can currently access. Each area has separate CSV files, a scope manifest and a data dictionary.</p>
    <p>Household folders contain shared records. Other members’ private accounts and funding links are excluded. Your own authorized private links are in a separate account folder. If access to any included area changes, request a fresh archive.</p>
    {areas.error ? <ErrorNotice error={areas.error as ApiError} /> : !areas.currentData ? <p role="status">Checking your areas…</p> : <><h2>Current areas</h2><ul>{areas.currentData.items.map(area => <li key={area.id}>{area.name} — {area.kind.toLowerCase()} · <Link to={`/w/${area.id}/exports`}>Export a period</Link></li>)}</ul>
      <p>The archive includes all retained dates, archived records, corrections and reversals. It expires 24 hours after requesting. Save it somewhere private; a downloaded file cannot be recalled.</p>
      <form className="area-form" onSubmit={event => { void submit(event); }}><fieldset disabled={pending}>
        <label className="checkbox"><input type="checkbox" name="acknowledged" required defaultChecked={frozen} /> I understand that my archive includes the household records I am authorized to see.</label>
        <TextField label="Confirm your password" name="password" type="password" autoComplete="current-password" required maxLength={128} />
      </fieldset>{authenticationError && <ErrorNotice error={authenticationError} />}{error && <ErrorNotice error={error} />}
        {frozen && <p>Retry to recover the original request safely. Confirm your password again.</p>}<Button type="submit" pending={pending}>{frozen ? 'Retry original archive request' : 'Prepare account archive'}</Button></form></>}
    <ExportGuide /><p><Link to="/settings/privacy">Delete your account</Link></p><p><Link to="/account">Back to account settings</Link></p></div>;
}
