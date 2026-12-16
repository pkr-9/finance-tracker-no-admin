import { commonBody } from './formBody';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import { useWorkspacesQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useOwnedTransferQuery } from './transactionApi';
import type { Transaction, Group } from './transactionApi';
import { AccountSelect, CommonFields, ReasonField } from './TransactionFields';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import type { ApiError } from '../../api/errors';
import { isUuid } from '../../api/errors';
import { formatMoney } from '../../shared/money';
export function Component() { return <FinanceArea>{(scope, area) => <Transfers scope={scope} area={area} />}</FinanceArea>; }
function Transfers({ scope, area }: { scope: Scope; area: Workspace }) {
  const { id } = useParams(); const [destination, setDestination] = useState(scope.workspaceId); const [pending, setPending] = useState(false); const areas = useWorkspacesQuery(scope.actorId); const navigate = useNavigate();
  if (id) return isUuid(id) ? <Owned key={id} scope={scope} area={area} id={id} /> : <PageHeading>Transfer unavailable</PageHeading>;
  const cross = destination !== scope.workspaceId;
  return <><PageHeading>Transfer money</PageHeading><p>Transfers move money between your accounts without recording income or spending. Use this for credit card repayments too.</p>{area.role === 'OWNER' && area.status === 'ACTIVE' ? <>
    <label>Destination area<select disabled={pending} value={destination} onChange={e => setDestination(e.target.value)}><option value={scope.workspaceId}>{area.name}</option>{area.kind !== 'HOUSEHOLD' && areas.currentData?.items.filter(w => w.id !== scope.workspaceId && w.kind !== 'HOUSEHOLD' && w.role === 'OWNER' && w.status === 'ACTIVE').map(w => <option key={w.id} value={w.id}>{w.name}</option>)}</select></label>
    <FinanceForm onPendingChange={setPending} key={destination} scope={scope} affectedWorkspaces={[destination]} path={cross ? '/owned-area-transfers' : `/workspaces/${scope.workspaceId}/transfers`} label="Save transfer" body={d => ({ ...commonBody(d), fromAccountId: d.get('fromAccountId'), toAccountId: d.get('toAccountId'), ...(cross ? { fromWorkspaceId: scope.workspaceId, toWorkspaceId: destination } : {}) })} onSuccess={d => navigate(cross ? `/w/${scope.workspaceId}/owned-transfers/${(d as Group).id}` : `/w/${scope.workspaceId}/transactions/${(d as Transaction).id}`)}><AccountSelect scope={scope} name="fromAccountId" label="From account" /><AccountSelect scope={{ ...scope, workspaceId: destination }} name="toAccountId" label="To account" /><CommonFields area={area} /></FinanceForm></> : <p>Only the area owner can record transfers.</p>}</>;
}
function Owned({ scope, area, id }: { scope: Scope; area: Workspace; id: string }) {
  const group = useOwnedTransferQuery({ ...scope, id }); const [draft, setDraft] = useState<Group>();
  if (group.error) return <ErrorNotice error={group.error as ApiError} retry={() => { void group.refetch(); }} />;
  if (!group.currentData) return <p role="status">Loading transfer…</p>;
  const g = group.currentData; const path = `/owned-area-transfers/${id}`; const affected = [g.from.workspaceId, g.to.workspaceId];
  return <><PageHeading>Transfer between your areas</PageHeading><p>{formatMoney(g.from.amount)} · {g.from.date} · {g.status}</p><p>Both sides are corrected or voided together.</p>{[g.from, g.to].map(t => <p key={t.id}><Link to={`/w/${t.workspaceId}/transactions/${t.id}`}>{t.postings.find(p => !p.reversal)?.accountName ?? 'Account'} · {t.workspaceId === g.from.workspaceId ? 'Outgoing' : 'Incoming'}</Link></p>)}
    {g.status === 'POSTED' && <><Button onClick={() => setDraft(g)}>Edit transfer</Button>{draft && <FinanceForm scope={scope} affectedWorkspaces={affected} path={path} patch version={draft.version} label="Save transfer correction" body={d => ({ ...commonBody(d), reason: d.get('reason') })} onSuccess={() => setDraft(undefined)}><CommonFields area={area} transaction={draft.from} reason /></FinanceForm>}
      <h2>Void both sides</h2><FinanceForm scope={scope} affectedWorkspaces={affected} path={`${path}/void`} version={g.version} label="Void both sides" body={d => ({ reason: d.get('reason') })}><ReasonField /></FinanceForm></>}</>;
}
