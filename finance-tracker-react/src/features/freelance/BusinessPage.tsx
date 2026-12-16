import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FreelanceArea,ClientSelect } from './FreelanceArea';
import { BusinessHistory } from './BusinessHistory';
import { input } from './formInput';
import { RecordedCostSelect } from './RecordedCostSelect';
import { useClassificationQuery,useBusinessReportQuery } from './businessApi';
import type { Classification } from './businessApi';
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

export function Component(){return <FreelanceArea>{(scope,area)=><Business scope={scope} area={area}/>}</FreelanceArea>;}
function Business({scope,area}:{scope:Scope;area:Workspace}){
  const today=workspaceToday(area.timezone);
  const [from,setFrom]=useState(today.slice(0,7)+'-01'),[to,setTo]=useState(today),[client,setClient]=useState('');
  const [event,setEvent]=useState('');
  const report=useBusinessReportQuery({...scope,from,to,clientId:client||undefined});
  return <><PageHeading>Business summary</PageHeading>
    <TextField label="Report from" type="date" value={from} onChange={e=>setFrom(e.target.value)}/>
    <TextField label="Report through" type="date" value={to} onChange={e=>setTo(e.target.value)}/>
    <ClientSelect scope={scope} name="reportClient" optional onChange={setClient}/>
    {report.error?<ErrorNotice error={report.error as ApiError}/>:!report.currentData?<p role="status">Loading summary…</p>:<>
      <dl>{report.currentData.metrics.map(m=><div key={m.code}><dt>{m.label}</dt><dd>{formatMoney(m.amount)} {m.drillDown && <Link to={m.drillDown}>View {m.label.toLowerCase()}</Link>}</dd><dd>{m.definition}</dd></div>)}</dl>
      {report.currentData.assumptions.map(t=><p key={t}>{t}</p>)}</>}
    {area.status==='ACTIVE' && <section><h2>Classify a paid cost</h2><p>Choose the business purpose and business-use share. Reported costs and category budgets follow your classification.</p>
      <RecordedCostSelect scope={scope} today={today} onChange={setEvent}/>
      {event && <ClassificationEditor key={event} scope={scope} event={event}/>}</section>}
  </>;
}
function ClassificationEditor({scope,event}:{scope:Scope;event:string}){
  const query=useClassificationQuery({...scope,eventId:event});
  const [draft,setDraft]=useState<Classification>(),[pending,setPending]=useState(false);
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  if(!query.currentData)return <p role="status">Loading classification…</p>;
  const saved=query.currentData;
  if(!draft)return <><p>{saved.nature.toLowerCase()} · {saved.businessUsePercent}% business use · {saved.taxReview.toLowerCase().replace(/_/g,' ')}</p>
    <Button onClick={()=>setDraft(saved)}>Edit classification</Button><BusinessHistory scope={scope} id={event}/></>;
  const close=()=>{setDraft(undefined);void query.refetch();};
  return <><FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/transactions/${event}/business-classification`} patch version={draft.version}
    label="Save classification" onSuccess={close} onReload={close} onPendingChange={setPending}
    body={d=>({nature:input(d,'nature'),businessUsePercent:moneyInput(input(d,'percent'),{allowZero:true}),taxReview:input(d,'review'),clientId:input(d,'client')||null,reason:input(d,'reason')})}>
    <label>Purpose<select name="nature" defaultValue={draft.nature}>{['OPERATING','REIMBURSABLE','EQUIPMENT','PERSONAL','TAX'].map(v=><option key={v}>{v}</option>)}</select></label>
    <TextField label="Business use (%)" name="percent" defaultValue={draft.businessUsePercent} inputMode="decimal" required/>
    <label>Tax review<select name="review" defaultValue={draft.taxReview}>{['POTENTIAL','NOT_DEDUCTIBLE','NEEDS_REVIEW'].map(v=><option key={v}>{v}</option>)}</select></label>
    <ClientSelect scope={scope} name="client" optional initialId={draft.clientId??''}/>
    <TextField label="Reason" name="reason" required maxLength={500}/>
    <p>Tax-review labels record your assessment. Have eligibility checked when preparing your return.</p>
  </FinanceForm><Button disabled={pending} onClick={close}>Cancel</Button></>;
}
