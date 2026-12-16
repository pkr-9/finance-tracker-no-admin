import { useState } from 'react';
import type { FormEvent } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { Link } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { sessionCleared } from '../../api/session';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { ProtectedPage } from '../identity/ProtectedPage';
import { useIdentityActionMutation } from '../identity/identityApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { newReceiptToken, useDeletionPreviewQuery, useRequestDeletionMutation } from './privacyApi';

export function Component() { return <ProtectedPage verified><PrivacyPage /></ProtectedPage>; }
function PrivacyPage() {
  const actorId = useSelector((s: RootState) => s.identity.session!.user.id); const dispatch = useDispatch();
  const preview = useDeletionPreviewQuery(actorId); const [reauth, authentication] = useIdentityActionMutation(); const [remove, result] = useRequestDeletionMutation();
  const [secret] = useState(newReceiptToken); const [intent, setIntent] = useState<CommandIntent>(); const [problem, setProblem] = useState<ApiError>();
  const uncertain = !!intent && problem?.saveStatus === 'unknown'; const pending = authentication.isLoading || result.isLoading;
  const blocked = preview.currentData?.areas.some(a => a.ownershipTransferRequired);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (pending || blocked || uncertain) return;
    const form = event.currentTarget; const password = form.elements.namedItem('password') as HTMLInputElement; setProblem(undefined);
    const fields = new FormData(form);
    try {
      try { await reauth({ action: 'reauthentication', actorId, body: { password: password.value } }).unwrap(); }
      finally { password.value = ''; authentication.reset(); }
      const command = intent ?? createCommand('/account-deletion-requests', { receiptToken: secret, acknowledgedSharedRetention: fields.has('shared'), acknowledgedBackupRetention: fields.has('backup'), acknowledgedSoleOwnerClosure: fields.has('sole') });
      setIntent(command); await remove({ actorId, intent: command }).unwrap();
      dispatch(sessionCleared({ reason: 'logout' }));
      window.location.assign(`/deletion-receipt#receipt=${encodeURIComponent(secret)}`);
    } catch (error) { setProblem(error as ApiError); if ((error as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  }
  return <div className="page narrow"><PageHeading>Delete your account</PageHeading>
    <p>Deletion is permanent. All sessions are signed out immediately. Your profile, private areas, files and private links are scheduled for removal within 30 days.</p>
    <p><Link to="/settings/data">Download your data first</Link> and save the finished archive before continuing. Access ends as soon as deletion is accepted.</p>
    <p>Other adults keep shared household amounts, allocations and history. Your identity is replaced by “Former member”, and attributable descriptions are redacted. Other members’ text or downloaded copies may still identify you. Deletion does not settle or forgive balances.</p>
    <p>Encrypted backups expire within 35 days. A separate identifier-only deletion record prevents restored backups from bringing your data back; it is retained for 42 days after removal completes.</p>
    {preview.error ? <ErrorNotice error={preview.error as ApiError} retry={() => void preview.refetch()} /> : !preview.currentData ? <p role="status">Checking your areas…</p> : <>
      <h2>Your affected areas</h2><ul>{preview.currentData.areas.map(a => <li key={a.id}>{a.name}: {a.ownershipTransferRequired ? <><Link to={`/w/${a.id}/settings`}>Transfer household ownership first</Link>.</> : a.soleAdultClosure ? 'This household will close and be deleted.' : a.kind === 'HOUSEHOLD' ? 'Shared history remains with the household.' : 'This private area will be deleted.'}</li>)}</ul>
      {blocked && <p role="alert">Transfer each household listed above to another active adult, then reload this preview.</p>}<Button onClick={() => void preview.refetch()}>Reload deletion preview</Button>
      <h2>Save your private receipt code</h2><p>Keep this code somewhere private before confirming. It is the only way to check progress after sign-out, including when a response is interrupted. It expires 42 days after completion.</p>
      <TextField label="Deletion receipt code" name="receipt" value={secret} readOnly autoComplete="off" />
      <form className="area-form" onSubmit={event => void submit(event)}><fieldset disabled={pending || blocked || uncertain}>
        <label className="checkbox"><input name="shared" type="checkbox" required /> I understand which shared records remain and that balances are not settled.</label>
        <label className="checkbox"><input name="backup" type="checkbox" required /> I understand the backup and deletion-record retention periods.</label>
        {preview.currentData.areas.some(a => a.soleAdultClosure) && <label className="checkbox"><input name="sole" type="checkbox" required /> Close and delete the households where I am the only remaining adult.</label>}
        <label className="checkbox"><input type="checkbox" required /> I have saved my receipt code and any data I need. I understand deletion cannot be undone.</label>
        <TextField label="Confirm your password" name="password" type="password" autoComplete="current-password" required maxLength={128} />
      </fieldset>{problem && <ErrorNotice error={problem} />}
        {uncertain ? <p>The response was interrupted. Check your receipt before doing anything else; the request may already have signed you out.</p> : <Button type="submit" pending={pending} disabled={!!blocked}>Permanently delete my account</Button>}
      </form><p><a href={`/deletion-receipt#receipt=${encodeURIComponent(secret)}`}>Check this deletion receipt</a></p>
    </>}<p><Link to="/account">Back to your account</Link></p></div>;
}
