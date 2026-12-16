import { useState } from 'react';
import { FinanceForm } from '../accounts/FinanceForm';
import { useCategoriesQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { ImportView,Columns } from './importApi';
import { mappingFields } from './importValues';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { DraftGuard } from './DraftGuard';
export function MappingForm({scope,job,onSaved}:{scope:Scope;job:ImportView;onSaved:()=>void}){
  const [dirty,setDirty]=useState(false);
  const categories=useCategoriesQuery({...scope,includeArchived:false});const [mode,setMode]=useState<Columns['amountMode']>(job.mapping?.columns.amountMode??'DIRECTION');
  if(!categories.currentData)return categories.error?<ErrorNotice error={categories.error as ApiError}/>:<p role="status">Loading mapping choices…</p>;
  const choice=(name:string,aliases:string[],required=false)=>{const current=job.mapping?.columns[name as keyof Columns];const guessed=job.headers.findIndex(h=>aliases.includes(h.trim().toLowerCase()));const selected=typeof current==='number'?current:guessed;
    return <label>{name.replace('Column','').replace(/([A-Z])/g,' $1')} column<select name={name} required={required} defaultValue={selected<0?'':String(selected+1)}><option value="">{required?'Choose a column':'Not included'}</option>{job.headers.map((h,i)=><option value={i+1} key={i}>{i+1}. {h}</option>)}</select></label>;};
  return <section onChangeCapture={()=>setDirty(true)}><DraftGuard dirty={dirty}/><h2>Map your columns</h2><p>Confirm the date, decimal and direction formats against your statement. Credit card statements may use the opposite sign convention. Review the normalized rows before committing.</p>{categories.error&&<ErrorNotice error={categories.error as ApiError}/>}
    <FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/imports/${job.id}/mapping`} method="PUT" version={job.version} label="Build review preview" body={mappingFields} onSuccess={onSaved} onReload={onSaved} explainValidation>
      <input type="hidden" name="delimiter" value={job.delimiter}/>{choice('dateColumn',['date','transaction date'],true)}{choice('descriptionColumn',['description','title','narration'],true)}
      <label>Date format<select name="dateFormat" defaultValue={job.mapping?.columns.dateFormat??'YYYY_MM_DD'}><option value="YYYY_MM_DD">YYYY-MM-DD · 2024-04-03</option><option value="DD_MM_YYYY">DD/MM/YYYY · 03/04/2024</option><option value="MM_DD_YYYY">MM/DD/YYYY · 04/03/2024</option></select></label>
      <label>Decimal separator<select name="decimalSeparator" defaultValue={job.mapping?.columns.decimalSeparator??'DOT'}><option value="DOT">Dot · 1250.50</option><option value="COMMA">Comma · 1250,50</option></select></label><p>Remove thousands separators. Amounts must have no more than two decimal places.</p>
      <label>Amount interpretation<select name="amountMode" value={mode} onChange={e=>setMode(e.target.value as typeof mode)}><option value="DIRECTION">Positive amount with income/expense column</option><option value="SIGNED">Positive income, negative expense</option><option value="DEBIT_CREDIT">Separate debit and credit columns</option></select></label>
      {mode==='DEBIT_CREDIT'?<>{choice('debitColumn',['debit','withdrawal'],true)}{choice('creditColumn',['credit','deposit'],true)}</>:choice('amountColumn',['amount'],true)}
      {mode==='DIRECTION'&&<>{choice('directionColumn',['type','direction'],true)}<TextField label="Income label in the file" name="incomeValue" required maxLength={100} defaultValue={Object.entries(job.mapping?.columns.directionValues??{}).find(([,v])=>v==='INCOME')?.[0]??'INCOME'}/><TextField label="Expense label in the file" name="expenseValue" required maxLength={100} defaultValue={Object.entries(job.mapping?.columns.directionValues??{}).find(([,v])=>v==='EXPENSE')?.[0]??'EXPENSE'}/></>}
      {choice('categoryColumn',['category'])}{choice('referenceColumn',['reference'])}{choice('currencyColumn',['currency'])}
      {(['INCOME','EXPENSE'] as const).map(type=><label key={type}>Default {type.toLowerCase()} category<select name={type==='INCOME'?'incomeCategoryId':'expenseCategoryId'} defaultValue={(type==='INCOME'?job.mapping?.incomeCategoryId:job.mapping?.expenseCategoryId)??''}><option value="">Choose during row review</option>{categories.currentData?.filter(c=>c.applicableTo===type).map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></label>)}
      <p>Defaults apply when the file has no category value. Building a new preview replaces previous row decisions.</p>
    </FinanceForm></section>;
}
