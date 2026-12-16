import { useState } from 'react';
import { useTransactionsQuery } from '../transactions/transactionApi';
import type { Scope } from '../accounts/ledgerApi';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { Pages } from './FreelanceArea';

export function RecordedCostSelect({scope,today,name='event',onChange}:{scope:Scope;today:string;name?:string;onChange?:(id:string)=>void}){
  const [from,setFrom]=useState(today.slice(0,7)+'-01'),[to,setTo]=useState(today);
  const [cursor,setCursor]=useState<string>(),[id,setId]=useState('');
  const query=useTransactionsQuery({...scope,filters:{from,to,type:'EXPENSE',limit:'25',...(cursor?{cursor}:{})}});
  const reset=()=>{setId('');onChange?.('');};
  return <><TextField label="Costs from" type="date" value={from} onChange={e=>{setFrom(e.target.value);setCursor(undefined);reset();}}/>
    <TextField label="Costs through" type="date" value={to} onChange={e=>{setTo(e.target.value);setCursor(undefined);reset();}}/>
    {query.error && <ErrorNotice error={query.error as ApiError}/>}
    <label>Recorded cost<select name={name} value={id} required onChange={e=>{setId(e.target.value);onChange?.(e.target.value);}}>
      <option value="">Choose a paid expense</option>{query.currentData?.items.filter(t=>t.status==='POSTED').map(t=><option key={t.id} value={t.id}>{t.date} · {t.title} · {formatMoney(t.amount)}</option>)}
    </select></label><Pages cursor={cursor} next={query.currentData?.nextCursor} set={c=>{setCursor(c);reset();}}/></>;
}
