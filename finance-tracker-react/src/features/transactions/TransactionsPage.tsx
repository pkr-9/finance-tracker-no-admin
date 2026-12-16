import { ClientSelect } from '../freelance/FreelanceArea';
import { ExportButton } from '../exports/ExportButton';
import { transactionBody } from './formBody';
import { transactionFilters } from '../reports/filters';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useMembersQuery } from '../workspaces/workspaceApi';
import { FinanceArea } from '../accounts/FinanceArea';
import { FinanceForm } from '../accounts/FinanceForm';
import { useAccountsQuery, useCategoriesQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useTransactionsQuery } from './transactionApi';
import type { Transaction } from './transactionApi';
import { TransactionFields } from './TransactionFields';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { formatDate } from '../../shared/dates';
export function Component() { return <FinanceArea>{(scope, area) => <Transactions scope={scope} area={area} />}</FinanceArea>; }
function Transactions({ scope, area }: { scope: Scope; area: Workspace }) {
  const [params, setParams] = useSearchParams(); const filters = transactionFilters(params); const setFilters = (next: Record<string, string>) => setParams(next); const navigate = useNavigate();
  const list = useTransactionsQuery({ ...scope, filters }); const accounts = useAccountsQuery({ ...scope, includeArchived: true }); const categories = useCategoriesQuery({ ...scope, includeArchived: true });
  const members = useMembersQuery(scope, { skip: area.kind !== 'HOUSEHOLD' });
  return <><PageHeading>Transactions</PageHeading><p>{area.name} · INR. Dates follow {area.timezone}. Voided entries remain visible in history.</p>
    <form key={params.toString()} className="area-form" onSubmit={e => { e.preventDefault(); setFilters(Object.fromEntries([...new FormData(e.currentTarget)].map(([k, v]) => [k, String(v)]).filter(([, v]) => v))); }}>
      <TextField label="From date" name="from" type="date" defaultValue={filters.from ?? ''} /><TextField label="To date" name="to" type="date" defaultValue={filters.to ?? ''} /><TextField label="Search titles" name="q" defaultValue={filters.q ?? ''} maxLength={100} />
      <label>Filter account<select key={accounts.currentData ? 'loaded-accounts' : 'loading-accounts'} name="accountId" defaultValue={filters.accountId ?? ''}><option value="">All accounts</option>{accounts.currentData?.map(a => <option key={a.id} value={a.id}>{a.name}</option>)}</select></label>
      <label>Filter category<select key={categories.currentData ? 'loaded-categories' : 'loading-categories'} name="categoryId" defaultValue={filters.categoryId ?? ''}><option value="">All categories</option>{categories.currentData?.map(c => <option key={c.id} value={c.id}>{c.name} ({c.applicableTo.toLowerCase()})</option>)}</select></label>
      {area.kind === 'HOUSEHOLD' && <label>Filter participant<select name="participantId" defaultValue={filters.participantId ?? ''}><option value="">All participants</option>{!members.error && members.currentData?.adults.map(a => <option key={a.participantId} value={a.participantId}>{a.displayName}</option>)}{!members.error && members.currentData?.dependents.map(d => <option key={d.id} value={d.id}>{d.displayName}</option>)}{filters.participantId && !members.currentData?.adults.some(a => a.participantId === filters.participantId) && !members.currentData?.dependents.some(d => d.id === filters.participantId) && <option value={filters.participantId}>Selected historical participant</option>}</select></label>}
      {area.kind === 'FREELANCE' && <ClientSelect scope={scope} name="clientId" optional initialId={filters.clientId}/>}
      <label>Filter type<select name="type" defaultValue={filters.type ?? ''}><option value="">All types</option>{['INCOME', 'EXPENSE', 'REFUND', 'TRANSFER', 'TRANSFER_LEG', 'OPENING', 'ADJUSTMENT', 'HOUSEHOLD_EXPENSE', 'HOUSEHOLD_REFUND', 'CONTRIBUTION', 'ALLOWANCE_TRANSFER', 'FUNDING_IN', 'FUNDING_OUT', ...(area.kind === 'FREELANCE' ? ['RECEIPT', 'WITHHOLDING_ONLY'] : [])].map(t => <option key={t}>{t}</option>)}</select></label>
      <label>Source<select name="source" defaultValue={filters.source ?? ''}><option value="">All sources</option>{['MANUAL', 'CSV', 'RECURRING', 'MIGRATED'].map(t => <option key={t}>{t}</option>)}</select></label>{filters.reportMeasure && <input type="hidden" name="reportMeasure" value={filters.reportMeasure} />}<Button type="submit">Apply filters</Button>
    </form><p>Leave dates blank for this month, or choose a range up to 366 days.</p>
    {filters.reportMeasure && <p>Report contributions: {filters.reportMeasure.toLowerCase().replace(/_/g, ' ')}. Signed contributions explain the selected report total. <Button onClick={() => { const next = { ...filters }; delete next.reportMeasure; delete next.cursor; setFilters(next); }}>Clear report measure</Button></p>}
    {list.error && <ErrorNotice error={list.error as ApiError} retry={() => { void list.refetch(); }} />}{!list.currentData && !list.error && <p role="status">Loading transactions…</p>}
    {!list.error && list.currentData && <><p>{formatDate(list.currentData.from)} – {formatDate(list.currentData.to)}</p>{list.currentData.items.length === 0 && <p>No transactions match these filters.</p>}
      <ExportButton key={params.toString()} scope={scope} filters={{ ...Object.fromEntries(Object.entries(filters).filter(([key]) => !['limit', 'cursor'].includes(key))), from: list.currentData.from, to: list.currentData.to }} />
      <ul className="area-cards">{list.currentData.items.map(t => <li key={t.id}><Link to={`/w/${scope.workspaceId}/transactions/${t.id}`}>{t.title}</Link><p>{formatDate(t.date)} · {t.type} · {formatMoney(t.amount)} · {t.status}</p>{t.reportContribution != null && <p>Report contribution: {formatMoney(t.reportContribution)}</p>}</li>)}</ul>
      {list.currentData.nextCursor && <Button onClick={() => setFilters({ ...filters, cursor: list.currentData!.nextCursor })}>Next page</Button>}{filters.cursor && <Button onClick={() => { const next = { ...filters }; delete next.cursor; setFilters(next); }}>First page</Button>}</>}
    {area.role === 'OWNER' && area.status === 'ACTIVE' && <section className="account-section"><h2>Add a transaction</h2>{area.kind === 'HOUSEHOLD' && <p>Joint income is available here. Use Household for shared purchases, contributions and allowances.</p>}<FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/transactions`} label="Save transaction" body={transactionBody} onSuccess={d => navigate(`/w/${scope.workspaceId}/transactions/${(d as Transaction).id}`)}><TransactionFields scope={scope} area={area} /></FinanceForm></section>}</>;
}
