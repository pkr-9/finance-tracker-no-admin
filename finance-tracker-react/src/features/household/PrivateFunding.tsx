import { useCallback, useState } from 'react';
import { Link } from 'react-router-dom';
import type { Scope } from '../accounts/ledgerApi';
import { useWorkspacesQuery, useMembersQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { AccountSelect } from '../transactions/TransactionFields';
import type { Transaction } from '../transactions/transactionApi';
import { useTransactionsQuery } from '../transactions/transactionApi';
import { useMyFundingQuery } from './householdApi';
import type { FundingLink } from './householdApi';
import { HouseholdForm } from './HouseholdForm';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, formatDate, workspaceToday } from '../../shared/dates';
type FundingTarget = Pick<Transaction, 'id' | 'version' | 'date' | 'type'> & { shared?: Transaction['shared']; settlementDirection?: 'IN' | 'OUT' };
export function PrivateFunding({ scope, area, event }: { scope: Scope; area: Workspace; event: FundingTarget }) {
  const mine = useMyFundingQuery({ ...scope, id: event.id }); const members = useMembersQuery(scope); const areas = useWorkspacesQuery(scope.actorId);
  const [selected, setSelected] = useState(''); const [adding, setAdding] = useState<FundingTarget>(); const [pending, setPending] = useState(false); const [unlink, setUnlink] = useState<FundingLink>();
  const path = `/workspaces/${scope.workspaceId}/household/events/${event.id}/my-funding`; const error = mine.error ?? members.error ?? areas.error;
  if (error) return <ErrorNotice error={error as ApiError} retry={() => { void mine.refetch(); }} />;
  if (!members.currentData || !areas.currentData || !mine.currentData) return <p role="status">Loading your funding choices…</p>;
  const me = members.currentData.adults.find(a => a.userId === scope.actorId)?.participantId;
  const payer = event.shared?.payers.find(p => p.participantId === me);
  const eligible = event.settlementDirection || payer || event.type === 'CONTRIBUTION' && event.shared?.contributorId === me;
  const privateAreas = areas.currentData.items.filter(w => w.kind !== 'HOUSEHOLD' && w.status === 'ACTIVE' && w.role === 'OWNER');
  const chosen = privateAreas.find(w => w.id === selected);
  return <section className="account-section"><h2>My private funding</h2><p>Only you can see these links. Linking a recorded payment preserves its cash and changes its classification to funding, preventing it from counting again as private consumption or income. Your household share stays separate.</p>
    {!mine.currentData.items.length && <p>You have no private funding links for this entry.</p>}
    <ul>{mine.currentData.items.map(l => <li key={l.id}>{l.privateAccountDisplay}: {formatMoney(l.amount)} · <Link to={`/w/${l.privateWorkspaceId}/transactions/${l.privateEventId}`}>My recorded movement</Link><Button disabled={Boolean(adding || unlink)} onClick={() => setUnlink(l)}>Unlink my payment</Button></li>)}</ul>
    {unlink && <HouseholdForm scope={scope} path={`${path}/${unlink.id}`} method="DELETE" version={unlink.version} label="Confirm unlink" body={() => undefined} affectedWorkspaces={[unlink.privateWorkspaceId]} onSaved={() => setUnlink(undefined)} onCancel={() => setUnlink(undefined)} onReload={() => { setUnlink(undefined); void mine.refetch(); }}><p>Unlinking preserves the cash and funding classification. Use an explicit transaction correction later if that classification is wrong.</p><label><input type="checkbox" required /> Keep the recorded cash and unlink this reference.</label></HouseholdForm>}
    {eligible && area.status === 'ACTIVE' && !adding && !unlink && <Button onClick={() => setAdding(event)}>Link my private payment</Button>}
    {adding && <><label>My private finance area<select disabled={pending} value={selected} onChange={e => setSelected(e.target.value)}><option value="">Choose my private area</option>{privateAreas.map(w => <option key={w.id} value={w.id}>{w.name}</option>)}</select></label>{!privateAreas.length && <p>Create a personal or freelance area before tracking your own private funding.</p>}
      {chosen && <FundingEditor key={`${chosen.id}:${adding.version}`} scope={scope} privateArea={chosen} event={adding} onPendingChange={setPending} payerRowId={adding.shared?.payers.find(p => p.participantId === me)?.id} onSaved={() => setAdding(undefined)} />}</>}
  </section>;
}
function FundingEditor({ scope, privateArea, event, payerRowId, onSaved, onPendingChange }: { scope: Scope; privateArea: Workspace; event: FundingTarget; payerRowId?: string; onSaved: () => void; onPendingChange: (pending: boolean) => void }) {
  const [mode, setMode] = useState('EXISTING'); const [busy, setBusy] = useState(false); const privateScope = { ...scope, workspaceId: privateArea.id }; const [cursor, setCursor] = useState<string>();
  const today = workspaceToday(privateArea.timezone); const [range, setRange] = useState({ from: today.slice(0, 7) + '-01', to: today }); const [message, setMessage] = useState('');
  const payments = useTransactionsQuery({ ...privateScope, filters: { ...range, limit: '20', ...(cursor ? { cursor } : {}) } }, { skip: mode !== 'EXISTING' });
  const reportPending = useCallback((pending: boolean) => { setBusy(pending); onPendingChange(pending); }, [onPendingChange]);
  const incoming = event.type === 'HOUSEHOLD_REFUND' || event.settlementDirection === 'IN';
  return <><label>Payment source<select disabled={busy} value={mode} onChange={e => setMode(e.target.value)}><option value="EXISTING">Link a recorded movement</option><option value="NEW">Record a new movement</option></select></label>
    {mode === 'EXISTING' && <><form className="area-form" onSubmit={e => { e.preventDefault(); if (busy) return; const d = new FormData(e.currentTarget); try { const from = dateOnly(String(d.get('from'))), to = dateOnly(String(d.get('to'))); if (from > to || (Date.parse(to) - Date.parse(from)) / 86400000 > 365) throw new Error(); setRange({ from, to }); setCursor(undefined); setMessage(''); } catch { setMessage('Choose a date range up to 366 days.'); } }}><TextField label="Private payment from" name="from" type="date" required defaultValue={range.from} /><TextField label="Private payment through" name="to" type="date" required defaultValue={range.to} /><Button type="submit">Find my payments</Button></form>{message && <p role="alert">{message}</p>}{payments.error && <ErrorNotice error={payments.error as ApiError} />}</>}
    {(mode === 'NEW' || !payments.error && payments.currentData) && <HouseholdForm key={`${mode}:${range.from}:${range.to}:${cursor ?? ''}`} scope={scope} path={`/workspaces/${scope.workspaceId}/household/events/${event.id}/my-funding`} label="Confirm my funding link" onPendingChange={reportPending} affectedWorkspaces={[privateArea.id]} onSaved={onSaved} onCancel={onSaved} body={d => ({ payerRowId, privateWorkspaceId: privateArea.id, ...(mode === 'NEW' ? { newPayment: { accountId: String(d.get('accountId')), date: dateOnly(String(d.get('date'))), amount: moneyInput(String(d.get('amount'))), title: String(d.get('title')) || undefined } } : { existingEventId: String(d.get('existingEventId')) }) })}>
      {mode === 'NEW' ? <><p>This records an actual {incoming ? 'credit' : 'debit'} in your private account. Use an existing payment if already recorded.</p><AccountSelect scope={privateScope} name="accountId" label="My private account" /><TextField label="My payment date" name="date" type="date" required max={today} defaultValue={event.date} /><TextField label="My payment amount (INR)" name="amount" required inputMode="decimal" /><TextField label="Private payment title (optional)" name="title" maxLength={200} /></> : <label>My recorded payment<select name="existingEventId" required defaultValue=""><option value="" disabled>Choose my payment</option>{payments.currentData?.items.filter(t => t.status === 'POSTED' && (incoming ? ['INCOME', 'FUNDING_IN'] : ['EXPENSE', 'FUNDING_OUT']).includes(t.type)).map(t => <option key={t.id} value={t.id}>{formatDate(t.date)} · {t.title} · {formatMoney(t.amount)}</option>)}</select></label>}
      <label><input type="checkbox" required /> Classify this as my household funding; keep it out of ordinary private consumption and income.</label>
    </HouseholdForm>}
    {mode === 'EXISTING' && !payments.error && payments.currentData?.nextCursor && <Button disabled={busy} onClick={() => setCursor(payments.currentData!.nextCursor!)}>More private payments</Button>}{cursor && <Button disabled={busy} onClick={() => setCursor(undefined)}>First private payments</Button>}
  </>;
}
