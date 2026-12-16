import { useState } from 'react';
import { useBusinessHistoryQuery } from './businessApi';
import type { Scope } from '../accounts/ledgerApi';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';

export function BusinessHistory({scope,id}:{scope:Scope;id:string}){
  const [beforeVersion,setBefore]=useState<number>();
  const query=useBusinessHistoryQuery({...scope,id,beforeVersion});
  return <section><h3>Change history</h3>{query.error?<ErrorNotice error={query.error as ApiError}/>:!query.currentData?<p role="status">Loading changes…</p>:<>
    <ol>{query.currentData.items.map(c=><li key={c.version}>Revision {c.version} · {c.action.toLowerCase().replace(/_/g,' ')} · {new Date(c.recordedAt).toLocaleString()}
      {c.reason && <p>{c.reason}</p>}<details><summary>Recorded details</summary><pre style={{whiteSpace:'pre-wrap',overflowWrap:'anywhere'}}>{c.details}</pre></details></li>)}</ol>
    {query.currentData.beforeVersion && <Button onClick={()=>setBefore(query.currentData!.beforeVersion!)}>Older changes</Button>}
    {beforeVersion && <Button onClick={()=>setBefore(undefined)}>Latest changes</Button>}</>}</section>;
}
