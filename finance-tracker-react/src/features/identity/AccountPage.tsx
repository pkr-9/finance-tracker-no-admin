import { useState } from 'react';
import type { FormEvent } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { Link, useNavigate } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { sessionCleared } from '../../api/session';
import { useIdentityActionMutation, useProfileQuery, useUpdateProfileMutation, useSessionsQuery, useRevokeSessionMutation } from './identityApi';
import type { Profile } from './identityApi';
import type { ApiError } from '../../api/errors';
import { clientError } from '../../api/errors';
import { ProtectedPage } from './ProtectedPage';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';

export function Component() { return <ProtectedPage><Account /></ProtectedPage>; }
function Account() {
  const session = useSelector((state: RootState) => state.identity.session)!;
  const profile = useProfileQuery(session.user.id);
  const [saved, setSaved] = useState(false);
  return <div className="page narrow"><p className="eyebrow">Account settings</p><PageHeading>Your account</PageHeading>
    {!session.user.emailVerified && <section className="notice"><h2>Verify your email</h2><p>You can manage account security now. Verify your address before using financial features.</p><Link to="/resend-verification">Send a new verification link</Link></section>}
    <p><Link to="/areas">Manage your personal, household and freelance areas.</Link></p>
    <p><Link to="/settings/data">Export your financial data and account archive.</Link></p>
    {session.user.emailVerified && <p><Link to="/settings/notifications">Choose notification and email preferences.</Link></p>}
    {profile.isLoading && <p role="status">Loading your profile…</p>}
    {profile.error && <ErrorNotice error={profile.error as ApiError} retry={() => { void profile.refetch(); }} />}
    {saved && <p role="status">Profile saved.</p>}
    {profile.data && <ProfileForm key={`${profile.data.id}:${profile.data.version}`} profile={profile.data} onSaved={() => setSaved(true)} reload={() => { setSaved(false); void profile.refetch(); }} />}
    <Security actorId={session.user.id} /><Sessions actorId={session.user.id} />
    <section className="prose"><h2>Account deletion</h2><p><Link to="/settings/privacy">Review deletion and retention</Link>.</p><p>Download your records before permanently deleting your account. Shared household history has a separate retention policy.</p></section>
  </div>;
}
function ProfileForm({ profile, onSaved, reload }: { profile: Profile; onSaved: () => void; reload: () => void }) {
  const [save, result] = useUpdateProfileMutation();
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault(); const data = new FormData(event.currentTarget);
    try { await save({ actorId: profile.id, version: profile.version, displayName: String(data.get('displayName')), timezone: String(data.get('timezone')) }).unwrap(); onSaved(); } catch { /* Safe API error below. */ }
  };
  return <section className="account-section"><h2>Profile</h2><p>{profile.email}</p><p>Username: {profile.username} · Currency: INR</p>
    <form onSubmit={event => { void submit(event); }}><TextField label="Display name" name="displayName" defaultValue={profile.displayName} required maxLength={100} autoComplete="name" />
      <TextField label="Timezone" name="timezone" defaultValue={profile.timezone} required maxLength={64} hint="Use an IANA timezone, such as Asia/Kolkata or Europe/London." />
      {result.error && <><ErrorNotice error={result.error as ApiError} /><p>Reloading replaces this form with the latest saved profile. Copy any changes you want to keep first.</p><Button onClick={reload}>Reload saved profile</Button></>}
      <Button type="submit" pending={result.isLoading}>Save profile</Button></form></section>;
}
function Security({ actorId }: { actorId: string }) {
  const [act] = useIdentityActionMutation(); const dispatch = useDispatch(); const navigate = useNavigate();
  const [pending, setPending] = useState(false); const [error, setError] = useState<ApiError>(); const [notice, setNotice] = useState('');
  const submit = async (event: FormEvent<HTMLFormElement>, action: 'reauthentication' | 'password-change' | 'email-change' | 'sessions/revoke-others') => {
    event.preventDefault(); if (pending || (error?.retryAt ?? 0) > Date.now()) return;
    const form = event.currentTarget; const data = new FormData(form);
    const password = String(data.get('password') ?? '');
    if (action === 'password-change' && (Array.from(password).length < 15 || Array.from(password).length > 128)) { setError(clientError('PASSWORD_POLICY', 'Use a password with 15–128 characters.')); return; }
    const body = action === 'reauthentication' ? { password } : action === 'password-change' ? { newPassword: password } : action === 'email-change' ? { newEmail: String(data.get('email')) } : undefined;
    form.querySelectorAll<HTMLInputElement>('input[type="password"]').forEach(field => { field.value = ''; });
    setPending(true); setError(undefined); setNotice(''); const operation = act({ actorId, action, body });
    try {
      await operation.unwrap();
      if (action === 'password-change') { dispatch(sessionCleared({ reason: 'logout' })); navigate('/sign-in?changed=1', { replace: true }); }
      else setNotice(action === 'reauthentication' ? 'Password confirmed. You can make sensitive changes for the next five minutes.' : action === 'email-change' ? 'If the address can be used, a confirmation email will arrive there shortly. Your current email stays active until you confirm.' : 'Other sessions have been signed out. Refresh the list below.');
    } catch (failure) { setError(failure as ApiError); }
    finally { operation.reset(); setPending(false); }
  };
  return <section className="account-section"><h2>Security</h2><p>Confirm your current password before changing credentials or signing out other sessions. Password and confirmed email changes sign out every session, including this one.</p>
    {error && <ErrorNotice error={error} />}{notice && <p role="status">{notice}</p>}
    <form onSubmit={event => { void submit(event, 'reauthentication'); }}><TextField label="Current password" name="password" type="password" autoComplete="current-password" required maxLength={256} /><Button type="submit" disabled={pending}>Confirm password</Button></form>
    <form onSubmit={event => { void submit(event, 'password-change'); }}><TextField label="New password" name="password" type="password" autoComplete="new-password" required maxLength={256} hint="15–128 characters; avoid common passwords." /><Button type="submit" disabled={pending}>Change password and sign out</Button></form>
    <form onSubmit={event => { void submit(event, 'email-change'); }}><TextField label="New email address" name="email" type="email" autoComplete="email" required maxLength={254} /><Button type="submit" disabled={pending}>Send email confirmation</Button></form>
    <form onSubmit={event => { void submit(event, 'sessions/revoke-others'); }}><Button type="submit" disabled={pending}>Sign out all other sessions</Button></form>
  </section>;
}
function Sessions({ actorId }: { actorId: string }) {
  const [cursor, setCursor] = useState<string>(); const query = useSessionsQuery({ actorId, cursor }); const [revoke, result] = useRevokeSessionMutation();
  const dispatch = useDispatch();
  return <section className="account-section"><h2>Signed-in devices</h2><p>Device names are approximate. Times are shown in your browser’s timezone.</p>
    <Button onClick={() => { setCursor(undefined); void query.refetch(); }} disabled={query.isFetching}>Refresh devices</Button>
    {query.error && <ErrorNotice error={query.error as ApiError} />}{result.error && <ErrorNotice error={result.error as ApiError} />}
    {query.data?.items.map(item => <article className="session-item" key={item.id}><h3>{item.deviceLabel}{item.current ? ' · This session' : ''}</h3>
      <p>Signed in {new Date(item.createdAt).toLocaleString()}<br />Last seen {new Date(item.lastSeenAt).toLocaleString()}</p>
      <Button disabled={result.isLoading} onClick={() => { void revoke({ actorId, id: item.id }).unwrap().then(() => { if (item.current) dispatch(sessionCleared({ reason: 'logout' })); }).catch(() => {}); }}>Sign out{item.current ? ' this session' : ' device'}</Button></article>)}
    {query.data?.nextCursor && <Button onClick={() => setCursor(query.data?.nextCursor ?? undefined)}>More devices</Button>}
    {cursor && <Button onClick={() => setCursor(undefined)}>Back to first devices</Button>}
  </section>;
}
