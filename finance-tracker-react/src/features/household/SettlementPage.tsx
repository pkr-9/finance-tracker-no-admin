import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import { useMembersQuery } from '../workspaces/workspaceApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useSettlementQuery } from './settlementApi';
import type { SettlementDetail } from './settlementApi';
import { PrivateFunding } from './PrivateFunding';
import { HouseholdForm } from './HouseholdForm';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { formatDate } from '../../shared/dates';

const choices = {
  CONFIRM: ['Confirm payment','confirmation'], DISPUTE: ['Dispute payment','dispute'], CANCEL: ['Cancel proposal','cancellation'],
  REQUEST_REVERSAL: ['Request reversal','reversal-requests'], CONFIRM_REVERSAL: ['Confirm reversal','decision'], DISPUTE_REVERSAL: ['Dispute reversal','decision'],
} as const;
type Choice = keyof typeof choices;
export function Component() {
  const { id } = useParams();
  return <FinanceArea>{(scope, area) => id && isUuid(id) && area.kind === 'HOUSEHOLD' ? <Detail key={id} scope={scope} area={area} id={id} /> : <PageHeading>Settlement unavailable</PageHeading>}</FinanceArea>;
}
function Detail({ scope, area, id }: { scope: Scope; area: Workspace; id: string }) {
  const query = useSettlementQuery({ ...scope, id });
  const members = useMembersQuery(scope);
  const [draft, setDraft] = useState<{ action: Choice; data: SettlementDetail }>();
  const error = query.error ?? members.error;
  if (error) return <ErrorNotice error={error as ApiError} />;
  const data = query.currentData;
  if (!data || !members.currentData) return <p role="status">Loading settlement…</p>;
  const s = data.settlement, me = members.currentData.adults.find(p => p.userId === scope.actorId)?.participantId;
  const base = `/workspaces/${scope.workspaceId}/household`;
  const latest = data.latestReversal;
  const reversalDraft = draft && (draft.action === 'CONFIRM_REVERSAL' || draft.action === 'DISPUTE_REVERSAL') ? draft.data.latestReversal : null;
  const close = () => { setDraft(undefined); void query.refetch(); };
  return <><PageHeading>Household payment</PageHeading><p>{formatMoney(s.amount)} from {s.fromName} to {s.toName} · {formatDate(s.date)}</p>
    <p>Status: <strong>{s.status}</strong> · Proposed by {s.proposerId === s.fromParticipantId ? s.fromName : s.toName}</p>{s.note && <p>{s.note}</p>}
    {latest && <p>Reversal: {latest.status} · {latest.reason}</p>}
    {!draft && area.status === 'ACTIVE' && <div className="budget-actions">{(Object.keys(choices) as Choice[]).filter(a => data.availableActions.includes(a)).map(a =>
      <Button key={a} onClick={() => setDraft({ action: a, data })}>{choices[a][0]}</Button>)}</div>}
    {draft && <section><h2>{choices[draft.action][0]}</h2>
      <HouseholdForm scope={scope} path={reversalDraft ? `${base}/settlement-reversals/${reversalDraft.id}/decision` : `${base}/settlements/${id}/${choices[draft.action][1]}`}
        version={reversalDraft ? reversalDraft.version : draft.data.settlement.version} label="Save decision" onSaved={close} onCancel={close} onReload={close}
        body={d => reversalDraft ? { decision: draft.action === 'CONFIRM_REVERSAL' ? 'CONFIRM' : 'DISPUTE', reason: String(d.get('reason') || '') || null }
          : draft.action === 'CONFIRM' ? {} : { reason: String(d.get('reason')) }}>
        <p>{draft.action === 'CONFIRM' ? 'Confirm that this payment took place. It will reduce the amount owed between these adults.' :
          draft.action === 'CONFIRM_REVERSAL' ? 'This restores the original obligation. Any private cash movement is retained.' :
          draft.action === 'REQUEST_REVERSAL' ? 'The other adult must confirm before the original obligation is restored.' : 'This decision will be visible in household history.'}</p>
        {!['CONFIRM','CONFIRM_REVERSAL'].includes(draft.action) && <TextField label="Shared reason" name="reason" required maxLength={500} />}
        <label><input type="checkbox" required /> I have reviewed this decision.</label>
      </HouseholdForm></section>}
    {!draft && me && s.eventId && data.availableActions.includes('PRIVATE_FUNDING') && <PrivateFunding scope={scope} area={area}
      event={{ id: s.eventId, version: s.version, type: 'SETTLEMENT', date: s.date, settlementDirection: me === s.toParticipantId ? 'IN' : 'OUT' }} />}
    <p><Link to={`/w/${scope.workspaceId}/history`}>View household history</Link> · <Link to={`/w/${scope.workspaceId}/household/settlements`}>All settlements</Link></p>
  </>;
}
