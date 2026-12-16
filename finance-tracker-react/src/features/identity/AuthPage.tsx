import { currentPolicies, policy } from './policy';
import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useDispatch, useSelector } from 'react-redux';
import type { RootState } from '../../app/store';
import { useLoginMutation, useIdentityActionMutation } from './identityApi';
import { identityResolved } from './state';
import { sessionCleared, sessionEstablished } from '../../api/session';
import { useServiceInfoQuery } from '../service/serviceApi';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { clientError } from '../../api/errors';
import type { ApiError } from '../../api/errors';

const titles: Record<string, string> = {
  '/sign-in': 'Welcome back', '/register': 'Create your account', '/recover-password': 'Reset your password',
  '/resend-verification': 'Send a verification email', '/reset-password': 'Choose a new password',
  '/verify-email': 'Verify your email', '/confirm-email': 'Confirm your new email',
};
export function Component() {
  const { pathname } = useLocation();
  return <AuthForm key={pathname} path={pathname} />;
}
function AuthForm({ path }: { path: string }) {
  const dispatch = useDispatch(); const navigate = useNavigate();
  const session = useSelector((state: RootState) => state.identity.session);
  const { data: service } = useServiceInfoQuery();
  const [login] = useLoginMutation(); const [act] = useIdentityActionMutation();
  const [error, setError] = useState<ApiError>(); const [pending, setPending] = useState(false); const [done, setDone] = useState(false);
  const [token, setToken] = useState(() => new URLSearchParams(location.hash.slice(1)).get('token') ?? '');
  const [clock, setClock] = useState(Date.now);
  useEffect(() => { if (location.hash) history.replaceState(history.state, '', location.pathname); }, []);
  useEffect(() => { if (!error?.retryAt) return; const timer = setInterval(() => setClock(Date.now()), 1000); return () => clearInterval(timer); }, [error?.retryAt]);
  const register = path === '/register'; const signIn = path === '/sign-in';
  const reset = path === '/reset-password'; const link = reset || path === '/verify-email' || path === '/confirm-email';
  const mismatch = register && service?.registrationOpen && !currentPolicies(service);
  const closed = register && !service?.registrationOpen;
  const blocked = pending || Boolean(error?.retryAt && error.retryAt > clock) || closed || Boolean(mismatch) || (link && !/^[A-Za-z0-9_-]{43}$/.test(token));
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault(); if (blocked) return;
    const form = event.currentTarget; const fields = new FormData(form); const get = (key: string) => String(fields.get(key) ?? '');
    const password = get('password');
    if ((register || reset) && (Array.from(password).length < 15 || Array.from(password).length > 128)) { setError(clientError('PASSWORD_POLICY', 'Use a password with 15–128 characters.')); return; }
    setPending(true); setError(undefined);
    form.querySelectorAll<HTMLInputElement>('input[type="password"]').forEach(field => { field.value = ''; });
    try {
      if (signIn) {
        const operation = login({ identifier: get('identifier').trim(), password });
        try { const result = await operation.unwrap(); dispatch(sessionEstablished(true)); dispatch(identityResolved(result)); navigate('/account', { replace: true }); }
        finally { operation.reset(); }
      } else {
        const action = register ? 'register' : reset ? 'password-reset' : path === '/verify-email' ? 'email-verification' : path === '/confirm-email' ? 'email-change/confirm' : path === '/resend-verification' ? 'email-verification/resend' : 'password-recovery';
        const body = register ? { email: get('email'), username: get('username'), displayName: get('displayName'), password, adultAttested: get('adult') === 'on', acceptedTermsVersion: policy.version, acceptedPrivacyVersion: policy.version }
          : reset ? { token, newPassword: password } : link ? { token } : { email: get('email') };
        const operation = act({ action, body });
        try { await operation.unwrap(); if (link) { setToken(''); dispatch(sessionCleared({ reason: 'logout' })); navigate('/sign-in?changed=1', { replace: true }); } else setDone(true); }
        finally { operation.reset(); }
      }
    } catch (failure) { setError(failure as ApiError); }
    finally { setPending(false); }
  };
  return <div className="page narrow auth-page"><p className="eyebrow">Your account</p><PageHeading>{titles[path]}</PageHeading>
    {signIn && new URLSearchParams(location.search).has('changed') && <p role="status">Your account was updated. Sign in again to continue.</p>}
    {session && signIn && <p>You’re already signed in. <Link to="/account">Go to your account</Link> or sign in with another account below.</p>}
    {mismatch && <p role="alert">The terms or privacy notice changed. Reload to review them before registering.</p>}
    {closed && <p role="status">Registration is currently closed. Please check again later.</p>}
    {link && !token && !done && <p role="alert">This page needs the link from your email. Request a fresh link below.</p>}
    {done ? <section role="status"><h2>Check your email</h2><p>If this request can be completed, an email will arrive shortly. Check spam and try again later if it doesn’t arrive.</p></section> : <form onSubmit={event => { void submit(event); }}>
      {signIn && <TextField label="Email or username" name="identifier" autoComplete="username" required maxLength={254} />}
      {!signIn && !link && <TextField label="Email address" type="email" name="email" autoComplete="email" required maxLength={254} />}
      {register && <><TextField label="Username" name="username" autoComplete="username" pattern="[A-Za-z0-9][A-Za-z0-9._\-]{2,63}" required maxLength={64} hint="3–64 letters, numbers, dots, underscores or hyphens. Your username cannot be changed later." />
        <TextField label="Display name" name="displayName" autoComplete="name" required maxLength={100} /></>}
      {(signIn || register || reset) && <TextField label={signIn ? 'Password' : 'New password'} name="password" type="password" autoComplete={signIn ? 'current-password' : 'new-password'} required maxLength={256} hint={signIn ? undefined : '15–128 characters. Spaces and password-manager paste are welcome.'} />}
      {register && <><label className="check-field"><input type="checkbox" name="adult" required /> I am at least 18 years old.</label>
        <label className="check-field"><input type="checkbox" name="policies" required /> I accept the <Link to="/terms" target="_blank" rel="noopener noreferrer">terms</Link> and have read the <Link to="/privacy" target="_blank" rel="noopener noreferrer">privacy notice</Link>.</label></>}
      {link && <p>{reset ? 'Saving your new password signs out every session.' : 'Confirm below to use this link. All existing sessions for this account will be signed out.'}</p>}
      {error && <ErrorNotice error={error} />}
      <Button type="submit" className="primary" pending={pending} disabled={blocked}>{signIn ? 'Sign in' : register ? 'Create account' : reset ? 'Save new password' : link ? 'Confirm email' : 'Send email'}</Button>
    </form>}
    <nav className="account-links" aria-label="Account help"><Link to="/sign-in">Sign in</Link><Link to="/register">Create account</Link><Link to="/recover-password">Forgot password?</Link><Link to="/resend-verification">Resend verification</Link></nav>
  </div>;
}
