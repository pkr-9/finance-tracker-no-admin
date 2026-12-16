import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FreelanceArea, Pages } from './FreelanceArea';
import { input } from './formInput';
import { useClientsQuery } from './freelanceApi';
import type { Client } from './freelanceApi';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';

export function Component(){return <FreelanceArea>{(scope,area)=><Clients scope={scope} writable={area.status==='ACTIVE'}/>}</FreelanceArea>;}
function Clients({scope,writable}:{scope:Scope;writable:boolean}){
  const [cursor,setCursor]=useState<string>(),[q,setQ]=useState(''),[archived,setArchived]=useState(false);
  const [draft,setDraft]=useState<Client|'new'>(),[pending,setPending]=useState(false);
  const query=useClientsQuery({...scope,cursor,q,includeArchived:archived});
  if(query.error)return <ErrorNotice error={query.error as ApiError}/>;
  const base=`/workspaces/${scope.workspaceId}/clients`;
  const edit=draft && draft!=='new'?draft:undefined;
  return <><PageHeading>Clients</PageHeading>
    {!draft && <><TextField label="Search clients" type="search" value={q} maxLength={100} onChange={e=>{setQ(e.target.value);setCursor(undefined);}}/>
      <label><input type="checkbox" checked={archived} onChange={e=>{setArchived(e.target.checked);setCursor(undefined);}}/> Include archived clients</label>
      {writable && <Button onClick={()=>setDraft('new')}>Add client</Button>}
      {!query.currentData?<p role="status">Loading clients…</p>:!query.currentData.items.length?<p>No matching clients.</p>:<ul>{query.currentData.items.map(c=><li key={c.id}>
        <Link to={`/w/${scope.workspaceId}/invoices?clientId=${c.id}`}>{c.name}</Link> · <Link to={`/w/${scope.workspaceId}/transactions?clientId=${c.id}`}>Transactions for {c.name}</Link> {c.archived && '(archived)'} {writable && <Button onClick={()=>setDraft(c)}>Edit {c.name}</Button>}</li>)}</ul>}
      <Pages cursor={cursor} next={query.currentData?.nextCursor} set={setCursor}/></>}
    {draft && <><h2>{edit?'Edit client':'Add client'}</h2><FinanceForm scope={scope} path={edit?base+'/'+edit.id:base} patch={!!edit} version={edit?.version}
      label="Save client" onPendingChange={setPending} onSuccess={()=>setDraft(undefined)} onReload={()=>{setDraft(undefined);void query.refetch();}}
      body={d=>({name:input(d,'name'),email:input(d,'email')||null,notes:input(d,'notes')||null,...(edit?{archived:d.has('archived')}:{})})}>
      <TextField name="name" label="Client name" required maxLength={100} defaultValue={edit?.name}/>
      <TextField name="email" label="Contact email (optional)" type="email" maxLength={254} defaultValue={edit?.email ?? ''}/>
      <TextField name="notes" label="Private notes (optional)" maxLength={2000} defaultValue={edit?.notes ?? ''}/>
      {edit && <label><input name="archived" type="checkbox" defaultChecked={edit.archived}/> Archive this client. Existing invoices stay available.</label>}
    </FinanceForm><Button disabled={pending} onClick={()=>setDraft(undefined)}>Cancel</Button></>}
  </>;
}
