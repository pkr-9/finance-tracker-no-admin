import { useState } from 'react';
import { Link,useSearchParams } from 'react-router-dom';
import { FreelanceArea,Pages } from './FreelanceArea';
import { useReceiptsQuery } from './freelanceApi';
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
export function Component(){return <FreelanceArea>{(scope,area)=><Receipts scope={scope} area={area}/>}</FreelanceArea>;}
function Receipts({scope,area}:{scope:Scope;area:Workspace}){
  const [search,setSearch]=useSearchParams();const initial=search.get('invoice')||'',claim=search.get('claim')||'';
  const [adding,setAdding]=useState(isUuid(initial)||isUuid(claim)),[cursor,setCursor]=useState<string>();
  const query=useReceiptsQuery({...scope,cursor});const close=()=>{setAdding(false);setSearch({},{replace:true});};
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  return <><PageHeading>Freelance receipts</PageHeading>{area.status==='ACTIVE' && (adding?<ReceiptEditor scope={scope} area={area} invoice={isUuid(initial)?initial:undefined} claim={isUuid(claim)?claim:undefined} close={close}/>:<Button onClick={()=>setAdding(true)}>Record or link a receipt</Button>)}
    {!adding && (!query.currentData?<p role="status">Loading receipts…</p>:<>{!query.currentData.items.length?<p>No receipts recorded.</p>:<ul>{query.currentData.items.map(r=><li key={r.eventId}>
      <Link to={`/w/${scope.workspaceId}/receipts/${r.eventId}`}>{r.title} · {formatDate(r.date)}</Link> · Cash {formatMoney(r.cashAmount)} · Unallocated {formatMoney(r.advance)}</li>)}</ul>}
      <Pages cursor={cursor} next={query.currentData.nextCursor} set={setCursor}/></>)}</>;
}
