import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { useCategoriesQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useBudgetsQuery, useBudgetWriteMutation } from './budgetApi';
import type { Budget } from './budgetApi';
import { budgetMonth, monthRange, progressBar } from './budgetValues';
import { BudgetEditor } from './BudgetEditor';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { workspaceToday } from '../../shared/dates';
export function Component() { return <FinanceArea>{(scope, area) => <Budgets scope={scope} area={area} />}</FinanceArea>; }
function Budgets({ scope, area }: { scope: Scope; area: Workspace }) {
  const [params, setParams] = useSearchParams(); const month = params.get('month') || workspaceToday(area.timezone).slice(0, 7); let valid = true; try { budgetMonth(month); } catch { valid = false; }
  const list = useBudgetsQuery({ ...scope, month }, { skip: !valid }); const categories = useCategoriesQuery({ ...scope, includeArchived: true }); const owner = area.role === 'OWNER' && area.status === 'ACTIVE';
  const available = categories.currentData?.filter(c => c.applicableTo === 'EXPENSE' && !c.archived && !list.currentData?.some(b => b.categoryId === c.id)) ?? [];
  return <><PageHeading>Monthly budgets</PageHeading><p>{area.name} · INR · {area.timezone}. Spending includes existing purchases and refunds in the selected month. Transfers and opening balances do not use your budget.</p>
    <form key={month} className="area-form" onSubmit={e => { e.preventDefault(); const next = String(new FormData(e.currentTarget).get('month')); try { setParams({ month: budgetMonth(next) }); } catch { /* Native month input retains its validation state. */ } }}><TextField label="Budget month" name="month" type="month" required min="0001-01" max="9999-12" defaultValue={valid ? month : ''} /><Button type="submit">View month</Button></form>
    {!valid && <p role="alert">Choose a valid month using YYYY-MM.</p>}{list.error && <ErrorNotice error={list.error as ApiError} retry={() => { void list.refetch(); }} />}{valid && !list.currentData && !list.error && <p role="status">Loading budgets…</p>}
    {valid && !list.error && list.currentData && <><p>Budget period: {month}. Refunds can make spending negative and increase the amount remaining.</p>{list.currentData.length === 0 && <p>No budgets for this month yet.</p>}
      {list.currentData.map(b => <BudgetCard key={b.id} scope={scope} budget={b} owner={owner} reload={async () => (await list.refetch()).data?.find(v => v.id === b.id)} />)}
      {owner && <section className="account-section" key={month}><h2>Create a monthly budget</h2>{categories.error && <ErrorNotice error={categories.error as ApiError} retry={() => { void categories.refetch(); }} />}{!categories.currentData && !categories.error && <p role="status">Loading categories…</p>}{categories.currentData && (available.length ? <BudgetEditor scope={scope} month={month} categories={available} onSaved={() => {}} /> : <p>Every active expense category already has a budget. <Link to={`/w/${scope.workspaceId}/categories`}>Manage categories</Link> to add another.</p>)}</section>}
      <Button onClick={() => { void list.refetch(); }}>Reload saved budgets</Button></>}
    {area.kind === 'HOUSEHOLD' && <p>Household budgets apply to shared consumption. Shared expense allocation will be available in a later release.</p>}
  </>;
}
function BudgetCard({ scope, budget, owner, reload }: { scope: Scope; budget: Budget; owner: boolean; reload: () => Promise<Budget | undefined> }) {
  const [editing, setEditing] = useState<Budget>(); const [deleting, setDeleting] = useState<Budget>(); const [remove, result] = useBudgetWriteMutation();
  const period = monthRange(budget.month); const query = new URLSearchParams({ ...period, categoryId: budget.categoryId, reportMeasure: 'CONSUMPTION' }); const state = { BELOW: 'Below budget', REACHED: 'Limit reached', EXCEEDED: 'Limit exceeded' }[budget.state];
  return <article className="budget-card"><h2>{budget.categoryName}{budget.categoryArchived ? ' (archived)' : ''}</h2><p><strong>{state}</strong>{budget.percentUsed != null && ` · ${budget.percentUsed}% used`}</p>
    {budget.percentUsed != null ? <progress aria-label={`${budget.categoryName} budget used`} max={100} value={progressBar(budget.percentUsed)} /> : <p>A zero limit has no percentage. Any positive spending exceeds it.</p>}
    <dl className="report-metrics"><div><dt>Monthly limit</dt><dd>{formatMoney(budget.limit)}</dd></div><div><dt>Spent after refunds</dt><dd><Link to={`/w/${scope.workspaceId}/transactions?${query}`} aria-label={`${budget.categoryName} spending: ${formatMoney(budget.spent)}. View transactions`}>{formatMoney(budget.spent)}</Link></dd></div><div><dt>Remaining</dt><dd>{formatMoney(budget.remaining)}</dd></div></dl>
    <p>Threshold: {budget.alertThresholdPercent}% · Alerts {budget.alertsEnabled ? 'enabled' : 'disabled'}.</p>
    {owner && !editing && !deleting && <div className="budget-actions"><Button onClick={() => setEditing(budget)}>Edit {budget.categoryName} budget</Button><Button onClick={() => { result.reset(); setDeleting(budget); }}>Remove {budget.categoryName} budget</Button></div>}
    {owner && editing && <section><h3>Edit budget for {editing.month}</h3><BudgetEditor key={`${editing.id}:${editing.version}`} scope={scope} month={editing.month} categories={[]} initial={editing} onSaved={() => setEditing(undefined)} onCancel={() => setEditing(undefined)} onReload={() => { void reload().then(setEditing); }} /></section>}
    {owner && deleting && <section className="notice"><h3>Remove this budget?</h3><p>Only the limit is removed. Recorded transactions and their history remain.</p>{result.error && <ErrorNotice error={result.error as ApiError} />}{(result.error as ApiError | undefined)?.saveStatus === 'unknown' && <p>The result is unconfirmed. Reload saved budgets to check whether it was removed.</p>}<div className="budget-actions"><Button pending={result.isLoading} onClick={() => { void remove({ ...scope, method: 'DELETE', id: deleting.id, version: deleting.version }).unwrap().then(() => setDeleting(undefined)).catch(() => {}); }}>Confirm removal</Button><Button disabled={result.isLoading} onClick={() => setDeleting(undefined)}>Keep budget</Button><Button disabled={result.isLoading} onClick={() => { void reload().then(() => setDeleting(undefined)); }}>Reload saved budget</Button></div></section>}
  </article>;
}
