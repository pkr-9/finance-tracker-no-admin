import { SharedExpenseFields } from '../household/SharedExpenseFields';
import { sharedFields } from '../household/householdValues';
import { useState } from 'react';
import type { Scope } from '../accounts/ledgerApi';
import { useCategoriesQuery } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { AccountSelect } from '../transactions/TransactionFields';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { workspaceToday } from '../../shared/dates';
import { RecurringForm } from './RecurringForm';
import { recurringFields } from './recurringValues';
import type { Rule } from './recurringApi';
export function RuleEditor({ scope, area, initial, onSaved, onCancel, onReload }: { scope: Scope; area: Workspace; initial?: Rule; onSaved: () => void; onCancel?: () => void; onReload?: () => void }) {
  const [frequency, setFrequency] = useState(initial?.frequency ?? 'MONTHLY'); const basic = initial?.templateKind === 'BASIC' ? initial.template : undefined; const [type, setType] = useState(basic?.type ?? (area.kind === 'HOUSEHOLD' ? 'INCOME' : 'EXPENSE')); const [kind, setKind] = useState(initial?.templateKind ?? 'BASIC');
  const categories = useCategoriesQuery({ ...scope, includeArchived: true });
  return <RecurringForm scope={scope} path={`/workspaces/${scope.workspaceId}/recurring-rules${initial ? `/${initial.id}` : ''}`} label={initial ? 'Save future schedule' : 'Create recurring plan'} patch={Boolean(initial)} version={initial?.version} body={data => {
    const plan = recurringFields(data, kind === 'HOUSEHOLD');
    if (kind === 'BASIC') return plan;
    const shared = sharedFields(data, true);
    return { ...plan, templateKind: 'HOUSEHOLD', template: { amount: shared.amount, title: shared.title, notes: shared.notes, categoryId: shared.categoryId, payers: shared.payers, split: shared.split } };
  }} onSaved={onSaved} onCancel={onCancel} onReload={onReload}>
    {initial && <p>Changes apply after today in both the old and new timezones. Past dates and posted or skipped outcomes keep their original details.</p>}
    <TextField label="Plan name" name="name" required maxLength={100} defaultValue={initial?.name} />
    {area.kind === 'HOUSEHOLD' && <label>Plan template<select value={kind} onChange={e => setKind(e.target.value as typeof kind)}><option value="BASIC">Joint income</option><option value="HOUSEHOLD">Shared expense</option></select></label>}
    {kind === 'HOUSEHOLD' ? <><SharedExpenseFields scope={scope} area={area} planning initial={initial?.templateKind === 'HOUSEHOLD' ? { ...initial.template, date: '' } : undefined} /><label><input type="checkbox" required /> Household members may view this planned title, notes, payers and shares.</label></> : <><label>Planned transaction<select name="type" value={type} onChange={e => setType(e.target.value as typeof type)}><option value="INCOME">Income</option>{area.kind !== 'HOUSEHOLD' && <option value="EXPENSE">Expense</option>}</select></label>
    <AccountSelect scope={scope} name="accountId" label="Planned account" value={basic?.accountId} />
    {categories.error && <ErrorNotice error={categories.error as ApiError} />}<label>Planned category<select key={type} name="categoryId" required defaultValue={basic?.type === type ? basic.categoryId : ''}><option value="" disabled>Choose a category</option>{!categories.error && categories.currentData?.filter(c => c.applicableTo === type && !c.archived).map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label>
    <TextField label="Expected amount (INR)" name="amount" required inputMode="decimal" defaultValue={initial?.template.amount} />
    <TextField label="Transaction title" name="title" required maxLength={200} defaultValue={initial?.template.title} /><TextField label="Notes" name="notes" maxLength={2000} defaultValue={initial?.template.notes ?? ''} /></>}
    <label>Repeat<select name="frequency" value={frequency} onChange={e => setFrequency(e.target.value as typeof frequency)}><option value="DAILY">Daily</option><option value="WEEKLY">Weekly</option><option value="MONTHLY">Monthly</option><option value="YEARLY">Yearly</option></select></label>
    <TextField label="Repeat every" name="interval" type="number" min={1} max={12} step={1} required defaultValue={initial?.interval ?? 1} hint="Number of days, weeks, months or years, matching your repeat choice." />
    <TextField label="Start date" name="startDate" type="date" required min="0001-01-01" max="9999-12-31" defaultValue={initial?.startDate ?? workspaceToday(area.timezone)} />
    <TextField label="End date (optional)" name="endDate" type="date" min="0001-01-01" max="9999-12-31" defaultValue={initial?.endDate ?? ''} />
    {frequency === 'MONTHLY' && <TextField label="Day of month (optional)" name="dayOfMonth" type="number" min={1} max={31} step={1} defaultValue={initial?.dayOfMonth ?? ''} hint="Defaults to the start day. Shorter months use their last day; longer months return to your chosen day." />}
    <TextField label="Schedule timezone" name="timezone" required maxLength={64} defaultValue={initial?.timezone ?? area.timezone} hint="For example, Asia/Kolkata. Dates become overdue after midnight in this timezone." />
    <p>Planning does not move money. Up to 100 plans per area, including stopped plans. A new plan can start up to 366 days ago. Dates are prepared up to 90 days ahead; older backlogs finish in the background. A yearly plan starting on 29 February uses 28 February in other years.</p>
    {kind === 'HOUSEHOLD' && <p>Plans never debit private accounts. Review actual payers and shares when recording each occurrence.</p>}
  </RecurringForm>;
}
