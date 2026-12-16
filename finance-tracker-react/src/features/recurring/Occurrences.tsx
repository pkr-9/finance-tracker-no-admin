import { HouseholdForm } from '../household/HouseholdForm';
import { SharedExpenseFields } from '../household/SharedExpenseFields';
import { sharedFields } from '../household/householdValues';
import type { SharedInput } from '../household/householdApi';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useOccurrencesQuery } from './recurringApi';
import type { Occurrence } from './recurringApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { RecurringForm } from './RecurringForm';
import { AccountSelect } from '../transactions/TransactionFields';
import { useTransactionsQuery } from '../transactions/transactionApi';
import { occurrenceRange } from './recurringValues';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, formatDate, workspaceToday } from '../../shared/dates';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
export function Occurrences({ scope, area, ruleId }: { scope: Scope; area: Workspace; ruleId?: string }) {
  const today = workspaceToday(area.timezone); const [filters, setFilters] = useState<Record<string, string>>({ from: today.slice(0, 7) + '-01', to: today }); const [message, setMessage] = useState('');
  const query = useOccurrencesQuery({ ...scope, filters: { ...filters, ...(ruleId ? { ruleId } : {}) } });
  const owner = area.role === 'OWNER' && area.status === 'ACTIVE';
  return <section className="account-section"><h2>Expected dates and outcomes</h2><p>Plans never change balances or budgets automatically. Overdue means the date has passed in the plan's timezone. Paused plans stay visible here but are excluded from expected report totals.</p>
    <form className="area-form" onSubmit={e => { e.preventDefault(); const data = new FormData(e.currentTarget); try { setFilters({ ...occurrenceRange(String(data.get('from')), String(data.get('to'))), ...(data.get('status') ? { status: String(data.get('status')) } : {}) }); setMessage(''); } catch { setMessage('Choose a valid date range of up to 366 days.'); } }}>
      <TextField label="Expected from" name="from" type="date" required defaultValue={filters.from} min="0001-01-01" max="9999-12-31" /><TextField label="Expected through" name="to" type="date" required defaultValue={filters.to} min="0001-01-01" max="9999-12-31" />
      <label>Outcome<select name="status" defaultValue=""><option value="">All outcomes</option>{['EXPECTED', 'OVERDUE', 'POSTED', 'SKIPPED'].map(s => <option key={s}>{s}</option>)}</select></label><Button type="submit">View expected dates</Button>
    </form>{message && <p role="alert">{message}</p>}{query.error && <ErrorNotice error={query.error as ApiError} retry={() => { void query.refetch(); }} />}{!query.currentData && !query.error && <p role="status">Loading expected dates…</p>}
    {!query.error && query.currentData && <>{query.currentData.generationPending && <p role="status">More dates are being prepared. This list is incomplete; reload shortly.</p>}<p>Dates are prepared up to {query.currentData.horizonDays} days ahead. A later range can be empty even when a plan continues.</p>
      {!query.currentData.items.length && <p>No prepared dates match these filters.</p>}{query.currentData.items.map(o => <OccurrenceCard key={o.id} scope={scope} area={area} occurrence={o} owner={owner} reload={() => { void query.refetch(); }} />)}
      {query.currentData.nextCursor && <Button onClick={() => setFilters({ ...filters, cursor: query.currentData!.nextCursor! })}>Next dates</Button>}{filters.cursor && <Button onClick={() => { const next = { ...filters }; delete next.cursor; setFilters(next); }}>First dates</Button>}<Button onClick={() => { void query.refetch(); }}>Reload expected dates</Button></>}
  </section>;
}
function OccurrenceCard({ scope, area, occurrence: current, owner, reload }: { scope: Scope; area: Workspace; occurrence: Occurrence; owner: boolean; reload: () => void }) {
  const [target, setTarget] = useState<Occurrence>(); const o = target ?? current;
  const [action, changeAction] = useState<'posting' | 'link' | 'skip' | 'outcome-reset'>(); const setAction = (value?: typeof action) => { setTarget(value ? current : undefined); changeAction(value); }; const [mode, setMode] = useState(0); const path = `/workspaces/${scope.workspaceId}/occurrences/${o.id}`;
  const basic = o.templateKind === 'BASIC' ? o.template : undefined;
  const unresolved = o.status === 'EXPECTED' || o.status === 'OVERDUE'; const close = () => { setAction(undefined); reload(); };
  return <article className="budget-card"><h3>{o.ruleName} · {formatDate(o.date)}</h3><p>{o.status} · {o.direction} · Expected {formatMoney(o.expectedAmount)} · {o.timezone} · Schedule version {o.ruleVersion}</p>
    {o.ruleState !== 'ACTIVE' && <p>Plan is {o.ruleState.toLowerCase()}.</p>}{o.reason && <p>{o.reason}</p>}{o.eventId && <Link to={`/w/${scope.workspaceId}/transactions/${o.eventId}`}>View recorded payment</Link>}
    {!action && owner && <div className="budget-actions">{unresolved ? <>{o.ruleState !== 'PAUSED' && <><Button onClick={() => setAction('posting')}>Record payment</Button><Button onClick={() => setAction('link')}>Link recorded payment</Button></>}<Button onClick={() => setAction('skip')}>Skip this date</Button></> : <Button onClick={() => setAction('outcome-reset')}>Reset outcome</Button>}</div>}
    {action && <section key={`${action}:${mode}`}><h4>{action === 'posting' ? 'Record a payment' : action === 'link' ? 'Link a payment already recorded' : action === 'skip' ? 'Skip this expected date' : 'Reset this outcome'}</h4>
      {action === 'link' ? <LinkPayment scope={scope} area={area} occurrence={o} onSaved={close} onCancel={() => setAction(undefined)} onReload={close} /> : action === 'posting' && o.templateKind === 'HOUSEHOLD' ? <HouseholdForm scope={scope} path={`${path}/posting`} version={o.version} label="Confirm shared payment" body={data => ({ actualInput: sharedFields(data) })} review reviewBody={payload => (payload as { actualInput: SharedInput }).actualInput} onSaved={close} onCancel={() => setAction(undefined)} onReload={close}><SharedExpenseFields scope={scope} area={area} initial={{ ...o.template, date: o.date <= workspaceToday(area.timezone) ? o.date : workspaceToday(area.timezone) }} /></HouseholdForm> : <RecurringForm scope={scope} path={`${path}/${action}`} version={o.version} label={action === 'posting' ? 'Confirm payment' : action === 'skip' ? 'Confirm skip' : 'Confirm reset'} onSaved={close} onCancel={() => setAction(undefined)} onReload={() => { setMode(mode + 1); close(); }} body={data => action === 'posting' ? { actualInput: { type: basic?.type, categoryId: o.template.categoryId, accountId: String(data.get('accountId')), amount: moneyInput(String(data.get('amount'))), date: dateOnly(String(data.get('date'))), title: String(data.get('title')), notes: String(data.get('notes') || '') || null } } : { reason: String(data.get('reason') || '') || null }}>
        {action === 'posting' ? <><p>This creates a transaction and changes your balances. Keep the planned direction and category; use the amount, date and account actually paid.</p><AccountSelect scope={scope} name="accountId" label="Paid from or into account" value={basic?.accountId} /><TextField label="Actual amount (INR)" name="amount" required inputMode="decimal" defaultValue={o.expectedAmount} /><TextField label="Payment date" name="date" type="date" required min="0001-01-01" max={workspaceToday(area.timezone)} defaultValue={o.date <= workspaceToday(area.timezone) ? o.date : workspaceToday(area.timezone)} /><TextField label="Payment title" name="title" required maxLength={200} defaultValue={o.template.title} /><TextField label="Payment notes" name="notes" maxLength={2000} defaultValue={o.template.notes ?? ''} /></> : <>{action === 'outcome-reset' && <p>This detaches the outcome and keeps the recorded transaction and balance unchanged. To change money, open that transaction after resetting. You can link it again if it still matches.</p>}<TextField label={action === 'skip' ? 'Reason (optional)' : 'Reason'} name="reason" maxLength={500} required={action === 'outcome-reset'} /></>}
      </RecurringForm>}
    </section>}
  </article>;
}
function LinkPayment({ scope, area, occurrence: o, onSaved, onCancel, onReload }: { scope: Scope; area: Workspace; occurrence: Occurrence; onSaved: () => void; onCancel: () => void; onReload: () => void }) {
  const today = workspaceToday(area.timezone); const [range, setRange] = useState({ from: today.slice(0, 7) + '-01', to: today }); const [cursor, setCursor] = useState<string>(); const [message, setMessage] = useState('');
  const query = useTransactionsQuery({ ...scope, filters: { ...range, type: o.templateKind === 'HOUSEHOLD' ? 'HOUSEHOLD_EXPENSE' : o.template.type, categoryId: o.template.categoryId, status: 'POSTED', limit: '20', ...(cursor ? { cursor } : {}) } });
  return <><p>Select a matching transaction in this area. Its direction and category must match; its amount and date may differ. Linking does not record another payment.</p>
    <form className="area-form" onSubmit={e => { e.preventDefault(); const data = new FormData(e.currentTarget); try { setRange(occurrenceRange(String(data.get('from')), String(data.get('to')))); setCursor(undefined); setMessage(''); } catch { setMessage('Choose up to 366 days of recorded payments.'); } }}><TextField label="Payment search from" name="from" type="date" required defaultValue={range.from} /><TextField label="Payment search through" name="to" type="date" required defaultValue={range.to} max={today} /><Button type="submit">Find payments</Button></form>
    {message && <p role="alert">{message}</p>}{query.error && <ErrorNotice error={query.error as ApiError} retry={() => { void query.refetch(); }} />}
    {!query.error && query.currentData && <><RecurringForm scope={scope} path={`/workspaces/${scope.workspaceId}/occurrences/${o.id}/posting`} version={o.version} label="Confirm payment link" body={data => ({ existingEventId: String(data.get('existingEventId')) })} onSaved={onSaved} onCancel={onCancel} onReload={onReload}>
      <label>Recorded payment<select key={`${range.from}:${range.to}:${cursor ?? ''}`} name="existingEventId" required defaultValue=""><option value="" disabled>Choose a payment</option>{query.currentData.items.filter(t => t.status === 'POSTED').map(t => <option key={t.id} value={t.id}>{formatDate(t.date)} · {t.title} · {formatMoney(t.amount)}</option>)}</select></label>{!query.currentData.items.length && <p>No matching payments in this range.</p>}
    </RecurringForm>{query.currentData.nextCursor && <Button onClick={() => setCursor(query.currentData!.nextCursor!)}>More payments</Button>}{cursor && <Button onClick={() => setCursor(undefined)}>First payments</Button>}</>}
  </>;
}
