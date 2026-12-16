import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useRecurringRuleQuery } from './recurringApi';
import type { Rule } from './recurringApi';
import { RuleEditor } from './RuleEditor';
import { RecurringForm } from './RecurringForm';
import { Occurrences } from './Occurrences';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
export function Component() { return <FinanceArea>{(scope, area) => <RuleDetails scope={scope} area={area} />}</FinanceArea>; }
function RuleDetails({ scope, area }: { scope: Scope; area: Workspace }) {
  const { id = '' } = useParams(); const query = useRecurringRuleQuery({ ...scope, id }, { skip: !isUuid(id) });
  if (!isUuid(id)) return <p role="alert">This plan address is invalid.</p>;
  if (query.error) return <ErrorNotice error={query.error as ApiError} retry={() => { void query.refetch(); }} />;
  if (!query.currentData) return <p role="status">Loading recurring plan…</p>;
  return <><Link to={`/w/${scope.workspaceId}/recurring`}>All recurring plans</Link><RuleControls key={id} scope={scope} area={area} rule={query.currentData} reload={() => { void query.refetch(); }} /><Occurrences key={id} scope={scope} area={area} ruleId={id} /></>;
}
function RuleControls({ scope, area, rule: r, reload }: { scope: Scope; area: Workspace; rule: Rule; reload: () => void }) {
  const [editing, setEditing] = useState<Rule>(); const [transition, setTransition] = useState<{ state: string; version: number }>(); const state = transition?.state; const setState = (value?: string) => setTransition(value ? { state: value, version: r.version } : undefined); const close = () => { setEditing(undefined); setState(undefined); reload(); };
  return <><PageHeading>{r.name}</PageHeading><p>{r.state} · {r.templateKind === 'HOUSEHOLD' ? 'Shared expense' : r.template.type} · {formatMoney(r.template.amount)} · {r.timezone}</p><p>Repeats {r.frequency.toLowerCase()}, every {r.interval} interval. Start: {r.startDate}. End: {r.endDate ?? 'No end date'}. Next expected: {r.nextDate ?? 'None'}.</p>
    <p>Prepared through {r.generatedThrough ?? 'pending'}. {r.generationPending && 'More dates are being prepared in the background.'}</p>
    {area.role === 'OWNER' && area.status === 'ACTIVE' && r.state !== 'STOPPED' && <>{!editing && !state && <div className="budget-actions"><Button onClick={() => setEditing(r)}>Edit future schedule</Button><Button onClick={() => setState(r.state === 'ACTIVE' ? 'PAUSED' : 'ACTIVE')}>{r.state === 'ACTIVE' ? 'Pause plan' : 'Resume plan'}</Button><Button onClick={() => setState('STOPPED')}>Stop plan</Button></div>}
      {editing && <RuleEditor scope={scope} area={area} initial={editing} onSaved={close} onCancel={() => setEditing(undefined)} onReload={close} />}
      {state && <RecurringForm scope={scope} path={`/workspaces/${scope.workspaceId}/recurring-rules/${r.id}/state`} version={transition!.version} label={state === 'STOPPED' ? 'Confirm stop' : state === 'PAUSED' ? 'Confirm pause' : 'Confirm resume'} body={data => ({ state, ...(state === 'ACTIVE' ? { missedDatesPolicy: String(data.get('missedDatesPolicy')) } : {}) })} onSaved={close} onCancel={() => setState(undefined)} onReload={close}>
        {state === 'ACTIVE' ? <><p>Choose what to do with unresolved dates strictly between the day you paused and today. Today remains expected; resolved outcomes are kept.</p><label>Missed dates<select name="missedDatesPolicy" required defaultValue=""><option value="" disabled>Choose how to handle missed dates</option><option value="KEEP_EXPECTED">Keep expected for review</option><option value="SKIP">Mark skipped</option></select></label></> : state === 'STOPPED' ? <p>Stopping is permanent. Unresolved dates after today are removed from the plan; past dates and posted or skipped history stay. Recorded payments are unchanged.</p> : <p>Pausing stops new dates, reminders and payment posting for this plan. Existing dates remain visible. You will choose how to handle missed dates when resuming.</p>}
      </RecurringForm>}
    </>}{r.state === 'STOPPED' && <p>This plan is stopped permanently. Past unresolved dates can still be reviewed. Resetting a retained outcome reopens only that date.</p>}
  </>;
}
