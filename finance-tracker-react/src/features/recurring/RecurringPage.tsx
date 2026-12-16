import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useRecurringRulesQuery } from './recurringApi';
import { RuleEditor } from './RuleEditor';
import { Occurrences } from './Occurrences';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
export function Component() { return <FinanceArea>{(scope, area) => <Recurring scope={scope} area={area} />}</FinanceArea>; }
function Recurring({ scope, area }: { scope: Scope; area: Workspace }) {
  const [cursor, setCursor] = useState<string>(); const [state, setState] = useState(''); const [adding, setAdding] = useState(false);
  const query = useRecurringRulesQuery({ ...scope, cursor, state: state || undefined });
  return <><PageHeading>Recurring plans</PageHeading><p>{area.name} · Plan regular income and bills, then record what actually happened. No payment is posted automatically. Reminder delivery will be available in a later release.</p>
    <label>Plan status<select value={state} onChange={e => { setState(e.target.value); setCursor(undefined); }}><option value="">All plans</option><option value="ACTIVE">Active</option><option value="PAUSED">Paused</option><option value="STOPPED">Stopped</option></select></label>
    {query.error && <ErrorNotice error={query.error as ApiError} retry={() => { void query.refetch(); }} />}{!query.error && !query.currentData && <p role="status">Loading recurring plans…</p>}
    {!query.error && query.currentData && <>{!query.currentData.items.length && <p>No plans match this status.</p>}<ul className="area-cards">{query.currentData.items.map(r => <li key={r.id}><Link to={`/w/${scope.workspaceId}/recurring/${r.id}`}>{r.name}</Link><p>{r.state} · {formatMoney(r.template.amount)} · Every {r.interval} {r.frequency.toLowerCase()} interval · {r.timezone}</p><p>Next expected date: {r.nextDate ?? 'None'}{r.generationPending && ' · More dates are being prepared'}</p></li>)}</ul>
      {query.currentData.nextCursor && <Button onClick={() => setCursor(query.currentData!.nextCursor!)}>Next plans</Button>}{cursor && <Button onClick={() => setCursor(undefined)}>First plans</Button>}</>}
    {area.role === 'OWNER' && area.status === 'ACTIVE' && <section className="account-section"><h2>Create a recurring plan</h2>{adding ? <RuleEditor scope={scope} area={area} onSaved={() => setAdding(false)} onCancel={() => setAdding(false)} /> : <Button onClick={() => setAdding(true)}>Add recurring plan</Button>}</section>}
    <Occurrences scope={scope} area={area} />
  </>;
}
