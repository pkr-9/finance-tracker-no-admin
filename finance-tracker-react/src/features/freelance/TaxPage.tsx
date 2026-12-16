import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FreelanceArea } from './FreelanceArea';
import { input } from './formInput';
import { RecordedCostSelect } from './RecordedCostSelect';
import { useTaxPlanQuery } from './businessApi';
import type { TaxPlan,TaxDate } from './businessApi';
import { FinanceForm } from '../accounts/FinanceForm';
import { AccountSelect } from '../transactions/TransactionFields';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { moneyInput,formatMoney } from '../../shared/money';
import { workspaceToday,formatDate } from '../../shared/dates';

export function Component(){return <FreelanceArea>{(scope,area)=><Worksheet scope={scope} area={area}/>}</FreelanceArea>;}
function Worksheet({scope,area}:{scope:Scope;area:Workspace}){
  const today=workspaceToday(area.timezone);
  const [year,setYear]=useState(Number(today.slice(0,4))-(Number(today.slice(5,7))<4?1:0));
  return <><PageHeading>Tax planning worksheet</PageHeading><TextField label="Year starting in April" type="number" min={2000} max={9998} value={year}
    onChange={e=>{const value=Number(e.target.value);if(Number.isInteger(value)&&value>=2000&&value<=9998)setYear(value);}}/>
    <Plan key={year} scope={scope} area={area} year={year}/></>;
}
type Draft={kind:'estimate';plan:TaxPlan}|{kind:'payment'}|{kind:'date';date?:TaxDate}|{kind:'delete';date:TaxDate}|{kind:'unlink';payment:TaxPlan['payments'][number]};
function Plan({scope,area,year}:{scope:Scope;area:Workspace;year:number}){
  const query=useTaxPlanQuery({...scope,year});
  const [draft,setDraft]=useState<Draft>(),[pending,setPending]=useState(false),[source,setSource]=useState('new');
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  if(!query.currentData)return <p role="status">Loading worksheet…</p>;
  const plan=query.currentData,root=`/workspaces/${scope.workspaceId}/tax-plans/${year}`,today=workspaceToday(area.timezone);
  const close=()=>{setDraft(undefined);void query.refetch();};
  const editable=area.status==='ACTIVE';
  return <><p>{formatDate(plan.yearStart)} – {formatDate(plan.yearEnd)}</p>
    <dl>{[['Annual estimate',plan.estimatedLiability],['Recorded withholding',plan.recordedWithholding],['Linked actual tax payments',plan.recordedTaxPayments],['Remaining planning amount',plan.remainingPlanningAmount]].map(([label,value])=>
      <div key={label}><dt>{label}</dt><dd>{value==null?'Enter an annual estimate':formatMoney(value)}</dd></div>)}</dl>
    {plan.notes && <p>{plan.notes}</p>}{plan.assumptions.map(a=><p key={a}>{a}</p>)}
    {!draft && editable && <div className="budget-actions"><Button onClick={()=>setDraft({kind:'estimate',plan})}>Set annual estimate</Button>
      <Button onClick={()=>{setSource('new');setDraft({kind:'payment'});}}>Record or link tax payment</Button><Button onClick={()=>setDraft({kind:'date'})}>Plan a payment date</Button></div>}
    {draft?.kind==='estimate' && <FinanceForm scope={scope} path={root} method="PUT" version={draft.plan.version??undefined} label="Save annual estimate" onSuccess={close} onReload={close} onPendingChange={setPending}
      body={d=>({estimatedLiability:moneyInput(input(d,'estimate'),{allowZero:true}),notes:input(d,'notes')||null})}>
      <TextField label="Estimated annual liability (INR)" name="estimate" required inputMode="decimal" defaultValue={draft.plan.estimatedLiability??''}/>
      <TextField label="Assumptions and notes" name="notes" maxLength={2000} defaultValue={draft.plan.notes??''}/>
    </FinanceForm>}
    {draft?.kind==='payment' && <FinanceForm scope={scope} path={root+'/payments'} label="Save tax payment" onSuccess={close} onPendingChange={setPending}
      body={d=>({reference:input(d,'reference')||null,...(source==='existing'?{existingEventId:input(d,'event')}:{newPayment:{accountId:input(d,'account'),date:input(d,'date'),amount:moneyInput(input(d,'amount')),title:input(d,'title')||null}})})}>
      <label>Payment source<select value={source} onChange={e=>setSource(e.target.value)}><option value="new">Record new payment</option><option value="existing">Link recorded cost</option></select></label>
      {source==='existing'?<RecordedCostSelect scope={scope} today={today}/>:<>
        <AccountSelect scope={scope} name="account" label="Paying account"/><TextField label="Payment date" name="date" type="date" required min={plan.yearStart} max={today<plan.yearEnd?today:plan.yearEnd} defaultValue={today}/>
        <TextField label="Amount paid (INR)" name="amount" required inputMode="decimal"/><TextField label="Title (optional)" name="title" maxLength={200}/></>}
      <TextField label="Payment reference (optional)" name="reference" maxLength={100}/>
    </FinanceForm>}
    {draft?.kind==='date' && <FinanceForm scope={scope} path={root+'/planned-payments'+(draft.date?'/'+draft.date.id:'')} patch={!!draft.date}
      version={draft.date?.version} label="Save planned date" onSuccess={close} onReload={close} onPendingChange={setPending}
      body={d=>({dueDate:input(d,'due'),amount:moneyInput(input(d,'amount')),notes:input(d,'notes'),...(draft.date?{completedPaymentId:input(d,'completed')||null}:{})})}>
      <TextField label="Planned payment date" name="due" type="date" min={plan.yearStart} max={plan.yearEnd} required defaultValue={draft.date?.dueDate??plan.yearEnd}/>
      <TextField label="Planned amount (INR)" name="amount" inputMode="decimal" required defaultValue={draft.date?.amount}/>
      <TextField label="Notes" name="notes" maxLength={2000} defaultValue={draft.date?.notes??''}/>
      {draft.date && <label>Completed with payment<select name="completed" defaultValue={draft.date.completedPaymentId??''}><option value="">Awaiting actual payment</option>
        {plan.payments.filter(p=>p.active).map(p=><option key={p.id} value={p.id}>{p.date} · {formatMoney(p.amount)}</option>)}</select></label>}
    </FinanceForm>}
    {draft?.kind==='unlink' && <><p>Unlinking removes this payment from the worksheet. The bank movement retains its tax classification.</p>
      <FinanceForm scope={scope} path={root+'/payments/'+draft.payment.id+'/unlink'} version={draft.payment.version} label="Confirm unlink" onSuccess={close} onReload={close} onPendingChange={setPending}
        body={d=>({reason:input(d,'reason')})}><TextField label="Unlink reason" name="reason" maxLength={500} required/></FinanceForm></>}
    {draft?.kind==='delete' && <><p>Remove this planned date?</p><FinanceForm scope={scope} path={root+'/planned-payments/'+draft.date.id} method="DELETE" version={draft.date.version}
      label="Confirm removal" onSuccess={close} onReload={close} onPendingChange={setPending} body={()=>undefined}>{null}</FinanceForm></>}
    {draft && <Button disabled={pending} onClick={close}>Cancel</Button>}
    <h2>Actual payments</h2>{!plan.payments.length && <p>No linked payments.</p>}<ul>{plan.payments.map(p=><li key={p.id}>
      {formatDate(p.date)} · {formatMoney(p.amount)} · {p.active?'Linked':'Unlinked'} {p.reference}
      <Link to={`/w/${scope.workspaceId}/transactions/${p.eventId}`}>Bank movement</Link>
      {editable && p.active && !draft && <Button onClick={()=>setDraft({kind:'unlink',payment:p})}>Unlink payment from {formatDate(p.date)}</Button>}</li>)}</ul>
    <h2>Planned dates</h2>{!plan.plannedPayments.length && <p>No planned dates.</p>}<ul>{plan.plannedPayments.map(d=><li key={d.id}>
      {formatDate(d.dueDate)} · {formatMoney(d.amount)} · {d.completedPaymentId?'Completed':'Planned'} {d.notes}
      {editable && !draft && <><Button onClick={()=>setDraft({kind:'date',date:d})}>Edit {formatDate(d.dueDate)}</Button><Button onClick={()=>setDraft({kind:'delete',date:d})}>Remove {formatDate(d.dueDate)}</Button></>}</li>)}</ul>
  </>;
}
