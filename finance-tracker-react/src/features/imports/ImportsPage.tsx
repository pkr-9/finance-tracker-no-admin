import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link,useNavigate } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import { useAccountsQuery } from '../accounts/ledgerApi';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useImportsQuery,useUploadImportMutation } from './importApi';
import type { Delimiter } from './importApi';
import { checkFile } from './importValues';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { Pages } from '../freelance/FreelanceArea';
import templateUrl from './template.csv?url';
export function Component(){return <FinanceArea>{(scope,area)=>area.role==='OWNER'?<Imports key={scope.actorId+scope.workspaceId} scope={scope} area={area}/>:<PageHeading>Only the area owner can import statements</PageHeading>}</FinanceArea>;}
function Imports({scope,area}:{scope:Scope;area:Workspace}){
  const [cursor,setCursor]=useState<string>();const list=useImportsQuery({...scope,cursor});const accounts=useAccountsQuery({...scope,includeArchived:false});
  const [upload,result]=useUploadImportMutation();const [snapshot,setSnapshot]=useState<{file:File;accountId:string;delimiter:Delimiter;key:string}>();const [message,setMessage]=useState('');const [checking,setChecking]=useState(false);const navigate=useNavigate();
  const error=result.error as ApiError|undefined;const frozen=Boolean(snapshot&&error?.saveStatus==='unknown');
  async function submit(event:FormEvent<HTMLFormElement>){event.preventDefault();if(result.isLoading||checking)return;setMessage('');let request=snapshot;
    if(!frozen){const data=new FormData(event.currentTarget);const file=data.get('file');if(!(file instanceof File))return;setChecking(true);try{await checkFile(file);}catch(problem){setMessage(problem instanceof Error?problem.message:'The file could not be read.');return;}finally{setChecking(false);}request={file,accountId:String(data.get('accountId')),delimiter:String(data.get('delimiter')) as Delimiter,key:crypto.randomUUID()};setSnapshot(request);}
    try{const saved=await upload({...scope,...request!}).unwrap();setSnapshot(undefined);navigate(`/w/${scope.workspaceId}/imports/${saved.id}`);}catch(failure){if((failure as ApiError).saveStatus!=='unknown')setSnapshot(undefined);}
  }
  return <><PageHeading>Import a CSV statement</PageHeading><p>Destination: <strong>{area.name}</strong>. Review every interpretation before saving financial records.</p><p>UTF-8 CSV, up to 5 MiB and 2,000 data rows. The file and preview expire 24 hours after upload. Saved results and eligible undo remain available.</p><p><a href={templateUrl} download="finance-import-template.csv">Download the generic CSV template</a>. It uses YYYY-MM-DD dates, positive amounts, and INCOME or EXPENSE in the type column.</p>
    {area.status==='ACTIVE'&&<form className="area-form" onSubmit={event=>{void submit(event);}}><fieldset disabled={result.isLoading||checking||frozen}><legend>Choose a destination and file</legend>
      {accounts.error&&<ErrorNotice error={accounts.error as ApiError}/>}<label>Destination account<select name="accountId" required defaultValue=""><option value="" disabled>Choose an account</option>{accounts.currentData?.map(a=><option key={a.id} value={a.id}>{a.name}</option>)}</select></label>
      <label>Column separator<select name="delimiter" defaultValue="COMMA"><option value="COMMA">Comma (,)</option><option value="SEMICOLON">Semicolon (;)</option><option value="TAB">Tab</option></select></label>
      <label>CSV file<input type="file" name="file" accept=".csv,text/csv" required/></label></fieldset>
      {message&&<p role="alert">{message}</p>}{error&&<ErrorNotice error={error}/>}<p>No transactions are created by uploading.</p>{frozen&&<p>The upload result is unconfirmed. Retry with the same file and destination to recover it safely.</p>}
      <Button type="submit" pending={result.isLoading||checking}>{frozen?'Retry upload':'Upload and map columns'}</Button></form>}
    <h2>Import history</h2>{list.error?<ErrorNotice error={list.error as ApiError}/>:!list.currentData?<p role="status">Loading imports…</p>:<><ul className="area-cards">{list.currentData.items.map(job=><li key={job.id}><Link to={`/w/${scope.workspaceId}/imports/${job.id}`}>View import · {job.totalRows} rows · {job.status.toLowerCase().replace(/_/g,' ')}</Link><p>{job.importedRows} imported · {job.linkedRows} linked · {job.failedRows} failed{job.previewExpired?' · Preview expired':''}</p></li>)}</ul>{list.currentData.items.length===0&&<p>No statements imported yet.</p>}<Pages cursor={cursor} next={list.currentData.nextCursor} set={setCursor}/></>}
  </>;
}
