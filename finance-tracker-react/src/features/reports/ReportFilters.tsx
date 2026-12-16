import { useSearchParams } from 'react-router-dom';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import type { Account } from '../accounts/ledgerApi';
export function ReportFilters({ accounts, trend = false }: { accounts?: Account[]; trend?: boolean }) {
  const [params, setParams] = useSearchParams();
  return <form key={params.toString()} className="area-form" onSubmit={e => { e.preventDefault(); const values = new URLSearchParams(); new FormData(e.currentTarget).forEach((v, k) => { if (v) values.set(k, String(v)); }); setParams(values); }}>
    <TextField label="From date" name="from" type="date" defaultValue={params.get('from') ?? ''} /><TextField label="To date" name="to" type="date" defaultValue={params.get('to') ?? ''} />
    {accounts && <label>Report account<select key={accounts.length ? 'loaded-accounts' : 'loading-accounts'} name="accountId" defaultValue={params.get('accountId') ?? ''}><option value="">Whole area</option>{accounts.map(a => <option key={a.id} value={a.id}>{a.name}{a.archived ? ' (archived)' : ''}</option>)}</select></label>}
    {trend && <label>Trend interval<select name="bucket" defaultValue={params.get('bucket') ?? 'MONTH'}><option value="MONTH">Monthly</option><option value="DAY">Daily</option></select></label>}
    <Button type="submit">Apply report filters</Button><Button type="button" onClick={() => setParams({})}>Reset filters</Button><p>Choose up to 366 days. Blank dates use the current month.</p>
  </form>;
}
