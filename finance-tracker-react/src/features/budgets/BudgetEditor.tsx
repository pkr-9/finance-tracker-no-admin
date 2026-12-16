import { useState } from 'react';
import type { FormEvent } from 'react';
import { useBudgetWriteMutation } from './budgetApi';
import type { Budget } from './budgetApi';
import type { Scope, Category } from '../accounts/ledgerApi';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import { budgetFields } from './budgetValues';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
type Snapshot = { body: unknown; intent?: CommandIntent; version?: number };
export function BudgetEditor({ scope, month, categories, initial, onSaved, onCancel, onReload }: { scope: Scope; month: string; categories: Category[]; initial?: Budget; onSaved: () => void; onCancel?: () => void; onReload?: () => void }) {
  const [save, result] = useBudgetWriteMutation(); const [snapshot, setSnapshot] = useState<Snapshot>(); const [message, setMessage] = useState(''); const [saved, setSaved] = useState(false);
  const error = result.error as ApiError | undefined; const uncertain = Boolean(snapshot && error?.saveStatus === 'unknown');
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault(); if (result.isLoading) return; setMessage(''); setSaved(false); const form = e.currentTarget; let request = snapshot;
    if (!uncertain) {
      try {
        const data = new FormData(form); const fields = budgetFields(data); const body = initial ? { ...fields, alertsEnabled: data.get('alertsEnabled') === 'on' } : { ...fields, month, categoryId: String(data.get('categoryId')) };
        request = { body, version: initial?.version, intent: initial ? undefined : createCommand(`/workspaces/${scope.workspaceId}/budgets`, body) }; setSnapshot(request);
      } catch { setMessage('Use a nonnegative limit with up to two decimal places and a whole alert percentage from 1 to 100.'); return; }
    }
    try { await save({ ...scope, id: initial?.id, method: initial ? 'PATCH' : 'POST', ...request! }).unwrap(); setSnapshot(undefined); setSaved(true); form.reset(); onSaved(); }
    catch (failure) { if ((failure as ApiError).saveStatus !== 'unknown') setSnapshot(undefined); }
  }
  return <form className="area-form" onSubmit={e => { void submit(e); }}><fieldset disabled={result.isLoading || uncertain}>
    {!initial && <label>Budget category<select name="categoryId" defaultValue="" required><option value="" disabled>Choose an expense category</option>{categories.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label>}
    <TextField label="Monthly limit (INR)" name="limit" inputMode="decimal" required defaultValue={initial?.limit ?? ''} hint="Zero is allowed. Refunds can increase the remaining amount." />
    <TextField label="Alert threshold (%)" name="alertThresholdPercent" type="number" min={1} max={100} step={1} required defaultValue={initial?.alertThresholdPercent ?? 80} />
    {initial ? <label className="checkbox"><input type="checkbox" name="alertsEnabled" defaultChecked={initial.alertsEnabled} /> Enable threshold alerts</label> : <p>Threshold alerts start enabled. You can turn them off after creating the budget.</p>}
    <p>Notification delivery will be available in a later release. Your alert preferences will be saved with this budget.</p>
  </fieldset>{message && <p role="alert">{message}</p>}{error && <ErrorNotice error={error} />}{uncertain && <p>The result is unconfirmed. Retry the original request before editing these details.</p>}{saved && <p role="status">Budget saved.</p>}
    <div className="budget-actions"><Button type="submit" pending={result.isLoading}>{uncertain ? 'Retry saved budget request' : initial ? 'Save budget changes' : 'Create budget'}</Button>{onCancel && <Button type="button" disabled={result.isLoading || uncertain} onClick={onCancel}>Cancel editing</Button>}{error?.status === 412 && onReload && <Button type="button" onClick={onReload}>Discard draft and reload saved budget</Button>}</div>
  </form>;
}
