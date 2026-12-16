import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FreelanceArea,ClientSelect,Pages } from './FreelanceArea';
import { BusinessHistory } from './BusinessHistory';
import { input } from './formInput';
import { RecordedCostSelect } from './RecordedCostSelect';
import { useClaimsQuery } from './businessApi';
import type { Claim } from './businessApi';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { moneyInput,formatMoney } from '../../shared/money';
import { workspaceToday } from '../../shared/dates';
export function Component(){return <FreelanceArea>{(scope,area)=><Claims scope={scope} area={area}/>}</FreelanceArea>;}
function Claims({scope,area}:{scope:Scope;area:Workspace}){
  const [cursor,setCursor]=useState<string>(),[status,setStatus]=useState(''),[client,setClient]=useState('');
  const [draft,setDraft]=useState<Claim|'new'>(),[pending,setPending]=useState(false);
  const query=useClaimsQuery({...scope,cursor,status:status||undefined,clientId:client||undefined});
  const edit=draft && draft!=='new'?draft:undefined,home='/w/'+scope.workspaceId;
  const close=()=>{setDraft(undefined);void query.refetch();};
  return <><PageHeading>Reimbursable client costs</PageHeading><p>Track what a client owes for expenses you already paid. Recovery is allocated from a receipt.</p>
    {draft?<><h2>{edit?'Update claim':'Add claim'}</h2><FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/reimbursement-claims`+(edit?'/'+edit.id:'')}
      label="Save claim" patch={!!edit} version={edit?.version} onSuccess={close} onReload={close} onPendingChange={setPending}
      body={d=>edit?{expectedAmount:moneyInput(input(d,'amount'),{allowZero:true}),notes:input(d,'notes'),waived:d.has('waived'),reason:input(d,'reason')}:
        {clientId:input(d,'client'),costEventId:input(d,'event'),expectedAmount:moneyInput(input(d,'amount')),notes:input(d,'notes')||null}}>
      {!edit && <><ClientSelect scope={scope} name="client"/><RecordedCostSelect scope={scope} today={workspaceToday(area.timezone)}/></>}
      <TextField label="Expected reimbursement (INR)" name="amount" inputMode="decimal" required defaultValue={edit?.expectedAmount}/>
      <TextField label="Notes" name="notes" maxLength={2000} defaultValue={edit?.notes??''}/>
      {edit && <><label><input type="checkbox" name="waived" defaultChecked={edit.waived}/> Waive the remaining claim</label><TextField label="Reason" name="reason" required maxLength={500}/></>}
    </FinanceForm>{edit && <BusinessHistory scope={scope} id={edit.id}/>}<Button onClick={close} disabled={pending}>Cancel</Button></>:<>
      {area.status==='ACTIVE' && <Button onClick={()=>setDraft('new')}>Add claim</Button>}
      <ClientSelect scope={scope} name="clientFilter" optional onChange={v=>{setClient(v);setCursor(undefined);}}/>
      <label>Claim status<select value={status} onChange={e=>{setStatus(e.target.value);setCursor(undefined);}}><option value="">All statuses</option>
        {['OPEN','PART_RECOVERED','RECOVERED','WAIVED'].map(s=><option key={s}>{s}</option>)}</select></label>
      {query.error?<ErrorNotice error={query.error as ApiError}/>:!query.currentData?<p role="status">Loading claims…</p>:<>
        {!query.currentData.items.length && <p>No claims match these filters.</p>}
        <ul className="area-cards">{query.currentData.items.map(c=><li key={c.id}><h2>{c.clientName} · {c.title}</h2>
          <p>{c.status.replace(/_/g,' ')} · Expected {formatMoney(c.expectedAmount)} · Recovered {formatMoney(c.recovered)} · Outstanding {formatMoney(c.outstanding)}</p>
          {c.notes && <p>{c.notes}</p>}<Link to={home+'/transactions/'+c.costEventId}>Original cost</Link>
          {area.status==='ACTIVE' && <><Button onClick={()=>setDraft(c)}>Update claim for {c.clientName}</Button>
            {!c.waived && c.outstanding!=='0.00' && <Link to={home+'/receipts?claim='+c.id}>Allocate recovery</Link>}</>}</li>)}</ul>
        <Pages cursor={cursor} next={query.currentData.nextCursor} set={setCursor}/></>}</>}
  </>;
}
