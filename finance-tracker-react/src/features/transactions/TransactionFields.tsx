import { useState } from 'react';
import { useAccountsQuery, useCategoriesQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import type { Transaction } from './transactionApi';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { workspaceToday } from '../../shared/dates';
export function AccountSelect({ scope, name, label, value }: { scope: Scope; name: string; label: string; value?: string }) {
  const accounts = useAccountsQuery({ ...scope, includeArchived: true });
  return <>{accounts.error && <ErrorNotice error={accounts.error as ApiError} />}<label>{label}<select name={name} defaultValue={value ?? ''} required><option value="" disabled>Choose an account</option>{accounts.currentData?.filter(a => !a.archived || a.id === value).map(a => <option key={a.id} value={a.id}>{a.name}{a.archived ? ' (archived)' : ''}</option>)}</select></label></>;
}
export function CommonFields({ area, transaction, reason = false }: { area: Workspace; transaction?: Transaction; reason?: boolean }) {
  return <><TextField label="Amount (INR)" name="amount" required inputMode="decimal" defaultValue={transaction?.amount} /><TextField label="Date" name="date" type="date" required defaultValue={transaction?.date ?? workspaceToday(area.timezone)} max={workspaceToday(area.timezone)} min="0001-01-01" /><TextField label="Notes" name="notes" maxLength={2000} defaultValue={transaction?.notes ?? ''} />{reason && <ReasonField />}</>;
}
export function ReasonField() { return <TextField label="Reason" name="reason" required maxLength={500} />; }
export function TransactionFields({ scope, area, transaction }: { scope: Scope; area: Workspace; transaction?: Transaction }) {
  const [type, setType] = useState(transaction?.type ?? 'INCOME'); const categories = useCategoriesQuery({ ...scope, includeArchived: true });
  const category = transaction?.reportEffects.find(e => !e.reversal)?.categoryId;
  return <><label>Transaction type<select name="type" value={type} onChange={e => setType(e.target.value)}><option value="INCOME">Income</option>{area.kind !== 'HOUSEHOLD' && <option value="EXPENSE">Expense</option>}</select></label>
    <AccountSelect scope={scope} name="accountId" label="Account" value={transaction?.postings.find(p => !p.reversal)?.accountId} />
    {categories.error && <ErrorNotice error={categories.error as ApiError} />}<label>Category<select key={type} name="categoryId" defaultValue={transaction?.type === type ? category : ''} required><option value="" disabled>Choose a category</option>{categories.currentData?.filter(c => c.applicableTo === type && (!c.archived || c.id === category)).map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label>
    <TextField label="Title" name="title" required maxLength={200} defaultValue={transaction?.title} /><CommonFields area={area} transaction={transaction} reason={Boolean(transaction)} /></>;
}
