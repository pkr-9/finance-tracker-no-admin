import { useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import type { Scope } from '../accounts/ledgerApi';
import { useRecurringWriteMutation } from './recurringApi';
type Snapshot = { body: unknown; version?: number; intent?: CommandIntent };
/** Keep both the body and version fixed until an uncertain save is resolved. */
export function RecurringForm({ scope, path, label, version, patch = false, body, children, onSaved, onCancel, onReload }: {
  scope: Scope; path: string; label: string; version?: number; patch?: boolean; body: (data: FormData) => unknown;
  children: ReactNode; onSaved: () => void; onCancel?: () => void; onReload?: () => void;
}) {
  const [save, result] = useRecurringWriteMutation(); const [snapshot, setSnapshot] = useState<Snapshot>(); const [message, setMessage] = useState('');
  const error = result.error as ApiError | undefined; const frozen = Boolean(snapshot && error?.saveStatus === 'unknown');
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (result.isLoading) return; setMessage(''); let request = snapshot;
    if (!frozen) {
      try { const payload = body(new FormData(event.currentTarget)); request = { body: payload, version, intent: patch ? undefined : createCommand(path, payload, version) }; setSnapshot(request); }
      catch { setMessage('Check the dates, timezone, repeat interval and amount. Amounts need up to two decimal places.'); return; }
    }
    try { await save({ ...scope, path, ...request! }).unwrap(); setSnapshot(undefined); onSaved(); }
    catch (failure) { if ((failure as ApiError).saveStatus !== 'unknown') setSnapshot(undefined); }
  }
  return <form className="area-form" onSubmit={e => { void submit(e); }}><fieldset disabled={result.isLoading || frozen}>{children}</fieldset>
    {message && <p role="alert">{message}</p>}{error && <ErrorNotice error={error} />}{frozen && <p>The result is unconfirmed. Retry the original request before changing these details.</p>}
    <div className="budget-actions"><Button type="submit" pending={result.isLoading} disabled={error?.status === 412}>{frozen ? 'Retry saved request' : label}</Button>
      {onCancel && <Button type="button" disabled={result.isLoading || frozen} onClick={onCancel}>Cancel</Button>}{error?.status === 412 && onReload && <Button type="button" onClick={onReload}>Discard draft and reload saved item</Button>}</div>
  </form>;
}
