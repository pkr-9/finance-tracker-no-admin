import { useState } from 'react';
import { Link,useParams } from 'react-router-dom';
import { FreelanceArea,Pages } from './FreelanceArea';
import { input } from './formInput';
import { useInvoiceQuery } from './freelanceApi';
import type { Invoice } from './freelanceApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { FinanceForm } from '../accounts/FinanceForm';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney,moneyInput } from '../../shared/money';
import { workspaceToday,formatDate } from '../../shared/dates';
export function Component(){
  const {id=''}=useParams();
  return <FreelanceArea>{(scope,area)=>isUuid(id)?<Detail key={id} scope={scope} area={area} id={id}/>:<PageHeading>Invoice unavailable</PageHeading>}</FreelanceArea>;
}
type Action='edit'|'adjust'|'void';
function Detail({scope,area,id}:{scope:Scope;area:Workspace;id:string}){
  const [beforeChange,setBefore]=useState<number>(),[paymentCursor,setPaymentCursor]=useState<string>();
  const query=useInvoiceQuery({...scope,id,beforeChange,paymentCursor});
  const [draft,setDraft]=useState<{action:Action;i:Invoice}>(),[pending,setPending]=useState(false);
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  if(!query.currentData)return <p role="status">Loading invoice…</p>;
  const {invoice:i,changes,payments,nextPaymentCursor}=query.currentData;
  const home=`/w/${scope.workspaceId}`,path=`/workspaces/${scope.workspaceId}/invoices/${id}`;
  const close=()=>{setBefore(undefined);setPaymentCursor(undefined);setDraft(undefined);void query.refetch();};
  return <><PageHeading>{i.reference}</PageHeading><p>{i.clientName} · {i.status.replace('_',' ')}{i.overdue?' · overdue':''}</p>
    <p>Issued {formatDate(i.issuedDate)} · Due {formatDate(i.dueDate)}</p>
    <dl>{[['Invoice total',i.total],['Adjustments',i.adjustmentTotal],['Allocated cash',i.cashAllocated],['Recorded withholding',i.withholdingAllocated],['Outstanding',i.outstanding]].map(([label,value])=>
      <div key={label}><dt>{label}</dt><dd>{formatMoney(value)}</dd></div>)}</dl>{i.notes && <p>{i.notes}</p>}
    {!draft && area.status==='ACTIVE' && i.status!=='VOIDED' && <div className="budget-actions">
      <Button onClick={()=>setDraft({action:'edit',i})}>Edit invoice</Button>
      {i.status!=='DRAFT' && <Button onClick={()=>setDraft({action:'adjust',i})}>Adjust amount</Button>}
      {i.cashAllocated==='0.00' && i.withholdingAllocated==='0.00' && <Button onClick={()=>setDraft({action:'void',i})}>Void invoice</Button>}
      {(i.status==='OPEN'||i.status==='PART_PAID') && <Link to={home+'/receipts?invoice='+i.id}>Record or link a receipt</Link>}
    </div>}
    {draft && <><h2>{draft.action==='edit'?'Edit invoice':draft.action==='adjust'?'Invoice adjustment':'Void invoice'}</h2>
      <FinanceForm scope={scope} path={path+(draft.action==='adjust'?'/adjustments':draft.action==='void'?'/void':'')} patch={draft.action==='edit'} version={draft.i.version}
        label={draft.action==='edit'?'Save changes':draft.action==='adjust'?'Save adjustment':'Confirm void'} onSuccess={close} onReload={close} onPendingChange={setPending}
        body={d=>draft.action==='edit'?{reference:input(d,'reference'),dueDate:input(d,'due'),notes:input(d,'notes')||null,draft:d.has('draft'),reason:input(d,'reason')}:
          draft.action==='adjust'?{date:input(d,'date'),amount:moneyInput(input(d,'amount'),{signed:true}),reason:input(d,'reason')}:{reason:input(d,'reason')}}>
        {draft.action==='edit' && <><TextField label="Reference" name="reference" required defaultValue={draft.i.reference} maxLength={100}/><TextField label="Due date" name="due" type="date" required min={draft.i.issuedDate} defaultValue={draft.i.dueDate}/>
          <TextField label="Notes" name="notes" maxLength={2000} defaultValue={draft.i.notes ?? ''}/>{draft.i.status==='DRAFT' && <label><input name="draft" type="checkbox" defaultChecked/> Keep as draft (clear to open)</label>}</>}
        {draft.action==='adjust' && <><TextField label="Adjustment date" name="date" type="date" min={draft.i.issuedDate} max={workspaceToday(area.timezone)} defaultValue={workspaceToday(area.timezone)} required/>
          <TextField label="Signed adjustment (INR)" hint="Enter a negative amount for a credit or write-off." name="amount" inputMode="decimal" required/></>}
        {draft.action==='void' && <p>Voiding closes this invoice and removes its outstanding balance. Its history stays available.</p>}
        <TextField label="Reason" name="reason" maxLength={500} required/>
      </FinanceForm><Button disabled={pending} onClick={close}>Cancel</Button></>}
    <h2>Current payments</h2>{payments.length?<ul>{payments.map(p=><li key={p.eventId}><Link to={home+'/receipts/'+p.eventId}>Receipt · {formatDate(p.date)}</Link>
      {' · '}Cash {formatMoney(p.allocation.cashAmount)} · Withholding {formatMoney(p.allocation.withholdingAmount)}</li>)}</ul>:<p>No payments on this page.</p>}
    <Pages cursor={paymentCursor} next={nextPaymentCursor} set={setPaymentCursor}/>
    <h2>Invoice history</h2><ol>{changes.map(c=><li key={c.version}>{formatDate(c.date)} · {c.action.toLowerCase()}{c.action==='ADJUSTED'?' '+formatMoney(c.amount):''}
      {c.reason && ' · '+c.reason} {c.receiptEventId && <Link to={home+'/receipts/'+c.receiptEventId}>Receipt history</Link>}</li>)}</ol>
    {query.currentData.beforeChange && <Button onClick={()=>setBefore(query.currentData!.beforeChange!)}>Older changes</Button>}
    {beforeChange && <Button onClick={()=>setBefore(undefined)}>Latest changes</Button>}
    <p><Link to={home+'/invoices'}>All invoices</Link></p></>;
}
