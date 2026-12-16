import { useState } from 'react';
import { Link,useNavigate,useSearchParams } from 'react-router-dom';
import { FreelanceArea,Pages,ClientSelect } from './FreelanceArea';
import { input } from './formInput';
import { useInvoicesQuery } from './freelanceApi';
import type { Invoice } from './freelanceApi';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney,moneyInput } from '../../shared/money';
import { workspaceToday } from '../../shared/dates';
export function Component(){return <FreelanceArea>{(scope,area)=><Invoices scope={scope} area={area}/>}</FreelanceArea>;}
function Invoices({scope,area}:{scope:Scope;area:Workspace}){
  const [search]=useSearchParams(),navigate=useNavigate();
  const [client,setClient]=useState(search.get('clientId') ?? ''),[status,setStatus]=useState(''),[overdue,setOverdue]=useState(false);
  const [from,setFrom]=useState(''),[to,setTo]=useState(''),[cursor,setCursor]=useState<string>();
  const [adding,setAdding]=useState(false),[pending,setPending]=useState(false);
  const query=useInvoicesQuery({...scope,clientId:client||undefined,status:status||undefined,overdue,from:from||undefined,to:to||undefined,cursor});
  const home=`/w/${scope.workspaceId}`,today=workspaceToday(area.timezone);
  return <><PageHeading>Invoices</PageHeading>{adding?<><h2>Track an invoice</h2><p>Opening an invoice records what the client owes. Cash is recorded when you enter or link a receipt.</p>
    <FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/invoices`} label="Save invoice" onPendingChange={setPending}
      onSuccess={r=>navigate(home+'/invoices/'+(r as Invoice).id)} body={d=>({clientId:input(d,'client'),reference:input(d,'reference'),
        issuedDate:input(d,'issued'),dueDate:input(d,'due'),total:moneyInput(input(d,'total')),notes:input(d,'notes')||null,draft:d.has('draft')})}>
      <ClientSelect scope={scope} name="client"/><TextField label="Invoice reference" name="reference" required maxLength={100}/>
      <TextField label="Issue date" type="date" name="issued" required defaultValue={today} max={today}/><TextField label="Due date" type="date" name="due" required defaultValue={today}/>
      <TextField label="Invoice total (INR)" name="total" required inputMode="decimal"/><TextField label="Private notes (optional)" name="notes" maxLength={2000}/>
      <label><input type="checkbox" name="draft"/> Save as draft</label></FinanceForm><Button disabled={pending} onClick={()=>setAdding(false)}>Cancel</Button></>:<>
    {area.status==='ACTIVE' && <Button onClick={()=>setAdding(true)}>Track invoice</Button>}
    {client && search.get('clientId')===client?<p>Showing invoices for the selected client. <Button onClick={()=>{setClient('');setCursor(undefined);}}>Show all clients</Button></p>
      :<ClientSelect scope={scope} name="filterClient" optional onChange={id=>{setClient(id);setCursor(undefined);}}/>}
    <label>Status<select value={status} onChange={e=>{setStatus(e.target.value);setCursor(undefined);}}><option value="">All statuses</option>
      {['DRAFT','OPEN','PART_PAID','PAID','VOIDED'].map(s=><option key={s}>{s}</option>)}</select></label>
    <TextField label="Issued from" type="date" value={from} onChange={e=>{setFrom(e.target.value);setCursor(undefined);}}/>
    <TextField label="Issued through" type="date" value={to} onChange={e=>{setTo(e.target.value);setCursor(undefined);}}/>
    <label><input type="checkbox" checked={overdue} onChange={e=>{setOverdue(e.target.checked);setCursor(undefined);}}/> Overdue only</label>
    {query.error?<ErrorNotice error={query.error as ApiError}/>:!query.currentData?<p role="status">Loading invoices…</p>:<>
      {!query.currentData.items.length?<p>No matching invoices.</p>:<ul>{query.currentData.items.map(i=><li key={i.id}><Link to={home+'/invoices/'+i.id}>{i.reference} · {i.clientName}</Link>
        {' · '}{i.status.replace('_',' ')}{i.overdue?' · overdue':''} · Outstanding {formatMoney(i.outstanding)}</li>)}</ul>}
      <Pages cursor={cursor} next={query.currentData.nextCursor} set={setCursor}/></>}
    <p><Link to={home+'/clients'}>Manage clients</Link> · <Link to={home+'/receipts'}>Review receipts and advances</Link></p></>}</>;
}
