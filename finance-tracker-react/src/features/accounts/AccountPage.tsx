import { Link, useParams } from 'react-router-dom';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { isUuid } from '../../api/errors';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, formatDate, workspaceToday } from '../../shared/dates';
import { FinanceArea } from './FinanceArea';
import { FinanceForm } from './FinanceForm';
import { useFinancialAccountQuery } from './ledgerApi';
import type { Scope } from './ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';

export function Component() { return <FinanceArea>{(scope, area) => <Account scope={scope} area={area} />}</FinanceArea>; }
function Account({ scope, area }: { scope: Scope; area: Workspace }) {
  const { id = '' } = useParams(); const account = useFinancialAccountQuery({ ...scope, id }, { skip: !isUuid(id) });
  if (!isUuid(id)) return <><PageHeading>Account unavailable</PageHeading><p>Choose an account from the list.</p></>;
  if (account.error) return <ErrorNotice error={account.error as ApiError} retry={() => { void account.refetch(); }} />;
  if (!account.currentData) return <p role="status">Loading account…</p>;
  const a = account.currentData; const path = `/workspaces/${scope.workspaceId}/accounts/${id}`;
  return <><PageHeading>{a.name}</PageHeading><p>{a.type.replace(/_/g, ' ')}{a.archived ? ' · Archived' : ''} · INR · as of {formatDate(a.asOf)}</p>
    {a.legacyReconstructed && <p>This account was reconstructed from legacy activity. Its initial zero is a reference point, not a verified bank balance. Use statement reconciliation to establish its balance.</p>}
    <p className="account-position">Position: <strong>{formatMoney(a.position)}</strong></p>{a.type === 'CREDIT_CARD' && <p>Amount owed: {formatMoney(a.owedAmount)}. A positive position means credit on the card.</p>}
    <p><Link to={`/w/${scope.workspaceId}/transactions?accountId=${id}`}>View account transactions</Link></p>
    {area.role === 'OWNER' && !a.archived && <p><Link to={`/w/${scope.workspaceId}/accounts/${id}/reconcile`}>Reconcile statement</Link></p>}
    <p>Opening balance: {formatMoney(a.openingBalance)} on {formatDate(a.openingDate)}. Opening balances do not count as income or spending.</p>
    {area.role === 'OWNER' && area.status === 'ACTIVE' && <>
      <section className="account-section"><h2>Account settings</h2><FinanceForm key={`settings:${a.version}`} scope={scope} path={path} patch version={a.version} label="Save account settings" body={data => ({ name: data.get('name'), archived: data.get('archived') === 'on' })}>
        <TextField label="Account name" name="name" defaultValue={a.name} required maxLength={100} /><label className="checkbox"><input name="archived" type="checkbox" defaultChecked={a.archived} /> Archive this account</label><p>Archived accounts keep their balance and history. New entries cannot use them. Uncheck to restore the account.</p>
      </FinanceForm></section>
      <section className="account-section"><h2>Correct opening balance</h2><p>This adds a correction to history. The opening date must be on or before all recorded activity, and cannot be in the future.</p>
        <FinanceForm key={`opening:${a.version}`} scope={scope} path={`${path}/opening-correction`} version={a.version} label="Save opening correction" body={data => ({ openingBalance: moneyInput(String(data.get('openingBalance')), { allowZero: true, signed: true }), openingDate: dateOnly(String(data.get('openingDate'))), reason: data.get('reason') })}>
          <TextField label="Corrected opening balance (INR)" name="openingBalance" defaultValue={a.openingBalance} inputMode="decimal" required hint="Enter card debt as a negative amount." /><TextField label="Corrected opening date" name="openingDate" type="date" defaultValue={a.openingDate} max={workspaceToday(area.timezone)} min="0001-01-01" required /><TextField label="Reason for correction" name="reason" required maxLength={500} />
        </FinanceForm></section><Button onClick={() => { void account.refetch(); }}>Reload saved account</Button><p>Reloading replaces these forms. Copy any unsaved changes you want to keep first.</p>
    </>}
    <section className="account-section"><h2>Opening history</h2><ol>{a.openingHistory.map(revision => <li key={revision.id}><strong>Revision {revision.version}: {formatMoney(revision.amount!)}</strong> · effective {formatDate(revision.date!)}<p>{revision.reason ?? 'Initial opening balance'}</p><p>Recorded {new Date(revision.recordedAt!).toLocaleString()}</p></li>)}</ol>{a.moreOpeningHistory && <p>Showing the latest 20 opening revisions. Earlier revisions are available in the complete history.</p>}<p><Link to={`/w/${scope.workspaceId}/transactions/${a.openingEventId}`}>Complete opening history</Link></p></section></>;
}
