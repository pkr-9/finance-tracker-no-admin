import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSelector } from 'react-redux';
import { Link } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { ProtectedPage } from '../identity/ProtectedPage';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { usePreferencesQuery, useUpdatePreferencesMutation } from './notificationApi';
import type { Preferences } from './notificationApi';

export function Component() { return <ProtectedPage verified><PreferencesPage /></ProtectedPage>; }
function Editor({ saved, actorId, reload }: { saved: Preferences; actorId: string; reload: () => void }) {
  const [snapshot, setSnapshot] = useState(saved);
  const [update, result] = useUpdatePreferencesMutation(); const error = result.error as ApiError | undefined;
  const [notice, setNotice] = useState('');
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (result.isLoading) return; const fields = new FormData(event.currentTarget); setNotice('');
    try {
      const response = await update({ actorId, version: snapshot.version, body: { inAppOptional: fields.has('inApp'), emailDigest: fields.has('email'), digestLocalTime: String(fields.get('time')), timezone: String(fields.get('timezone')).trim() } }).unwrap();
      setSnapshot(response);
      setNotice('Preferences saved.');
    } catch { /* The normalized API error remains beside this form. */ }
  }
  return <form className="area-form" onSubmit={event => void submit(event)}><fieldset disabled={result.isLoading || error?.status === 412 || error?.saveStatus === 'unknown'}>
    <legend>Optional updates</legend>
    <label className="checkbox"><input type="checkbox" name="inApp" defaultChecked={saved.inAppOptional} /> Show in-app notifications</label>
    <label className="checkbox"><input type="checkbox" name="email" defaultChecked={saved.emailDigest} /> Send a daily email digest</label>
    <TextField label="Digest time" name="time" type="time" required defaultValue={saved.digestLocalTime} />
    <TextField label="Digest timezone" name="timezone" required maxLength={64} defaultValue={saved.timezone} hint="Use an IANA timezone, for example Asia/Kolkata or America/New_York. This is independent of each finance area's timezone." />
  </fieldset>{error && <ErrorNotice error={error} />}{(error?.status === 412 || error?.saveStatus === 'unknown') ? <><p>Reload the saved preferences before making further changes.</p><Button type="button" onClick={reload}>Discard draft and reload</Button></> : <Button type="submit" pending={result.isLoading}>Save preferences</Button>}{notice && <p role="status">{notice}</p>}</form>;
}
function PreferencesPage() {
  const actorId = useSelector((state: RootState) => state.identity.session!.user.id); const query = usePreferencesQuery(actorId); const [revision, setRevision] = useState(0);
  return <div className="page narrow"><PageHeading>Notification preferences</PageHeading><p>Choose in-app updates and email independently. Security, verification and recovery messages remain enabled.</p>
    <p>We prepare at most one optional digest per local day, at least 24 hours apart, with up to 20 unread updates. Queued emails recheck your choices and access before sending. Delivery can be delayed or unavailable; check the app for current records.</p>
    {query.error ? <ErrorNotice error={query.error as ApiError} retry={() => void query.refetch()} /> : !query.currentData ? <p role="status">Loading preferences…</p> : <Editor key={`${actorId}:${revision}`} saved={query.currentData} actorId={actorId} reload={() => { void query.refetch().then(() => setRevision(v => v + 1)); }} />}
    <p><Link to="/notifications">Back to notifications</Link></p></div>;
}
