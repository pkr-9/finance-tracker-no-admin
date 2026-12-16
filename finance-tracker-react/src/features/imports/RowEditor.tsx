import { useState } from 'react';
import { FinanceForm } from '../accounts/FinanceForm';
import { HouseholdForm } from '../household/HouseholdForm';
import { SharedExpenseFields } from '../household/SharedExpenseFields';
import { sharedFields } from '../household/householdValues';
import type { SharedInput } from '../household/householdApi';
import { useAccountsQuery,useCategoriesQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useTransactionsQuery } from '../transactions/transactionApi';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { moneyInput,formatMoney } from '../../shared/money';
import { dateOnly,workspaceToday } from '../../shared/dates';
import type { ImportView,ImportRow,ImportInput } from './importApi';
import { Pages } from '../freelance/FreelanceArea';
import { DraftGuard } from './DraftGuard';
const text=(d:FormData,key:string)=>String(d.get(key)??'').trim();
function ExistingChoice({scope,account,date}:{scope:Scope;account:string;date:string}){
  const [cursor,setCursor]=useState<string>();const query=useTransactionsQuery({...scope,filters:{accountId:account,from:date,to:date,limit:'25',...(cursor?{cursor}:{})}});
  return <>{query.error&&<ErrorNotice error={query.error as ApiError}/>}<label>Already recorded transaction<select name="existing" required defaultValue=""><option value="">Choose a matching transaction</option>{query.currentData?.items.filter(t=>t.status==='POSTED'&&t.type!=='OPENING').map(t=><option key={t.id} value={t.id+':'+t.version}>{t.title} · {t.type.toLowerCase()} · {formatMoney(t.amount)}</option>)}</select></label><p>The date, account direction and amount must match. Linking creates no money.</p><Pages cursor={cursor} next={query.currentData?.nextCursor} set={setCursor}/></>;
}
export function RowEditor({scope,area,job,row,onClose}:{scope:Scope;area:Workspace;job:ImportView;row:ImportRow;onClose:()=>void}){
  const [dirty,setDirty]=useState(false);
  const [decision,setDecision]=useState<'IMPORT'|'LINK'|'SKIP'>(row.decision==='REVIEW'||!row.decision?'IMPORT':row.decision);
  const [type,setType]=useState(row.values?.type??'EXPENSE');const [mode,setMode]=useState(row.values?.transferAccountId?'transfer':area.kind==='HOUSEHOLD'&&type==='EXPENSE'?'shared':'ordinary');
  const [date,setDate]=useState(row.values?.date??workspaceToday(area.timezone));const [pending,setPending]=useState(false);
  const categories=useCategoriesQuery({...scope,includeArchived:false});const accounts=useAccountsQuery({...scope,includeArchived:false});const shared=decision==='IMPORT'&&mode==='shared';
  const path=`/workspaces/${scope.workspaceId}/imports/${job.id}/decisions`;
  const initial:SharedInput=row.values?.household??{date:row.values?.date??date,amount:row.values?.amount??'',title:row.values?.title??'',categoryId:row.values?.categoryId??'',payers:[{sharedAccountId:job.accountId,amount:row.values?.amount??''}],split:{method:'EQUAL',shares:[]}};
  if(!categories.currentData||!accounts.currentData)return categories.error||accounts.error?<ErrorNotice error={(categories.error??accounts.error) as ApiError}/>:<p role="status">Loading row choices…</p>;
  const body=(data:FormData)=>{
    let overrides:ImportInput|undefined;
    if(decision!=='SKIP'){
      if(shared){const household=sharedFields(data);overrides={date:household.date,type:'EXPENSE',amount:household.amount,title:household.title,categoryId:household.categoryId,household};}
      else overrides={date:dateOnly(text(data,'date')),type:text(data,'type') as ImportInput['type'],amount:moneyInput(text(data,'amount')),title:text(data,'title'),categoryId:text(data,'categoryId')||null,transferAccountId:decision==='IMPORT'&&mode==='transfer'?text(data,'transferAccountId'):null};
    }
    const [existingEventId,version]=text(data,'existing').split(':');
    return {rows:[{rowNumber:row.rowNumber,decision,overrides,clearTransfer:mode!=='transfer'||decision!=='IMPORT',clearHousehold:!shared,...(decision==='LINK'?{existingEventId,existingVersion:Number(version)}:{})}]};
  };
  const fields=<>
    <p>You are reviewing row {row.rowNumber}. Equal-looking purchases may both be valid. Import only when you intend to create a new entry.</p>
    <label>Row decision<select value={decision} onChange={e=>setDecision(e.target.value as typeof decision)} disabled={pending}><option value="IMPORT">Import a new entry</option><option value="LINK">Link an existing entry</option><option value="SKIP">Skip this row</option></select></label>
    {decision==='IMPORT'&&<label>Record as<select value={mode} onChange={e=>setMode(e.target.value)}><option value="ordinary">Income or expense</option><option value="transfer">Transfer between accounts in this area</option>{area.kind==='HOUSEHOLD'&&<option value="shared">Shared household purchase</option>}</select></label>}
    {decision!=='SKIP'&&(shared?<><p>This statement belongs to a joint account. Keep that account as the sole payer for the full imported amount, and explicitly select the beneficiaries.</p><SharedExpenseFields scope={scope} area={area} initial={initial}/></>:<>
      <TextField label="Date" name="date" type="date" required max={workspaceToday(area.timezone)} value={date} onChange={e=>setDate(e.target.value)}/><label>Direction<select name="type" value={type} onChange={e=>setType(e.target.value as typeof type)}><option value="INCOME">Money received</option><option value="EXPENSE">Money paid</option></select></label>
      <TextField label="Amount (INR)" name="amount" inputMode="decimal" required defaultValue={row.values?.amount??''}/><TextField label="Title" name="title" required maxLength={200} defaultValue={row.values?.title??''}/>
      {decision==='IMPORT'&&mode==='ordinary'&&<><label>Category<select name="categoryId" required defaultValue={row.values?.categoryId??''}><option value="">Choose a category</option>{categories.currentData?.filter(c=>c.applicableTo===type).map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></label>{area.kind==='HOUSEHOLD'&&type==='EXPENSE'&&<p>For an outgoing household purchase, choose “Shared household purchase” to add beneficiaries.</p>}</>}
      {decision==='IMPORT'&&mode==='transfer'&&<><label>Other account<select name="transferAccountId" required defaultValue={row.values?.transferAccountId??''}><option value="">Choose the other account</option>{accounts.currentData?.filter(a=>a.id!==job.accountId).map(a=><option key={a.id} value={a.id}>{a.name}</option>)}</select></label><p>One transfer records both account sides. When you import the other statement, link its matching row to this transfer. For a transfer between your personal and freelance areas, record it through Transfers first, then link each statement row.</p></>}
      {decision==='LINK'&&<ExistingChoice key={date} scope={scope} account={job.accountId} date={date}/>}
    </>)}
  </>;
  return <section className="budget-card" onChangeCapture={()=>setDirty(true)}><DraftGuard dirty={dirty}/><h2>Review row {row.rowNumber}</h2>{(categories.error||accounts.error)&&<ErrorNotice error={(categories.error??accounts.error) as ApiError}/>}
    {shared?<HouseholdForm scope={scope} path={path} method="PATCH" version={job.version} label="Save row decision" body={body} review reviewBody={value=>(value as ReturnType<typeof body>).rows[0].overrides!.household!} onSaved={onClose} onReload={onClose} onPendingChange={setPending}>{fields}</HouseholdForm>:
      <FinanceForm scope={scope} path={path} patch version={job.version} label="Save row decision" body={body} onSuccess={onClose} onReload={onClose} onPendingChange={setPending} explainValidation>{fields}</FinanceForm>}
    <Button disabled={pending} onClick={onClose}>Close row editor</Button>
  </section>;
}
