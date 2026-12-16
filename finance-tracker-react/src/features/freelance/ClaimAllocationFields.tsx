import { useState } from 'react';
import { useClaimsQuery } from './businessApi';
import { Pages } from './FreelanceArea';
import type { Scope } from '../accounts/ledgerApi';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';

export function ClaimAllocationFields({scope,claimId,cash,update,remove}:{scope:Scope;claimId:string;cash:string;update:(id:string,cash:string)=>void;remove:()=>void}){
  const [cursor,setCursor]=useState<string>();
  const query=useClaimsQuery({...scope,cursor});
  return <fieldset><legend>Client cost recovery</legend>
    {query.error && <ErrorNotice error={query.error as ApiError}/>}
    <label>Reimbursement claim<select value={claimId} required onChange={e=>update(e.target.value,cash)}><option value="">Choose a claim</option>
      {claimId && !query.currentData?.items.some(c=>c.id===claimId) && <option value={claimId}>Previously selected claim</option>}
      {query.currentData?.items.filter(c=>!c.waived||c.id===claimId).map(c=><option key={c.id} value={c.id}>{c.clientName} · {c.title} · Outstanding {formatMoney(c.outstanding)}</option>)}
    </select></label><Pages cursor={cursor} next={query.currentData?.nextCursor} set={setCursor}/>
    <TextField label="Recovery allocated (INR)" value={cash} required inputMode="decimal" onChange={e=>update(claimId,e.target.value)}/>
    <Button type="button" onClick={remove}>Remove recovery</Button>
  </fieldset>;
}
