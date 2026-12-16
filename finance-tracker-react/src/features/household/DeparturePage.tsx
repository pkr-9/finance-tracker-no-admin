import { useEffect, useRef, useState } from 'react';
import { useDispatch } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace, Adult } from '../workspaces/workspaceApi';
import { useMembersQuery } from '../workspaces/workspaceApi';
import { workspaceChanged } from '../workspaces/state';
import { useIdentityActionMutation } from '../identity/identityApi';
import { useDepartureStatementQuery, useLazyDepartureStatementQuery } from './settlementApi';
import { HouseholdForm } from './HouseholdForm';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { formatDate } from '../../shared/dates';

const blockers: Record<string,string> = {
  TRANSFER_OWNERSHIP: 'Transfer ownership before leaving.', OUTSTANDING_BALANCE: 'Your household balance must be zero.',
  PENDING_SETTLEMENT: 'Resolve open settlement or reversal requests.', DEPENDENT_RESPONSIBILITY: 'Reassign or archive the dependents you are responsible for.',
};
export function Component() {
  return <FinanceArea>{(scope, area) => area.kind === 'HOUSEHOLD' ? <Departure scope={scope} area={area} /> : <PageHeading>Choose a household</PageHeading>}</FinanceArea>;
}
function Departure({ scope, area }: { scope: Scope; area: Workspace }) {
  const [cursor, setCursor] = useState<string>();
  const [exporting, setExporting] = useState(false);
  const [message, setMessage] = useState('');
  const statement = useDepartureStatementQuery({ ...scope, cursor });
  const [readPage] = useLazyDepartureStatementQuery();
  const dispatch = useDispatch(), navigate = useNavigate();
  const [leaveVersion, setLeaveVersion] = useState<number>();
  const activeScope = useRef<symbol | null>(null);
  useEffect(() => {
    activeScope.current = Symbol();
    return () => { activeScope.current = null; };
  }, [scope.actorId, scope.workspaceId]);
  async function download() {
    const owner = activeScope.current;
    if (!owner) return;
    setExporting(true); setMessage('');
    try {
      const first = await readPage(scope, false).unwrap();
      const items = [...first.items];
      let next = first.nextCursor;
      while (next && activeScope.current === owner) {
        const page = await readPage({ ...scope, cursor: next }, false).unwrap();
        if (page.membershipVersion !== first.membershipVersion || page.balance !== first.balance) throw new Error('Statement changed');
        items.push(...page.items); next = page.nextCursor;
      }
      if (activeScope.current !== owner) return;
      const record = { household: area.name, currency: 'INR', downloadedAt: new Date().toISOString(), participantId: first.participantId, balance: first.balance, blockers: first.blockers.map(b => b.code), entries: items };
      const url = URL.createObjectURL(new Blob([JSON.stringify(record, null, 2)], { type: 'application/json' }));
      const a = document.createElement('a'); a.href = url; a.download = 'my-household-statement.json'; a.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch { setMessage('Could not finish the statement. Reload it and try again while you still have access.'); }
    finally { setExporting(false); }
  }
  const data = statement.currentData;
  const nextCursor = data?.nextCursor;
  if (statement.error) return <ErrorNotice error={statement.error as ApiError} />;
  if (!data) return <p role="status">Loading your statement…</p>;
  return <><PageHeading>My departure statement</PageHeading><p>Your current balance in {area.name}: {formatMoney(data.balance)}.</p>
    <p>Your statement includes changes to your spending share, dependents assigned to you at the time, and your obligations. Save a copy before your household access ends.</p>
    <Button pending={exporting} onClick={() => { void download(); }}>Download my full statement</Button>{message && <p role="alert">{message}</p>}
    <h2>My entries</h2>{!data.items.length ? <p>No personal allocations or obligations here yet.</p> : <ul>{data.items.map(r =>
      <li key={r.id}>{formatDate(r.date)} · {r.kind.toLowerCase().replace(/_/g, ' ')} · Revision {r.revision}. Share change {formatMoney(r.shareChange)}. Balance change {formatMoney(r.balanceChange)}.</li>)}</ul>}
    {nextCursor && <Button onClick={() => setCursor(nextCursor)}>Older entries</Button>}{cursor && <Button onClick={() => setCursor(undefined)}>Latest entries</Button>}
    <h2>Leave household</h2>{data.blockers.length > 0 ? <ul>{data.blockers.map(b => <li key={b.code}>{blockers[b.code] ?? b.code}</li>)}</ul>
      : area.status === 'ACTIVE' && leaveVersion === undefined && <Button onClick={() => setLeaveVersion(data.membershipVersion)}>Review departure</Button>}
    {leaveVersion !== undefined && <HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/departure`} version={leaveVersion} label="Leave household"
      body={d => ({ reason: String(d.get('reason') || '') || null })} onCancel={() => setLeaveVersion(undefined)} onReload={() => { setLeaveVersion(undefined); void statement.refetch(); }}
      onSaved={() => { dispatch(workspaceChanged(null)); navigate('/areas', { replace: true }); }}>
      <TextField name="reason" label="Shared reason (optional)" maxLength={500} /><label><input type="checkbox" required /> I reviewed my statement and understand that I will lose access immediately.</label>
    </HouseholdForm>}
    {area.role === 'OWNER' && area.status === 'ACTIVE' && <RemoveMember scope={scope} />}
  </>;
}
function RemoveMember({ scope }: { scope: Scope }) {
  const members = useMembersQuery(scope); const [target, setTarget] = useState<Adult>();
  const [reauth, result] = useIdentityActionMutation(); const [confirmed, setConfirmed] = useState(false);
  const close = () => { setTarget(undefined); void members.refetch(); };
  if (members.error) return <ErrorNotice error={members.error as ApiError} />;
  return <section><h2>Remove a member</h2><p>Give the member an opportunity to download their statement. They must have a zero balance, resolved settlements and no dependents assigned to them.</p>
    {!target ? <ul>{members.currentData?.adults.filter(a => a.role !== 'OWNER').map(m => <li key={m.userId}><Button onClick={() => setTarget(m)}>Review removal of {m.displayName}</Button></li>)}</ul> : <>
      <form onSubmit={e => {
        e.preventDefault(); const field = e.currentTarget.elements.namedItem('password') as HTMLInputElement;
        const password = field.value; field.value = '';
        void reauth({ action: 'reauthentication', body: { password } }).unwrap().then(() => setConfirmed(true)).catch(() => setConfirmed(false));
      }}><TextField label="Confirm your password" name="password" type="password" autoComplete="current-password" required />
        <Button type="submit" pending={result.isLoading}>Verify password</Button></form>
      {result.error && <ErrorNotice error={result.error as ApiError} />}{confirmed && <p role="status">Password verified.</p>}
      <HouseholdForm scope={scope} path={`/workspaces/${scope.workspaceId}/members/${target.userId}/removal`} version={target.version}
        label={`Remove ${target.displayName}`} body={d => ({ reason: String(d.get('reason')) })} onCancel={close} onReload={close} onSaved={close}>
        <TextField label="Shared removal reason" name="reason" required maxLength={500} /><label><input type="checkbox" required /> End this member's household access now.</label>
      </HouseholdForm></>}
  </section>;
}
