import { useEffect, useState } from 'react';
import { useSelector } from 'react-redux';
import { Link, useNavigate } from 'react-router-dom';
import type { RootState } from '../../app/store';
import type { ApiError } from '../../api/errors';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { useResolveInvitationMutation } from './workspaceApi';
import type { Workspace } from './workspaceApi';
import { ActionForm } from './ActionForm';

export function Component() {
  const [token] = useState(() => new URLSearchParams(location.hash.slice(1)).get('token') ?? '');
  useEffect(() => { if (location.hash) history.replaceState(history.state, '', location.pathname); }, []);
  const identity = useSelector((state: RootState) => state.identity); const navigate = useNavigate();
  const [resolve, result] = useResolveInvitationMutation();
  return <div className="page narrow"><p className="eyebrow">An invitation to share</p><PageHeading>Join a household</PageHeading>
    {identity.status === 'checking' ? <p role="status">Checking your account…</p> : !identity.session?.user.emailVerified ? <><p>Sign in with the invited email and verify it, then reopen the invitation from your email. No household access is granted until you review and accept.</p><Link to="/sign-in">Sign in</Link> · <Link to="/register">Create an account</Link> · <Link to="/resend-verification">Verify your email</Link></> : !/^[A-Za-z0-9_-]{43}$/.test(token) ? <p>Open the invitation link from your email to continue.</p> : <>
      <p>Review what will be shared before joining.</p><Button pending={result.isLoading} onClick={() => { void resolve(token); }}>Review invitation</Button>
      {result.error && <ErrorNotice error={result.error as ApiError} />}
      {result.data && <section className="account-section"><h2>{result.data.householdName}</h2><p>Invited by {result.data.inviterDisplayName}. Expires {new Date(result.data.expiresAt).toLocaleString()}.</p><p>{result.data.sharingSummary}</p>
        <ActionForm label="Accept invitation" path="/invitations/acceptance" body={() => ({ token, acknowledgedSharedVisibility: true })} onSuccess={data => navigate(`/w/${(data as Workspace).id}/settings`)}>
          <label className="checkbox"><input type="checkbox" required /> I understand what household members can see.</label>
        </ActionForm></section>}
    </>}
  </div>;
}
