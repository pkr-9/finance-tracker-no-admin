import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { FinanceForm } from '../accounts/FinanceForm';
import { useFinancialAccountQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useReconciliationPreviewMutation } from './transactionApi';
import { ReasonField } from './TransactionFields';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney, moneyInput } from '../../shared/money';
import { dateOnly, workspaceToday } from '../../shared/dates';
export function Component() { return <FinanceArea>{(scope, area) => <Reconcile scope={scope} area={area} />}</FinanceArea>; }
function Reconcile({ scope, area }: { scope: Scope; area: Workspace }) {
  const { id = '' } = useParams(); const account = useFinancialAccountQuery({ ...scope, id }, { skip: !isUuid(id) }); const [preview, result] = useReconciliationPreviewMutation();
  const [statement, setStatement] = useState<{ statementDate: string; statementBalance: string }>(); const [invalid, setInvalid] = useState(false); const [pending, setPending] = useState(false); const [done, setDone] = useState(false);
  if (!isUuid(id)) return <PageHeading>Account unavailable</PageHeading>;
  if (account.error) return <ErrorNotice error={account.error as ApiError} />;
  if (!account.currentData) return <p role="status">Loading account…</p>;
  const a = account.currentData;
  return <><PageHeading>{`Reconcile ${a.name}`}</PageHeading><p>Compare a statement with the recorded balance on that date. An explained adjustment changes the account position without changing income or spending.</p>{area.role === 'OWNER' && area.status === 'ACTIVE' && !a.archived ? <>
    <form className="area-form" onChange={() => { result.reset(); setStatement(undefined); setDone(false); }} onSubmit={e => {
      e.preventDefault(); const d = new FormData(e.currentTarget); setInvalid(false); setDone(false); let body;
      try { body = { statementDate: dateOnly(String(d.get('statementDate'))), statementBalance: moneyInput(String(d.get('statementBalance')), { allowZero: true, signed: true }) }; } catch { setInvalid(true); return; }
      setStatement(body); void preview({ ...scope, id, ...body });
    }}><fieldset disabled={result.isLoading || pending}><TextField label="Statement date" name="statementDate" type="date" defaultValue={workspaceToday(area.timezone)} min={a.openingDate} max={workspaceToday(area.timezone)} required /><TextField label="Statement balance (INR)" name="statementBalance" inputMode="decimal" required hint="Enter credit card debt as a negative balance." /></fieldset><Button type="submit" disabled={pending} pending={result.isLoading}>Preview difference</Button></form>
    {invalid && <p role="alert">Enter a valid date and an amount with up to two decimal places.</p>}{result.error && <ErrorNotice error={result.error as ApiError} />}
    {result.data && statement && <section className="account-section"><h2>Review statement difference</h2><p>Recorded balance: {formatMoney(result.data.calculatedBalance)}</p><p>Adjustment: {formatMoney(result.data.difference)}</p><FinanceForm onPendingChange={setPending} scope={scope} path={`/workspaces/${scope.workspaceId}/accounts/${id}/reconciliations`} version={result.data.accountVersion} label="Confirm reconciliation" body={d => ({ ...statement, reason: d.get('reason') })} onSuccess={() => { result.reset(); setStatement(undefined); setDone(true); }}><ReasonField /></FinanceForm></section>}{done && <p role="status">Reconciliation saved.</p>}
    </> : <p>Only the owner can reconcile an active account.</p>}<Link to={`/w/${scope.workspaceId}/accounts/${id}`}>Back to account</Link></>;
}
