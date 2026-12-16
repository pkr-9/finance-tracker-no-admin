import { useState } from 'react';
import type { Scope } from '../accounts/ledgerApi';
import { useAccountsQuery, useCategoriesQuery } from '../accounts/ledgerApi';
import { useMembersQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import type { SharedInput } from './householdApi';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { workspaceToday } from '../../shared/dates';
export function SharedExpenseFields({ scope, area, initial, planning = false, historicalNames = {} }: { scope: Scope; area: Workspace; initial?: SharedInput; planning?: boolean; historicalNames?: Record<string, string> }) {
  const accounts = useAccountsQuery({ ...scope, includeArchived: true }); const categories = useCategoriesQuery({ ...scope, includeArchived: true }); const members = useMembersQuery(scope);
  const [payers, setPayers] = useState(() => initial?.payers?.map((p, i) => ({ key: i, source: p.participantId ? `person:${p.participantId}` : `account:${p.sharedAccountId}`, amount: p.amount })) ?? [{ key: 0, source: '', amount: '' }]);
  const [shares, setShares] = useState(() => initial?.split?.shares?.map((s, i) => ({ key: i, id: s.participantId, value: s.amount ?? s.percent ?? '' })) ?? [{ key: 0, id: '', value: '' }]);
  const [method, setMethod] = useState(initial?.split?.method ?? 'EQUAL'); const [serial, setSerial] = useState(100);
  const error = accounts.error ?? categories.error ?? members.error;
  if (error) return <ErrorNotice error={error as ApiError} />;
  if (!accounts.currentData || !categories.currentData || !members.currentData) return <p role="status">Loading household choices…</p>;
  const people = [...members.currentData.adults.map(a => ({ id: a.participantId, name: a.displayName })), ...members.currentData.dependents.map(d => ({ id: d.id, name: `${d.displayName} (dependent)` }))];
  const adultOptions = members.currentData.adults.map(a => ({ id: a.participantId, name: a.displayName }));
  const fallback = (id: string | undefined, options: { id: string }[]) => id && !options.some(p => p.id === id) ? <option value={id}>{historicalNames[id] ?? 'Retained historical participant'}</option> : null;
  return <>
    {!planning && <TextField label="Purchase date" name="date" type="date" required min="0001-01-01" max={workspaceToday(area.timezone)} defaultValue={initial?.date ?? workspaceToday(area.timezone)} />}
    <TextField label={planning ? 'Expected amount (INR)' : 'Total amount (INR)'} name="amount" required inputMode="decimal" defaultValue={initial?.amount} />
    <TextField label="Shared title" name="title" required maxLength={200} defaultValue={initial?.title} /><TextField label="Shared notes" name="notes" maxLength={2000} defaultValue={initial?.notes ?? ''} />
    <label>Shared category<select name="categoryId" required defaultValue={initial?.categoryId ?? ''}><option value="" disabled>Choose an expense category</option>{categories.currentData.filter(c => c.applicableTo === 'EXPENSE' && (!c.archived || c.id === initial?.categoryId)).map(c => <option key={c.id} value={c.id}>{c.name}{c.archived ? ' (archived)' : ''}</option>)}</select></label>
    <h3>Who paid</h3><p>Record each adult's contribution or a joint account payment. This never debits another adult's private account.</p>
    {payers.map((p, i) => <div className="budget-card" key={p.key}><label>Payer {i + 1}<select name="payerSource" required defaultValue={p.source}><option value="" disabled>Choose an adult or joint account</option><optgroup label="Adults">{adultOptions.map(a => <option key={a.id} value={`person:${a.id}`}>{a.name}</option>)}{p.source.startsWith('person:') && !adultOptions.some(a => `person:${a.id}` === p.source) && <option value={p.source}>{historicalNames[p.source.slice(7)] ?? 'Historical adult'}</option>}</optgroup><optgroup label="Joint accounts">{accounts.currentData!.filter(a => !a.archived || `account:${a.id}` === p.source).map(a => <option key={a.id} value={`account:${a.id}`}>{a.name}{a.archived ? ' (archived)' : ''}</option>)}</optgroup></select></label><TextField label={`Payer ${i + 1} amount (INR)`} name="payerAmount" required inputMode="decimal" defaultValue={p.amount} />{payers.length > 1 && <Button type="button" onClick={() => setPayers(payers.filter(row => row.key !== p.key))}>Remove payer {i + 1}</Button>}</div>)}
    <Button type="button" disabled={payers.length >= 30} onClick={() => { setPayers([...payers, { key: serial, source: '', amount: '' }]); setSerial(serial + 1); }}>Add payer</Button>
    <h3>Who consumed it</h3><label>Split method<select name="splitMethod" value={method} onChange={e => setMethod(e.target.value as typeof method)}><option value="EQUAL">Equal shares</option><option value="EXACT">Exact amounts</option><option value="PERCENTAGE">Percentages</option></select></label>
    {shares.map((s, i) => <div className="budget-card" key={s.key}><label>Beneficiary {i + 1}<select name="beneficiary" required defaultValue={s.id}><option value="" disabled>Choose a beneficiary</option>{people.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}{fallback(s.id, people)}</select></label>{method !== 'EQUAL' && <TextField key={method} label={`Beneficiary ${i + 1} ${method === 'EXACT' ? 'amount (INR)' : 'percentage'}`} name="shareValue" required inputMode="decimal" defaultValue={s.value} />}{shares.length > 1 && <Button type="button" onClick={() => setShares(shares.filter(row => row.key !== s.key))}>Remove beneficiary {i + 1}</Button>}</div>)}
    <Button type="button" disabled={shares.length >= 20} onClick={() => { setShares([...shares, { key: serial, id: '', value: '' }]); setSerial(serial + 1); }}>Add beneficiary</Button>
    <p>All household members see these details. Dependent shares keep the responsible adult assigned when recorded. Joint contributions are funding, not consumption or personal receivables.</p>
  </>;
}
