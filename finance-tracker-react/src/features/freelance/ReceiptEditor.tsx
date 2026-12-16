import { useState } from 'react';
import Decimal from 'decimal.js';
import { useNavigate } from 'react-router-dom';
import { useInvoiceQuery,useInvoicesQuery } from './freelanceApi';
import type { Allocation,ReceiptDetail } from './freelanceApi';
import { FinanceForm } from '../accounts/FinanceForm';
import { AccountSelect } from '../transactions/TransactionFields';
import { useTransactionsQuery } from '../transactions/transactionApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { formatMoney,moneyInput } from '../../shared/money';
import { workspaceToday } from '../../shared/dates';
import { Pages } from './FreelanceArea';
import { input } from './formInput';
import { ClaimAllocationFields } from './ClaimAllocationFields';

type Row={key:string;invoice:string;cash:string;withheld:string;date:string;ref:string};
const empty=(invoice=''):Row=>({key:crypto.randomUUID(),invoice,cash:'0',withheld:'0',date:'',ref:''});
function AllocationFields({scope,row,update,original,today,remove}:{scope:Scope;row:Row;update:(patch:Partial<Row>)=>void;original?:Allocation;today:string;remove:()=>void}){
  const [cursor,setCursor]=useState<string>();
  const invoices=useInvoicesQuery({...scope,cursor});
  const selected=useInvoiceQuery({...scope,id:row.invoice},{skip:!row.invoice});
  const i=selected.currentData?.invoice;
  const options=(invoices.currentData?.items ?? []).filter(a=>['OPEN','PART_PAID'].includes(a.status)||a.id===row.invoice);
  const max=i?new Decimal(i.outstanding).plus(original?.cashAmount||0).plus(original?.withholdingAmount||0).toFixed(2):'';
  return <fieldset><legend>Invoice allocation</legend>
    {invoices.error && <ErrorNotice error={invoices.error as ApiError}/>}
    <label>Invoice<select value={row.invoice} required onChange={e=>update({invoice:e.target.value})}><option value="">Choose an invoice</option>
      {row.invoice && !options.some(o=>o.id===row.invoice) && <option value={row.invoice}>{i?.reference ?? 'Loading invoice…'}</option>}
      {options.map(a=><option value={a.id} key={a.id}>{a.clientName} · {a.reference} · {formatMoney(a.outstanding)}</option>)}</select></label>
    <Pages cursor={cursor} next={invoices.currentData?.nextCursor} set={setCursor}/>
    {selected.error && <ErrorNotice error={selected.error as ApiError}/>}
    {max && <p>Available to allocate: {formatMoney(max)}</p>}<input type="hidden" name={'available-'+row.key} value={max}/>
    <TextField label="Cash applied (INR)" value={row.cash} onChange={e=>update({cash:e.target.value})} inputMode="decimal" required/>
    <TextField label="Withholding (INR)" value={row.withheld} onChange={e=>update({withheld:e.target.value})} inputMode="decimal" required/>
    <TextField label="Withholding date" type="date" value={row.date} max={today} onChange={e=>update({date:e.target.value})}/>
    <TextField label="Withholding reference (optional)" value={row.ref} maxLength={100} onChange={e=>update({ref:e.target.value})}/>
    <Button type="button" onClick={remove}>Remove allocation</Button></fieldset>;
}
function ExistingPayment({scope,today,set}:{scope:Scope;today:string;set:(id:string,cash:string)=>void}){
  const [from,setFrom]=useState(today.slice(0,7)+'-01'),[to,setTo]=useState(today);
  const [cursor,setCursor]=useState<string>(),[selected,choose]=useState('');
  const rows=useTransactionsQuery({...scope,filters:{type:'INCOME',from,to,limit:'25',...(cursor?{cursor}:{})}});
  const reset=()=>{choose('');set('','');};
  return <><TextField label="Payments from" type="date" value={from} onChange={e=>{setFrom(e.target.value);setCursor(undefined);reset();}}/>
    <TextField label="Payments through" type="date" value={to} onChange={e=>{setTo(e.target.value);setCursor(undefined);reset();}}/>
    {rows.error && <ErrorNotice error={rows.error as ApiError}/>}<label>Recorded income<select required value={selected} onChange={e=>{
      const id=e.target.value;choose(id);set(id,rows.currentData?.items.find(r=>r.id===id)?.amount ?? '');
    }}><option value="">Choose a recorded payment</option>{rows.currentData?.items.filter(r=>r.status==='POSTED').map(r=><option key={r.id} value={r.id}>{r.date} · {r.title} · {formatMoney(r.amount)}</option>)}</select></label>
    <Pages cursor={cursor} next={rows.currentData?.nextCursor} set={v=>{setCursor(v);reset();}}/></>;
}
export function ReceiptEditor({scope,area,invoice,claim,detail,close}:{scope:Scope;area:Workspace;invoice?:string;claim?:string;detail?:ReceiptDetail;close:()=>void}){
  const original=detail?.history[0]?.allocations ?? [];
  const [rows,setRows]=useState<Row[]>(()=>detail?original.map(a=>({...empty(a.invoiceId),cash:a.cashAmount,withheld:a.withholdingAmount,date:a.withholdingDate||'',ref:a.reference||''})):invoice?[empty(invoice)]:[]);
  const [recoveries,setRecoveries]=useState(()=> (detail?.history[0]?.reimbursementAllocations ?? (claim?[{claimId:claim,cashAmount:'0'}]:[]))
    .map(c=>({key:crypto.randomUUID(),claimId:c.claimId,cash:c.cashAmount})));
  const [mode,setMode]=useState('new'),[cash,setCash]=useState(''),[existing,setExisting]=useState(''),[pending,setPending]=useState(false);
  const today=workspaceToday(area.timezone),navigate=useNavigate();
  const bankAmount=detail?.receipt.cashAmount ?? (mode==='withholding'?'0':cash);
  let advance:string|undefined;
  try{advance=new Decimal(moneyInput(bankAmount,{allowZero:true})).minus(rows.reduce((n,r)=>n.plus(moneyInput(r.cash,{allowZero:true})),new Decimal(0))).minus(recoveries.reduce((n,c)=>n.plus(moneyInput(c.cash,{allowZero:true})),new Decimal(0))).toFixed(2);}catch{ /* Incomplete input. */ }
  function payload(d:FormData){
    if(!advance || new Decimal(advance).isNegative())throw new Error('Allocated cash must fit within the cash received.');
    const seen=new Set<string>();
    const allocations=rows.map(r=>{
      const cashAmount=moneyInput(r.cash,{allowZero:true}),withholdingAmount=moneyInput(r.withheld,{allowZero:true});
      const amount=new Decimal(cashAmount).plus(withholdingAmount),available=input(d,'available-'+r.key);
      if(amount.isZero() || (available && amount.gt(available)))throw new Error('Use a positive allocation within the invoice balance.');
      if(seen.has(r.invoice))throw new Error('Choose each invoice once.');seen.add(r.invoice);
      if(new Decimal(withholdingAmount).gt(0) ? !r.date || r.date>today : !!r.date || !!r.ref.trim())throw new Error('Enter a date only for positive withholding.');
      return {invoiceId:r.invoice,cashAmount,withholdingAmount,withholdingDate:r.date||null,reference:r.ref.trim()||null};
    });
    const claimIds=new Set<string>();
    const reimbursementAllocations=recoveries.map(r=>{
      if(claimIds.has(r.claimId))throw new Error('Choose each claim once.');
      claimIds.add(r.claimId);
      return {claimId:r.claimId,cashAmount:moneyInput(r.cash)};
    });
    const body={invoiceAllocations:allocations,reimbursementAllocations};
    if(detail)return {...body,reason:input(d,'reason')};
    if(mode==='existing')return {...body,existingEventId:existing};
    if(mode==='withholding'){
      if(!allocations.length)throw new Error('Add a withholding allocation first.');
      return body;
    }
    return {...body,newReceipt:{accountId:input(d,'account'),date:input(d,'date'),cashAmount:moneyInput(cash),title:input(d,'title'),notes:input(d,'notes')||null}};
  }
  return <section><h2>{detail?'Replace allocations':'Record a receipt'}</h2><FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/receipts`+(detail?'/'+detail.receipt.eventId+'/allocations':'')}
    label={detail?'Save allocation changes':'Save receipt'} version={detail?.receipt.version} body={payload} explainValidation onPendingChange={setPending} onReload={close}
    onSuccess={r=>{close();navigate(`/w/${scope.workspaceId}/receipts/${(r as ReceiptDetail).receipt.eventId}`);}}>
    {!detail && <label>Payment source<select value={mode} onChange={e=>{setMode(e.target.value);setCash('');setExisting('');}}>
      <option value="new">Record new cash received</option><option value="existing">Link recorded income</option><option value="withholding">Withholding only</option></select></label>}
    {!detail && mode==='new' && <><AccountSelect scope={scope} name="account" label="Receiving account"/><TextField label="Cash received (INR)" required value={cash} onChange={e=>setCash(e.target.value)} inputMode="decimal"/>
      <TextField label="Payment date" name="date" type="date" defaultValue={today} max={today} required/><TextField label="Payment title" name="title" maxLength={200} required/>
      <TextField label="Private notes (optional)" name="notes" maxLength={2000}/></>}
    {!detail && mode==='existing' && <ExistingPayment scope={scope} today={today} set={(id,value)=>{setExisting(id);setCash(value);}}/>}
    {!detail && mode==='withholding' && <p>Record the amount withheld by your client and its date. Your bank balance stays the same.</p>}
    {rows.map(r=><AllocationFields key={r.key} scope={scope} row={r} original={original.find(a=>a.invoiceId===r.invoice)} today={today}
      update={p=>setRows(old=>old.map(x=>x.key===r.key?{...x,...p}:x))} remove={()=>setRows(old=>old.filter(x=>x.key!==r.key))}/>)}
    <Button type="button" disabled={rows.length>=100} onClick={()=>setRows(old=>[...old,empty()])}>Add invoice allocation</Button>
    {recoveries.map(r=><ClaimAllocationFields key={r.key} scope={scope} claimId={r.claimId} cash={r.cash}
      update={(claimId,cash)=>setRecoveries(old=>old.map(c=>c.key===r.key?{...c,claimId,cash}:c))}
      remove={()=>setRecoveries(old=>old.filter(c=>c.key!==r.key))}/>)}
    {mode!=='withholding' && <Button type="button" disabled={recoveries.length>=100} onClick={()=>setRecoveries(old=>[...old,{key:crypto.randomUUID(),claimId:'',cash:'0'}])}>Add recovery allocation</Button>}
    {advance && <p aria-live="polite">Unallocated cash: {formatMoney(advance)}</p>}
    {detail && <TextField label="Reason for replacement" name="reason" required maxLength={500}/>}
  </FinanceForm><Button disabled={pending} onClick={close}>Cancel</Button></section>;
}
