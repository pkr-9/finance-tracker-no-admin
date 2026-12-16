import { useState } from 'react';
import { Link,useParams } from 'react-router-dom';
import { FreelanceArea } from './FreelanceArea';
import { useReceiptQuery } from './freelanceApi';
import type { ReceiptDetail } from './freelanceApi';
import { ReceiptEditor } from './ReceiptEditor';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { formatDate } from '../../shared/dates';
export function Component(){
  const {id=''}=useParams();
  return <FreelanceArea>{(scope,area)=>isUuid(id)?<Detail key={id} scope={scope} area={area} id={id}/>:<PageHeading>Receipt unavailable</PageHeading>}</FreelanceArea>;
}
function Detail({scope,area,id}:{scope:Scope;area:Workspace;id:string}){
  const [beforeRevision,setBefore]=useState<number>(),[draft,setDraft]=useState<ReceiptDetail>();
  const query=useReceiptQuery({...scope,id,beforeRevision});
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  if(!query.currentData)return <p role="status">Loading receipt…</p>;
  const {receipt:r,history,beforeRevision:older}=query.currentData;
  const close=()=>{setDraft(undefined);setBefore(undefined);void query.refetch();};
  return <><PageHeading>{r.title}</PageHeading><p>{formatDate(r.date)} · {r.status.toLowerCase()}</p>
    <dl>{[['Cash received',r.cashAmount],['Allocated cash',r.allocatedCash],['Recorded withholding',r.withholding],['Unallocated advance',r.advance]].map(([label,value])=>
    <div key={label}><dt>{label}</dt><dd>{formatMoney(value)}</dd></div>)}</dl>
    {draft?<ReceiptEditor scope={scope} area={area} detail={draft} close={close}/>:area.status==='ACTIVE' && r.status==='ACTIVE' && !beforeRevision && <Button onClick={()=>setDraft(query.currentData)}>Replace allocations</Button>}
    <h2>Allocation history</h2><ol>{history.map(h=><li key={h.version}><strong>Revision {h.version}</strong> · {new Date(h.recordedAt).toLocaleString(undefined,{timeZone:area.timezone})} {h.reason && '· '+h.reason}
      {h.allocations.length?<ul>{h.allocations.map(a=><li key={a.invoiceId}><Link to={`/w/${scope.workspaceId}/invoices/${a.invoiceId}`}>View invoice</Link> · Cash {formatMoney(a.cashAmount)} · Withholding {formatMoney(a.withholdingAmount)}
        {a.withholdingDate && ' on '+formatDate(a.withholdingDate)} {a.reference}</li>)}</ul>:<p>No invoice allocations in this revision.</p>}{h.reimbursementAllocations?.map(c=><p key={c.claimId}>Client cost recovery · {formatMoney(c.cashAmount)} · <Link to={`/w/${scope.workspaceId}/claims`}>View claims</Link></p>)}</li>)}</ol>
    {older && <Button onClick={()=>setBefore(older)}>Older revisions</Button>}{beforeRevision && <Button onClick={()=>setBefore(undefined)}>Latest revisions</Button>}
    <p><Link to={`/w/${scope.workspaceId}/transactions/${id}`}>Ledger entry</Link> · <Link to={`/w/${scope.workspaceId}/receipts`}>All receipts</Link></p></>;
}
