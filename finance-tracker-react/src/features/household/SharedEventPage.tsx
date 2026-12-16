import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useTransactionQuery } from '../transactions/transactionApi';
import type { Transaction } from '../transactions/transactionApi';
import { HouseholdForm } from './HouseholdForm';
import { SharedExpenseFields } from './SharedExpenseFields';
import { AllocationView } from './AllocationView';
import { PrivateFunding } from './PrivateFunding';
import { sharedFields } from './householdValues';
import type { SharedInput } from './householdApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney, moneyInput, sumMoney } from '../../shared/money';
import { formatDate, dateOnly, workspaceToday } from '../../shared/dates';
export function Component() { const { id = '' } = useParams(); return <FinanceArea>{(scope, area) => area.kind === 'HOUSEHOLD' && isUuid(id) ? <SharedEvent key={`${scope.workspaceId}:${id}`} scope={scope} area={area} id={id} /> : <PageHeading>Shared entry unavailable</PageHeading>}</FinanceArea>; }
function SharedEvent({ scope, area, id }: { scope: Scope; area: Workspace; id: string }) {
  const query = useTransactionQuery({ ...scope, id }); const [editing, setEditing] = useState<Transaction>(); const [refunding, setRefunding] = useState<Transaction>(); const [voiding, setVoiding] = useState<Transaction>(); const navigate = useNavigate();
  const close = () => { setEditing(undefined); setRefunding(undefined); setVoiding(undefined); void query.refetch(); };
  if (query.error) return <ErrorNotice error={query.error as ApiError} retry={() => { void query.refetch(); }} />;
  if (!query.currentData) return <p role="status">Loading shared entry…</p>;
  const event = query.currentData; if (!event.shared) return <PageHeading>Shared allocation unavailable</PageHeading>;
  const initial: SharedInput | undefined = editing?.shared ? { date: editing.date, amount: editing.amount, title: editing.title, notes: editing.notes ?? undefined, categoryId: editing.reportEffects.find(e => !e.reversal)?.categoryId ?? '', payers: editing.shared.payers.map(p => ({ ...(p.participantId ? { participantId: p.participantId } : { sharedAccountId: p.sharedAccountId! }), amount: p.amount })), split: { method: 'EXACT', shares: editing.shared.shares.map(s => ({ participantId: s.participantId, amount: s.amount })) } } : undefined;
  const names = Object.fromEntries([...(editing?.shared?.payers ?? []).filter(p => p.participantId).map(p => [p.participantId!, p.displayName]), ...(editing?.shared?.shares ?? []).map(s => [s.participantId, s.displayName])]);
  return <><PageHeading>{event.title}</PageHeading><p>{formatDate(event.date)} · {formatMoney(event.amount)} · {event.status} · Revision {event.version}</p><p>{event.notes}</p><p>Recorded by {event.createdByDisplay}.</p><AllocationView allocation={event.shared} />
    <p><Link to={`/w/${scope.workspaceId}/transactions/${id}`}>Account movements and full revision history</Link></p>
    {!editing && !refunding && !voiding && area.status === 'ACTIVE' && <div className="budget-actions">{event.availableActions.includes('EDIT_SHARED') && <Button onClick={() => setEditing(event)}>Correct shared purchase</Button>}{event.availableActions.includes('REFUND_SHARED') && <Button onClick={() => setRefunding(event)}>Record shared refund</Button>}{event.availableActions.includes('VOID_SHARED') && <Button onClick={() => setVoiding(event)}>Void shared entry</Button>}</div>}
    {editing && initial && <section className="account-section"><h2>Correct shared purchase</h2><p>This appends a correction and recalculates member balances. Any private links to this entry are detached; their cash movements and funding classification remain. Each adult can review and relink their own payment afterward.</p>
      <HouseholdForm key={`${editing.id}:${editing.version}`} scope={scope} path={`/workspaces/${scope.workspaceId}/household/expenses/${id}`} method="PATCH" version={editing.version} label="Confirm shared correction" body={sharedFields} review previewEventId={id} onSaved={close} onCancel={() => setEditing(undefined)} onReload={close}>
        <SharedExpenseFields scope={scope} area={area} initial={initial} historicalNames={names} /><TextField label="Correction reason" name="reason" required maxLength={500} />
      </HouseholdForm></section>}
    {refunding && <Refund scope={scope} area={area} event={refunding} close={close} saved={value => { close(); navigate(`/w/${scope.workspaceId}/household/events/${(value as Transaction).id}`); }} />}
    {voiding && <section className="account-section"><h2>Void shared entry</h2><HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/transactions/${voiding.id}/void`} version={voiding.version} label="Confirm shared void" body={d => ({ reason: String(d.get('reason')) })} onSaved={close} onCancel={() => setVoiding(undefined)} onReload={close}><p>This reverses shared account movements, consumption and member obligations on their original dates. History and existing settlements remain. Any private links detach; private cash and funding classification are preserved. To correct a joint contribution or tracked allowance, void it and record its replacement.</p><TextField label="Void reason" name="reason" required maxLength={500} /><label><input type="checkbox" required /> I have reviewed the shared reversal and preserved private cash.</label></HouseholdForm></section>}
    {event.status === 'POSTED' && <PrivateFunding scope={scope} area={area} event={event} />}<p><Link to={`/w/${scope.workspaceId}/household`}>Back to household finances</Link></p>
  </>;
}
function Refund({ scope, area, event, close, saved }: { scope: Scope; area: Workspace; event: Transaction; close: () => void; saved: (v: unknown) => void }) {
  const allocation = event.shared!;
  return <section className="account-section"><h2>Shared refund</h2><p>Up to {formatMoney(event.refundableAmount)} remains. Specify who received the returned money and whose consumption decreased. Joint money returns to the same joint account. Other adults' private accounts are never credited automatically.</p>
    <HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/transactions/${event.id}/refunds`} label="Confirm shared refund" onSaved={saved} onCancel={close} body={d => {
      const payerReturns = allocation.payers.map(p => ({ originalPayerRowId: p.id, amount: moneyInput(String(d.get(`payer-${p.id}`) || '0'), { allowZero: true }) })).filter(p => p.amount !== '0.00');
      const shareReductions = allocation.shares.map(s => ({ participantId: s.participantId, amount: moneyInput(String(d.get(`share-${s.participantId}`) || '0'), { allowZero: true }) })).filter(s => s.amount !== '0.00');
      const amount = moneyInput(sumMoney(payerReturns.map(p => p.amount))); if (sumMoney(shareReductions.map(s => s.amount)) !== amount) throw new Error('Returned money and consumption reductions must total the same amount.');
      return { amount, date: dateOnly(String(d.get('date'))), reason: String(d.get('reason')), householdRefund: { payerReturns, shareReductions } };
    }}>
      <TextField label="Refund date" name="date" type="date" required min={event.date} max={workspaceToday(area.timezone)} defaultValue={workspaceToday(area.timezone)} /><h3>Money returned</h3>
      {allocation.payers.map(p => <TextField key={p.id} label={`Returned to ${p.displayName} (INR)`} name={`payer-${p.id}`} inputMode="decimal" defaultValue="0" hint={`Original contribution ${formatMoney(p.amount)}. Already returned ${formatMoney(allocation.refundedPayers?.[p.id] ?? '0')}.`} />)}
      <h3>Consumption reductions</h3>{allocation.shares.map(s => <TextField key={s.participantId} label={`Reduction for ${s.displayName} (INR)`} name={`share-${s.participantId}`} inputMode="decimal" defaultValue="0" hint={`Original share ${formatMoney(s.amount)}. Already reduced ${formatMoney(allocation.refundedShares?.[s.participantId] ?? '0')}.`} />)}<TextField label="Refund reason" name="reason" required maxLength={500} /><label><input type="checkbox" required /> I have reviewed who received money and whose share changes.</label>
    </HouseholdForm>
  </section>;
}
