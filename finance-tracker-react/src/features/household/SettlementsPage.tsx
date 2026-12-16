import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import { useMembersQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useHouseholdBalancesQuery } from './householdApi';
import { useSettlementsQuery } from './settlementApi';
import type { SettlementDetail } from './settlementApi';
import { HouseholdForm } from './HouseholdForm';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, formatDate, workspaceToday } from '../../shared/dates';

export function Component() {
  return <FinanceArea>{(scope, area) => area.kind === 'HOUSEHOLD' ? <Settlements scope={scope} area={area} /> : <PageHeading>Choose a household</PageHeading>}</FinanceArea>;
}
function Settlements({ scope, area }: { scope: Scope; area: Workspace }) {
  const [status, setStatus] = useState('');
  const [cursor, setCursor] = useState<string>();
  const list = useSettlementsQuery({ ...scope, status: status || undefined, cursor });
  const members = useMembersQuery(scope);
  const balances = useHouseholdBalancesQuery(scope);
  const navigate = useNavigate();
  const error = list.error ?? members.error ?? balances.error;
  if (error) return <ErrorNotice error={error as ApiError} />;
  const me = members.currentData?.adults.find(a => a.userId === scope.actorId)?.participantId;
  const people = balances.currentData?.participants ?? [];
  const myBalance = people.find(p => p.participantId === me);
  const paying = myBalance?.amount.startsWith('-');
  const others = people.filter(p => p.active && p.participantId !== me && p.amount !== '0.00' && p.amount.startsWith('-') !== paying);
  const today = workspaceToday(area.timezone);
  const nextCursor = list.currentData?.nextCursor;
  return <><PageHeading>Household settlements</PageHeading>
    <p>Record a payment made outside Finance Tracker. Either adult can propose it. The other adult confirms the amount before balances change.</p>
    {myBalance && <p>Your balance: {formatMoney(myBalance.amount)}</p>}
    {myBalance && myBalance.amount !== '0.00' && others.length > 0 && area.status === 'ACTIVE' && <section>
      <h2>{paying ? 'Record a payment you made' : 'Record a payment you received'}</h2>
      <HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/household/settlements`} label="Propose settlement"
        body={d => ({ fromParticipantId: paying ? me : d.get('party'), toParticipantId: paying ? d.get('party') : me,
          amount: moneyInput(String(d.get('amount'))), date: dateOnly(String(d.get('date'))), note: String(d.get('note') || '') || null })}
        onSaved={v => navigate(`/w/${scope.workspaceId}/household/settlements/${(v as SettlementDetail).settlement.id}`)}>
        <label>{paying ? 'Paid to' : 'Received from'}<select name="party" required defaultValue=""><option value="">Choose a member</option>
          {others.map(p => <option key={p.participantId} value={p.participantId}>{p.displayName} · {formatMoney(p.amount)}</option>)}</select></label>
        <TextField label="Payment amount (INR)" name="amount" inputMode="decimal" required />
        <TextField label="Payment date" name="date" type="date" defaultValue={today} max={today} required />
        <TextField label="Shared note (optional)" name="note" maxLength={500} />
      </HouseholdForm></section>}
    <h2>Recorded settlements</h2><label>Status<select value={status} onChange={e => { setStatus(e.target.value); setCursor(undefined); }}>
      <option value="">All statuses</option>{['PROPOSED','CONFIRMED','DISPUTED','CANCELLED','REVERSED'].map(s => <option key={s}>{s}</option>)}</select></label>
    {!list.currentData ? <p role="status">Loading settlements…</p> : list.currentData.items.length === 0 ? <p>No settlements match this view.</p> :
      <ul>{list.currentData.items.map(s => <li key={s.id}><Link to={`/w/${scope.workspaceId}/household/settlements/${s.id}`}>{s.fromName} to {s.toName} · {formatMoney(s.amount)}</Link> · {formatDate(s.date)} · {s.status}</li>)}</ul>}
    {nextCursor && <Button onClick={() => setCursor(nextCursor)}>More settlements</Button>}
    {cursor && <Button onClick={() => setCursor(undefined)}>First page</Button>}
  </>;
}
