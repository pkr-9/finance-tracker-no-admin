import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, workspaceToday } from '../../shared/dates';
import { FinanceArea } from './FinanceArea';
import { FinanceForm } from './FinanceForm';
import { useAccountsQuery } from './ledgerApi';
import type { Account, Scope } from './ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';

export function Component() { return <FinanceArea>{(scope, area) => <Accounts scope={scope} area={area} />}</FinanceArea>; }
function Accounts({ scope, area }: { scope: Scope; area: Workspace }) {
  const [includeArchived, setIncludeArchived] = useState(false); const navigate = useNavigate();
  const accounts = useAccountsQuery({ ...scope, includeArchived });
  return <><PageHeading>Accounts</PageHeading><p>Balances in {area.name} · INR. {area.kind === 'HOUSEHOLD' ? 'Every household member can see these accounts and their balances.' : 'Only you can see these accounts.'}</p>
    <label className="checkbox"><input type="checkbox" checked={includeArchived} onChange={e => setIncludeArchived(e.target.checked)} /> Show archived accounts</label>
    {accounts.error && <ErrorNotice error={accounts.error as ApiError} retry={() => { void accounts.refetch(); }} />}
    {!accounts.currentData && !accounts.error && <p role="status">Loading accounts…</p>}
    {accounts.currentData?.some(account => account.legacyReconstructed) && <p>Legacy accounts show reconstructed activity, not verified bank balances. Open an account to reconcile it against a statement.</p>}
    {accounts.currentData?.length === 0 && <p>No accounts to show. {area.role === 'OWNER' ? 'Add cash, a bank account, a wallet or a credit card below.' : 'The owner can add accounts here.'}</p>}
    <div className="area-cards">{accounts.currentData?.map(account => <article key={account.id}><h2><Link to={`/w/${scope.workspaceId}/accounts/${account.id}`}>{account.name}</Link></h2><p>{account.type.replace(/_/g, ' ')}{account.archived ? ' · Archived' : ''}</p><p>Position: <strong>{formatMoney(account.position)}</strong></p>{account.type === 'CREDIT_CARD' && <p>Amount owed: {formatMoney(account.owedAmount)}</p>}</article>)}</div>
    {area.role === 'OWNER' && area.status === 'ACTIVE' && <section className="account-section"><h2>Add an account</h2><p>Up to 20 accounts per area, including archived accounts. Opening money is a starting position; it is not income.</p>
      <FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/accounts`} label="Create account" body={data => ({ name: data.get('name'), type: data.get('type'), openingBalance: moneyInput(String(data.get('openingBalance')), { allowZero: true, signed: true }), openingDate: dateOnly(String(data.get('openingDate'))) })} onSuccess={data => navigate(`/w/${scope.workspaceId}/accounts/${(data as Account).id}`)}>
        <TextField label="Account name" name="name" maxLength={100} required autoComplete="off" />
        <label>Account type<select name="type" defaultValue="BANK"><option value="BANK">Bank</option><option value="CASH">Cash</option><option value="WALLET">Wallet</option><option value="CREDIT_CARD">Credit card</option></select></label>
        <TextField label="Opening balance (INR)" name="openingBalance" defaultValue="0.00" inputMode="decimal" required hint="Use a minus sign for debt, such as -1200.50 owed on a credit card. A positive card balance is credit." />
        <TextField label="Opening date" name="openingDate" type="date" required defaultValue={workspaceToday(area.timezone)} max={workspaceToday(area.timezone)} min="0001-01-01" />
      </FinanceForm></section>}
    </>;
}
