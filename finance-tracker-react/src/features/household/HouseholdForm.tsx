import { useEffect, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import type { Scope } from '../accounts/ledgerApi';
import { useHouseholdWriteMutation, useSplitPreviewMutation } from './householdApi';
import type { SharedInput, SplitPreview } from './householdApi';
import { AllocationView } from './AllocationView';
type Snapshot = { path: string; method: 'POST' | 'PATCH' | 'DELETE'; body: unknown; version?: number; intent?: CommandIntent };
export function HouseholdForm({ scope, path, label, version, method = 'POST', body, children, onSaved, onCancel, onReload, review = false, previewEventId, reviewBody, onPendingChange, affectedWorkspaces = [] }: {
  scope: Scope; path: string; label: string; version?: number; method?: 'POST' | 'PATCH' | 'DELETE'; body: (data: FormData) => unknown;
  children: ReactNode; onSaved: (value: unknown) => void; onCancel?: () => void; onReload?: () => void; review?: boolean; previewEventId?: string; affectedWorkspaces?: string[];
  reviewBody?: (value: unknown) => SharedInput; onPendingChange?: (pending: boolean) => void;
}) {
  const [save, result] = useHouseholdWriteMutation(); const [preview, previewResult] = useSplitPreviewMutation();
  const [snapshot, setSnapshot] = useState<Snapshot>(); const [reviewed, setReviewed] = useState<{ text: string; allocation: SplitPreview }>(); const [message, setMessage] = useState('');
  const error = result.error as ApiError | undefined; const frozen = Boolean(snapshot && error?.saveStatus === 'unknown');
  useEffect(() => { onPendingChange?.(result.isLoading || frozen); return () => onPendingChange?.(false); }, [result.isLoading, frozen, onPendingChange]);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (result.isLoading || previewResult.isLoading) return; setMessage(''); let request = snapshot;
    if (!frozen) {
      let payload: unknown;
      try { payload = body(new FormData(event.currentTarget)); } catch (e) { setMessage(e instanceof Error ? e.message : 'Check the dates, amounts and allocations.'); return; }
      if (review && reviewed?.text !== JSON.stringify(payload)) {
        try { const allocation = await preview({ ...scope, body: reviewBody ? reviewBody(payload) : payload as SharedInput, eventId: previewEventId }).unwrap(); setReviewed({ text: JSON.stringify(payload), allocation }); } catch { setReviewed(undefined); }
        return;
      }
      request = { path, method, body: payload, version, intent: method === 'POST' ? createCommand(path, payload, version) : undefined }; setSnapshot(request);
    }
    try { const value = await save({ ...scope, ...request!, affectedWorkspaces }).unwrap(); setSnapshot(undefined); onSaved(value); }
    catch (failure) { if ((failure as ApiError).saveStatus !== 'unknown') setSnapshot(undefined); }
  }
  const busy = result.isLoading || previewResult.isLoading;
  return <form className="area-form" onSubmit={e => { void submit(e); }}><fieldset disabled={busy || frozen} onChange={() => setReviewed(undefined)} onClick={e => { if (e.target instanceof Element && e.target.closest('button[type="button"]')) setReviewed(undefined); }}>{children}</fieldset>
    {reviewed && <section className="budget-card"><h2>Review the shared purchase</h2><p>{reviewed.allocation.sharingDisclosure}</p><p>{reviewed.allocation.roundingPolicy}</p><AllocationView allocation={reviewed.allocation} /><label><input type="checkbox" required disabled={busy || frozen} /> I have reviewed the shared details and member balances.</label></section>}
    {message && <p role="alert">{message}</p>}{previewResult.error && <ErrorNotice error={previewResult.error as ApiError} />}{error && <ErrorNotice error={error} />}
    {frozen && <p>The result is unconfirmed. Retry the original request before changing any details.</p>}
    <div className="budget-actions"><Button type="submit" pending={busy} disabled={error?.status === 412}>{frozen ? 'Retry saved request' : review && !reviewed ? 'Review split' : label}</Button>
      {onCancel && <Button type="button" disabled={busy || frozen} onClick={onCancel}>Cancel</Button>}{error?.status === 412 && onReload && <Button type="button" onClick={onReload}>Discard draft and reload saved entry</Button>}</div>
  </form>;
}
