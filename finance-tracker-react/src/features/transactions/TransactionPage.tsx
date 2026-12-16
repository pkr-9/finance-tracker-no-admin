import { AllocationView } from '../household/AllocationView';
import { transactionBody, commonBody } from './formBody';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useTransactionQuery, useTransactionHistoryQuery, useVoidPreviewMutation } from './transactionApi';
import type { Transaction } from './transactionApi';
import { AccountSelect, TransactionFields, CommonFields, ReasonField } from './TransactionFields';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { formatDate } from '../../shared/dates';
export function Component() { const { id } = useParams(); return <FinanceArea>{(scope, area) => <Detail key={`${scope.workspaceId}:${id}`} scope={scope} area={area} />}</FinanceArea>; }
function Detail({ scope, area }: { scope: Scope; area: Workspace }) {
  const { id = '' } = useParams(); const saved = useTransactionQuery({ ...scope, id }, { skip: !isUuid(id) });
  // Explicit reload/success replaces the edit session. Background cache updates never erase a draft.
  const [draft, setDraft] = useState<Transaction>(); const navigate = useNavigate(); const [preview, result] = useVoidPreviewMutation();
  if (!isUuid(id)) return <PageHeading>Transaction unavailable</PageHeading>;
  if (saved.error) return <ErrorNotice error={saved.error as ApiError} retry={() => { void saved.refetch(); }} />;
  if (!saved.currentData) return <p role="status">Loading transaction…</p>;
  const t = saved.currentData; const path = `/workspaces/${scope.workspaceId}/transactions/${id}`;
  return <><PageHeading>{t.title}</PageHeading><p>{t.type} · {t.status} · {formatDate(t.date)} · {formatMoney(t.amount)}</p><p>{t.notes}</p><p>Recorded by {t.createdByDisplay}. Source: {t.source}. Revision {t.version}.</p>
    {t.importId&&<Link to={`/w/${scope.workspaceId}/imports/${t.importId}`}>View source import · row {t.importRowNumber}</Link>}
    <h2>Account movements</h2><ul>{t.postings.map((p, i) => <li key={i}>{p.accountName}: {formatMoney(p.signedAmount)} on {formatDate(p.effectiveDate)}{p.reversal ? ' (reversal)' : ''}</li>)}</ul>
    <h2>Report effects</h2>{t.reportEffects.length === 0 ? <p>This movement does not count as income or spending.</p> : <ul>{t.reportEffects.map((e, i) => <li key={i}>{e.categoryName}: {formatMoney(e.signedAmount)} · {e.effectType}{e.reversal ? ' (reversal)' : ''}</li>)}</ul>}
    {t.blockers.map(b => <p key={b.code}>{b.guidance}</p>)}{t.linkedResources.length > 0 && <><h2>Linked transactions</h2><ul>{t.linkedResources.map(l => <li key={l.eventId}><Link to={`/w/${scope.workspaceId}/transactions/${l.eventId}`}>{l.type.replace(/_/g, ' ').toLowerCase()}</Link></li>)}</ul></>}
    {t.availableActions.includes('MANAGE_SHARED') && <Link to={`/w/${scope.workspaceId}/household/events/${id}`}>Shared allocations and my private funding</Link>}
    {t.availableActions.includes('MANAGE_OWNED_TRANSFER') && <Link to={`/w/${scope.workspaceId}/owned-transfers/${t.operationGroupId}`}>Manage both sides of this transfer</Link>}
    {(t.availableActions.includes('EDIT') || t.availableActions.includes('EDIT_TRANSFER')) && <><Button onClick={() => setDraft(t)}>Edit transaction</Button>{draft && <section className="account-section"><h2>Correct transaction</h2><FinanceForm key={`${draft.id}:${draft.version}`} scope={scope} patch path={draft.type === 'TRANSFER' ? `/workspaces/${scope.workspaceId}/transfers/${id}` : path} version={draft.version} label="Save correction" body={d => draft.type === 'TRANSFER' ? { ...commonBody(d), fromAccountId: d.get('fromAccountId'), toAccountId: d.get('toAccountId'), reason: d.get('reason') } : transactionBody(d)} onSuccess={() => setDraft(undefined)}>
      {draft.type === 'TRANSFER' ? <><AccountSelect scope={scope} name="fromAccountId" label="From account" value={draft.postings.find(p => !p.reversal && p.signedAmount.startsWith('-'))?.accountId} /><AccountSelect scope={scope} name="toAccountId" label="To account" value={draft.postings.find(p => !p.reversal && !p.signedAmount.startsWith('-'))?.accountId} /><CommonFields area={area} transaction={draft} reason /></> : <TransactionFields scope={scope} area={area} transaction={draft} />}
    </FinanceForm><Button onClick={() => setDraft(undefined)}>Cancel editing</Button><p>If this record changes, copy your draft before cancelling and reopening the editor.</p></section>}</>}
    {t.availableActions.includes('REFUND') && <section className="account-section"><h2>Record a refund</h2><p>Up to {formatMoney(t.refundableAmount)} remains. Use the date money was actually returned; the original category is retained.</p><FinanceForm scope={scope} path={`${path}/refunds`} label="Save refund" body={d => ({ ...commonBody(d), accountId: d.get('accountId'), reason: d.get('reason') })} onSuccess={d => navigate(`/w/${scope.workspaceId}/transactions/${(d as Transaction).id}`)}><AccountSelect scope={scope} name="accountId" label="Refund account" value={t.postings.find(p => !p.reversal)?.accountId} /><CommonFields area={area} reason /></FinanceForm></section>}
    {t.availableActions.includes('VOID') && <section className="account-section"><h2>Void transaction</h2><p>Voiding reverses this transaction on its original date and keeps its history.</p><Button pending={result.isLoading} onClick={() => { void preview({ ...scope, id }); }}>Review void</Button>{result.error && <ErrorNotice error={result.error as ApiError} />}{result.data && <><ul>{result.data.affectedReports.map(r => <li key={r}>{r}</li>)}</ul>{result.data.blockers.map(b => <p key={b.code}>{b.guidance}</p>)}{result.data.allowed && <FinanceForm scope={scope} path={`${path}/void`} version={result.data.version} label="Confirm void" body={d => ({ reason: d.get('reason') })} onSuccess={() => result.reset()}><ReasonField /></FinanceForm>}</>}</section>}
    <History key={id} scope={scope} id={id} /><Link to={`/w/${scope.workspaceId}/transactions`}>Back to transactions</Link></>;
}
function History({ scope, id }: { scope: Scope; id: string }) {
  const [cursor, setCursor] = useState<string>(); const history = useTransactionHistoryQuery({ ...scope, id, cursor });
  return <section className="account-section"><h2>Revision history</h2>{history.error && <ErrorNotice error={history.error as ApiError} />}{history.currentData && <><ol>{history.currentData.items.map(r => <li key={r.id}><strong>Revision {r.version}: {r.type} · {formatMoney(r.amount)}</strong><p>{r.title} · {formatDate(r.date)} · {r.reason ?? 'Initial entry'}</p><p>{r.notes}</p><p>{r.actorDisplay} · {new Date(r.recordedAt).toLocaleString()}</p><ul>{r.postings.map((p, i) => <li key={i}>{p.accountName}: {formatMoney(p.signedAmount)} · {formatDate(p.effectiveDate)}{p.reversal ? ' (reversal)' : ''}</li>)}</ul>{r.shared && <AllocationView allocation={r.shared} />}</li>)}</ol>{history.currentData.nextCursor && <Button onClick={() => setCursor(history.currentData!.nextCursor)}>Older revisions</Button>}{cursor && <Button onClick={() => setCursor(undefined)}>Latest revisions</Button>}</>}</section>;
}
