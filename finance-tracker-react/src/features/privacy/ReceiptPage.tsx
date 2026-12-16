import { useEffect, useState } from 'react';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { useDeletionStatusMutation } from './privacyApi';

export function Component() {
  const [token, setToken] = useState(() => new URLSearchParams(location.hash.slice(1)).get('receipt') ?? '');
  const [lookup, result] = useDeletionStatusMutation();
  useEffect(() => { if (location.hash) history.replaceState(history.state, '', location.pathname); }, []);
  return <div className="page narrow"><PageHeading>Deletion receipt</PageHeading>
    <p>You do not need to sign in. Enter your saved private receipt code to check progress. The code reveals only the request status and dates; keep it private.</p>
    <form onSubmit={event => { event.preventDefault(); if (!result.isLoading) void lookup(token).unwrap().catch(() => undefined); }}>
      <TextField label="Deletion receipt code" name="receipt" value={token} onChange={event => { result.reset(); setToken(event.target.value.trim()); }} required pattern="[A-Za-z0-9_-]{43}" maxLength={43} autoComplete="off" spellCheck={false} />
      <Button type="submit" pending={result.isLoading}>Check deletion status</Button>
    </form>{result.error && <ErrorNotice error={result.error as ApiError} />}
    {result.data && <section role="status"><h2>{result.data.state === 'COMPLETED' ? 'Deletion completed' : 'Deletion requested'}</h2>
      <p>Requested: {new Date(result.data.requestedAt).toLocaleString()}. Removal due by: {new Date(result.data.purgeDueAt).toLocaleString()}.</p>
      {result.data.completedAt ? <p>Completed: {new Date(result.data.completedAt).toLocaleString()}. Shared household history remains with former-member labels. Backup expiry and deletion-record retention still apply.</p> : <p>Access has been revoked. Removal is still being processed; this page only reports completion once removal and its recovery record are verified.</p>}
    </section>}<p>Save your code before leaving. This page does not store it on your device. Receipts expire 42 days after completed deletion.</p>
  </div>;
}
