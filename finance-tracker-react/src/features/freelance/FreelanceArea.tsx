import { useState } from 'react';
import type { ReactNode } from 'react';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { useClientsQuery } from './freelanceApi';

export function FreelanceArea({children}:{children:(scope:Scope, area:Workspace)=>ReactNode}) {
  return <FinanceArea>{(scope,area)=>area.kind === 'FREELANCE' && area.role === 'OWNER'
    ? <div key={scope.actorId+scope.workspaceId}>{children(scope,area)}</div> : <PageHeading>Choose your freelance area</PageHeading>}</FinanceArea>;
}
export function Pages({cursor,next,set}:{cursor?:string;next?:string|null;set:(v?:string)=>void}) {
  return <>{next && <Button type="button" onClick={()=>set(next)}>Next page</Button>}{cursor && <Button type="button" onClick={()=>set(undefined)}>First page</Button>}</>;
}
export function ClientSelect({scope,name,optional=false,onChange,initialId=''}:{scope:Scope;name:string;initialId?:string;optional?:boolean;onChange?:(id:string)=>void}) {
  const [cursor,setCursor]=useState<string>();
  const [choice,setChoice]=useState({id:initialId,name:'Selected client'});
  const query=useClientsQuery({...scope,cursor,includeArchived:optional});
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  const items=query.currentData?.items ?? [];
  return <><label>Client<select name={name} required={!optional} value={choice.id} onChange={e=>{
    const id=e.target.value;setChoice({id,name:e.target.selectedOptions[0].text});onChange?.(id);
  }}><option value="">{optional?'All clients':'Choose a client'}</option>
    {choice.id && !items.some(c=>c.id===choice.id) && <option value={choice.id}>{choice.name}</option>}
    {items.map(c=><option value={c.id} key={c.id}>{c.name}{c.archived?' (archived)':''}</option>)}</select></label>
    <Pages cursor={cursor} next={query.currentData?.nextCursor} set={setCursor}/></>;
}
