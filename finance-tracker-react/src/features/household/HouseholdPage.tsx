import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import { useMembersQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import type { Transaction } from '../transactions/transactionApi';
import { AccountSelect } from '../transactions/TransactionFields';
import { useCategoriesQuery } from '../accounts/ledgerApi';
import { useHouseholdBalancesQuery } from './householdApi';
import { HouseholdForm } from './HouseholdForm';
import { SharedExpenseFields } from './SharedExpenseFields';
import { sharedFields } from './householdValues';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, workspaceToday } from '../../shared/dates';
export function Component() { return <FinanceArea>{(scope, area) => area.kind === 'HOUSEHOLD' ? <Household scope={scope} area={area} /> : <PageHeading>Choose a household area</PageHeading>}</FinanceArea>; }
function Household({ scope, area }: { scope: Scope; area: Workspace }) {
  const [pending, setPending] = useState(false); const balances = useHouseholdBalancesQuery(scope); const navigate = useNavigate(); const [mode, setMode] = useState<'purchase' | 'contribution' | 'allowance'>();
  const saved = (value: unknown) => navigate(`/w/${scope.workspaceId}/household/events/${(value as Transaction).id}`);
  return <><PageHeading>Household finances</PageHeading><p>{area.name}. Shared purchases, joint funds and each adult's responsibility stay distinct.</p>
    <h2>Member balances</h2><p>Positive means owed to an adult; negative means they owe. These are recorded obligations, not bank balances.</p>
    {balances.error && <ErrorNotice error={balances.error as ApiError} retry={() => { void balances.refetch(); }} />}{!balances.error && balances.currentData && <><ul>{balances.currentData.participants.map(p => <li key={p.participantId}>{p.displayName}{!p.active ? ' (former member)' : ''}: {formatMoney(p.amount)} · <Link to={`/w/${scope.workspaceId}/transactions?participantId=${p.participantId}`}>Related records</Link></li>)}</ul>{balances.currentData.settlementsAvailable && <p><Link to={`/w/${scope.workspaceId}/household/settlements`}>Record or review settlements</Link> · <Link to={`/w/${scope.workspaceId}/departure`}>My departure statement</Link></p>}{!balances.currentData.settlementsAvailable && <p>Settlement recording will be available with the settlement workflow. These balances do not claim that money has been transferred.</p>}</>}
    <p><Link to={`/w/${scope.workspaceId}/transactions`}>Browse shared records and history</Link></p>
    {area.status === 'ACTIVE' && <><div className="budget-actions"><Button disabled={pending} onClick={() => setMode('purchase')}>Add shared purchase</Button><Button disabled={pending} onClick={() => setMode('contribution')}>Record joint contribution</Button>{area.role === 'OWNER' && <Button disabled={pending} onClick={() => setMode('allowance')}>Record allowance</Button>}</div>
      {mode === 'purchase' && <section className="account-section"><h2>New shared purchase</h2><HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/household/expenses`} label="Confirm shared purchase" body={sharedFields} review onPendingChange={setPending} onSaved={saved} onCancel={() => setMode(undefined)}><SharedExpenseFields scope={scope} area={area} /></HouseholdForm></section>}
      {mode === 'contribution' && <Contribution onPendingChange={setPending} scope={scope} area={area} onSaved={saved} onCancel={() => setMode(undefined)} />}{mode === 'allowance' && <Allowance onPendingChange={setPending} scope={scope} area={area} onSaved={saved} onCancel={() => setMode(undefined)} />}</>}
  </>;
}
function PaymentFields({ area }: { area: Workspace }) { return <><TextField label="Payment date" name="date" type="date" required max={workspaceToday(area.timezone)} defaultValue={workspaceToday(area.timezone)} /><TextField label="Amount (INR)" name="amount" required inputMode="decimal" /><TextField label="Shared notes" name="notes" maxLength={2000} /></>; }
function payment(data: FormData) { return { date: dateOnly(String(data.get('date'))), amount: moneyInput(String(data.get('amount'))), notes: String(data.get('notes') ?? '') || null }; }
function Contribution({ scope, area, onSaved, onCancel, onPendingChange }: { onPendingChange: (pending: boolean) => void; scope: Scope; area: Workspace; onSaved: (v: unknown) => void; onCancel: () => void }) {
  const members = useMembersQuery(scope);
  return <section className="account-section"><h2>Joint contribution</h2><p>This credits the joint account. It creates no income, consumption or personal receivable. Private funding is a separate optional action.</p>{members.error ? <ErrorNotice error={members.error as ApiError} /> : members.currentData && <HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/household/contributions`} label="Confirm contribution" body={d => ({ ...payment(d), participantId: String(d.get('participantId')), sharedAccountId: String(d.get('sharedAccountId')) })} onPendingChange={onPendingChange} onSaved={onSaved} onCancel={onCancel}>
    <label>Contributor<select name="participantId" required defaultValue={members.currentData.adults.find(a => a.userId === scope.actorId)?.participantId}>{members.currentData.adults.filter(a => area.role === 'OWNER' || a.userId === scope.actorId).map(a => <option value={a.participantId} key={a.participantId}>{a.displayName}</option>)}</select></label><AccountSelect scope={scope} name="sharedAccountId" label="Joint account receiving money" /><PaymentFields area={area} />
  </HouseholdForm>}</section>;
}
function Allowance({ scope, area, onSaved, onCancel, onPendingChange }: { onPendingChange: (pending: boolean) => void; scope: Scope; area: Workspace; onSaved: (v: unknown) => void; onCancel: () => void }) {
  const members = useMembersQuery(scope); const categories = useCategoriesQuery({ ...scope, includeArchived: false }); const [tracked, setTracked] = useState(true);
  const error = members.error ?? categories.error;
  return <section className="account-section"><h2>Dependent allowance</h2><p>A tracked pocket receives a transfer; later purchases count as consumption. An untracked allowance counts once when paid.</p>{error ? <ErrorNotice error={error as ApiError} /> : members.currentData && categories.currentData && <HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/household/allowances`} label="Confirm allowance" body={d => ({ ...payment(d), fromAccountId: String(d.get('fromAccountId')), dependentId: String(d.get('dependentId')), ...(tracked ? { toTrackedAccountId: String(d.get('toTrackedAccountId')) } : { categoryId: String(d.get('categoryId')) }) })} onPendingChange={onPendingChange} onSaved={onSaved} onCancel={onCancel}>
    <label>Dependent<select name="dependentId" required defaultValue=""><option value="" disabled>Choose a dependent</option>{members.currentData.dependents.map(d => <option key={d.id} value={d.id}>{d.displayName}</option>)}</select></label><AccountSelect scope={scope} name="fromAccountId" label="Allowance source account" />
    <label>Allowance destination<select value={tracked ? 'TRACKED' : 'UNTRACKED'} onChange={e => setTracked(e.target.value === 'TRACKED')}><option value="TRACKED">Tracked pocket account</option><option value="UNTRACKED">Untracked recipient</option></select></label>
    {tracked ? <AccountSelect scope={scope} name="toTrackedAccountId" label="Tracked pocket account" /> : <label>Allowance category<select name="categoryId" required defaultValue=""><option value="" disabled>Choose a category</option>{categories.currentData.filter(c => c.applicableTo === 'EXPENSE').map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label>}<PaymentFields area={area} />
  </HouseholdForm>}</section>;
}
