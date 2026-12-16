import { useEffect,useRef,useState } from 'react';
import { useDispatch } from 'react-redux';
import { Link,useParams } from 'react-router-dom';
import { baseApi } from '../../api/baseApi';
import { actorTag,workspaceTag } from '../../api/tags';
import { FinanceArea } from '../accounts/FinanceArea';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { useImportDetailQuery,useImportRowsQuery,useImportUndoPreviewMutation } from './importApi';
import type { ImportView,ImportRow } from './importApi';
import { explain } from './importValues';
import { MappingForm } from './MappingForm';
import { RowEditor } from './RowEditor';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { TextField } from '../../shared/ui/TextField';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { isUuid } from '../../api/errors';
import { formatMoney } from '../../shared/money';
import { Pages } from '../freelance/FreelanceArea';
import { useAccountsQuery } from '../accounts/ledgerApi';
const active=new Set(['VALIDATING','COMMITTING','UNDOING']);
export function Component(){const {id=''}=useParams();return <FinanceArea>{(scope,area)=>area.role==='OWNER'&&isUuid(id)?<ImportDetail key={scope.actorId+scope.workspaceId+id} scope={scope} area={area} id={id}/>:<PageHeading>Import unavailable</PageHeading>}</FinanceArea>;}
function ImportDetail({scope,area,id}:{scope:Scope;area:Workspace;id:string}){
  const query=useImportDetailQuery({...scope,id});const dispatch=useDispatch();const [cursor,setCursor]=useState<string>();const [filter,setFilter]=useState('');const rows=useImportRowsQuery({...scope,id,cursor,status:filter||undefined},{skip:!query.currentData||query.currentData.status==='UPLOADING'});
  const [edit,setEdit]=useState<{row:ImportRow;job:ImportView}>();const [mapping,setMapping]=useState<ImportView>();const [undo,result]=useImportUndoPreviewMutation();
  const [undoCursor,setUndoCursor]=useState<string>();const checkUndo=(cursor?:string)=>{setUndoCursor(cursor);void undo({...scope,id,cursor});};
  const accounts=useAccountsQuery({...scope,includeArchived:true});
  const refetchJob=query.refetch;const refetchRows=rows.refetch;
  const job=query.currentData;const error=query.error as ApiError|undefined;const started=useRef(0);const observed=useRef('');
  const running=!!job&&active.has(job.status)&&![401,403,404].includes(error?.status??0);
  useEffect(()=>{
    if(!job||job.previewExpired||[401,403,404].includes(error?.status??0))return;
    const timer=setTimeout(()=>{void refetchJob();if(job.status!=='UPLOADING')void refetchRows();},Math.max(1000,new Date(job.expiresAt).getTime()-Date.now()+50));
    return()=>clearTimeout(timer);
  },[job,refetchJob,refetchRows,error?.status]);
  useEffect(()=>{
    if(!running)return;let stopped=false;let timer:ReturnType<typeof setTimeout>;if(!started.current)started.current=Date.now();
    const poll=async()=>{if(stopped||document.hidden)return;await refetchJob();if(!stopped)schedule();};
    const schedule=()=>{clearTimeout(timer);if(!document.hidden)timer=setTimeout(()=>{void poll();},Math.max(Date.now()-started.current<30000?2000:5000,(error?.retryAt??0)-Date.now()));};
    const visibility=()=>{clearTimeout(timer);if(!document.hidden)void poll();};document.addEventListener('visibilitychange',visibility);schedule();
    return()=>{stopped=true;clearTimeout(timer);document.removeEventListener('visibilitychange',visibility);};
  },[running,refetchJob,error?.retryAt]);
  useEffect(()=>{if(!job)return;const current=job.status+':'+job.processedRows+':'+job.version;if(observed.current&&observed.current!==current){dispatch(baseApi.util.invalidateTags([actorTag(scope.actorId,'Reports'),...(['Accounts','Transactions','Reports','Budgets','Household','Invoices','Rules'] as const).map(resource=>workspaceTag(scope.actorId,scope.workspaceId,resource))]));void refetchRows();}observed.current=current;},[job,dispatch,scope.actorId,scope.workspaceId,refetchRows]);
  const reload=()=>{setEdit(undefined);setMapping(undefined);setCursor(undefined);result.reset();void refetchJob();if(job?.status!=='UPLOADING')void refetchRows();};
  if(error)return <ErrorNotice error={error} retry={()=>{void query.refetch();}}/>;if(!job)return <p role="status">Loading import…</p>;
  const editable=['READY','REVIEW_REQUIRED','UPLOADED'].includes(job.status)&&!job.previewExpired&&area.status==='ACTIVE';const terminal=['COMPLETED','PARTIAL','FAILED','CANCELLED','EXPIRED'].includes(job.status);
  const path=`/workspaces/${scope.workspaceId}/imports/${id}`;
  return <><PageHeading>Review your import</PageHeading><p><strong>{area.name}</strong> · {job.status.toLowerCase().replace(/_/g,' ')}</p><Link to={`/w/${scope.workspaceId}/imports`}>All imports</Link>
    <p>Destination account: <strong>{accounts.currentData?.find(account=>account.id===job.accountId)?.name??'Loading account…'}</strong></p>
    <p role="status">{job.totalRows} rows · {job.importedRows} imported · {job.linkedRows} linked · {job.skippedRows} skipped · {job.failedRows} failed · {job.cancelledRows} cancelled</p>
    {running&&<p>Processing {job.processedRows} of {job.totalRows}. You can leave and return to these saved results.</p>}
    {job.previewExpired?<p>The temporary file and preview have expired. Saved transaction links and eligible undo remain available.</p>:<p>Preview expires {new Date(job.expiresAt).toLocaleString()}.</p>}
    {job.duplicateFile&&<p className="notice">This file was uploaded before. Compare the rows carefully; legitimate repeated payments can still be imported explicitly.</p>}
    {job.errors.map(code=><p role="alert" key={code}>{explain(code)}</p>)}
    {job.status==='UPLOADING'&&<p>The upload did not finish. Return to the upload page with the original request or cancel this import and upload it again.</p>}
    {editable&&(mapping?<MappingForm scope={scope} job={mapping} onSaved={reload}/>:!edit&&<Button onClick={()=>setMapping(job)}>{job.status==='UPLOADED'?'Map columns':'Change mapping and rebuild preview'}</Button>)}
    {editable&&edit?<RowEditor scope={scope} area={area} job={edit.job} row={edit.row} onClose={reload}/>:<>
      <label>Show rows<select value={filter} onChange={e=>{setFilter(e.target.value);setCursor(undefined);}}><option value="">All rows</option>{(terminal?["IMPORTED","LINKED","SKIPPED","FAILED","CANCELLED"]:["REVIEW","IMPORT","LINK","SKIP"]).map(value=><option key={value} value={value}>{value.toLowerCase().replace(/_/g," ")}</option>)}</select></label>{rows.error?<ErrorNotice error={rows.error as ApiError} retry={()=>{setCursor(undefined);void rows.refetch();}}/>:rows.currentData&&<><ul className="area-cards">{rows.currentData.items.map(row=><li key={row.rowNumber}><h2>Row {row.rowNumber}{!job.previewExpired&&row.values?' · '+row.values.title:''}</h2>
        {!job.previewExpired&&row.values&&<p>{row.values.date} · {row.values.type==='INCOME'?'Received':'Paid'} {formatMoney(row.values.amount)}{row.values.transferAccountId?' · Transfer':''}</p>}
        <p>{row.outcome?row.outcome.toLowerCase():row.decision==='REVIEW'?'Needs review':row.decision?.toLowerCase()??'Awaiting review'}{row.undoOutcome?' · Undo: '+row.undoOutcome.toLowerCase():''}</p>
        {row.errors.map(code=><p key={code}>{explain(code)}</p>)}{row.outcomeCode&&<p>{explain(row.outcomeCode)}</p>}
        {!job.previewExpired&&row.cells.length>0&&<details><summary>Original cells</summary><dl>{row.cells.map((cell,i)=><div key={i}><dt>{job.headers[i]??'Extra column'}</dt><dd style={{overflowWrap:'anywhere',whiteSpace:'pre-wrap'}}>{cell||'(empty)'}</dd></div>)}</dl></details>}
        {!job.previewExpired&&row.candidates.length>0&&<details><summary>Similar recorded entries</summary><ul>{row.candidates.map((candidate,i)=><li key={candidate.eventId+':'+i}><Link to={`/w/${scope.workspaceId}/transactions/${candidate.eventId}`}>{candidate.date} · {formatMoney(candidate.amount)} · {candidate.reason==='POSSIBLE_TRANSFER'?'Possible transfer':'Possible duplicate'}</Link></li>)}</ul></details>}
        {row.eventId&&<Link to={`/w/${scope.workspaceId}/transactions/${row.eventId}`}>View saved transaction for row {row.rowNumber}</Link>}
        {editable&&!mapping&&job.status!=='UPLOADED'&&<Button onClick={()=>setEdit({row,job})}>Review row {row.rowNumber}</Button>}
      </li>)}</ul><Pages cursor={cursor} next={rows.currentData.nextCursor} set={setCursor}/></>}
      {job.status==='READY'&&area.status==='ACTIVE'&&!mapping&&<section><h2>Confirm the import</h2><p>Create {job.toImport} new entries, skip {job.toSkip} rows, and link {job.toLink} existing entries. Transfers create both account sides once. Imported rows remain saved if a later row fails or you cancel.</p>
        <FinanceForm scope={scope} path={path+'/commit'} version={job.version} label="Confirm and import" body={()=>({acknowledgedCounts:{import:job.toImport,skip:job.toSkip,link:job.toLink}})} onSuccess={reload} onReload={reload}><label><input type="checkbox" required/> I reviewed the account, signs, dates, categories and row decisions.</label></FinanceForm>
      </section>}
    </>}
    {!terminal&&job.status!=='UNDOING'&&area.status==='ACTIVE'&&!edit&&<FinanceForm scope={scope} path={path+'/cancellation'} version={job.version} label="Cancel remaining import" body={()=>({})} onSuccess={reload} onReload={reload}><p>Cancellation stops after the in-flight row. Already saved entries are retained.</p><label><input type="checkbox" required/> Stop the remaining rows.</label></FinanceForm>}
    {terminal&&job.importedRows>0&&area.status==='ACTIVE'&&<section><h2>Undo imported entries</h2><p>Only unchanged entries created by this import are eligible. Linked existing transactions are left as they are.</p><Button pending={result.isLoading} onClick={()=>{checkUndo();}}>Check undo eligibility</Button>{result.error&&<ErrorNotice error={result.error as ApiError}/>}
      {result.data&&<FinanceForm key={undoCursor??"first"} scope={scope} path={path+'/undo'} version={result.data.version} label="Undo selected entries" explainValidation body={data=>{const eventIds=data.getAll('eventIds');if(!eventIds.length)throw new Error('Select at least one eligible entry on this page.');return {eventIds,reason:String(data.get('reason'))};}} onSuccess={reload} onReload={reload}>
        <p>Select entries on this page. Each request can undo up to 100 entries.</p><ul>{result.data.items.map(item=><li key={item.eventId}>{item.eligible?<label><input type="checkbox" name="eventIds" value={item.eventId}/> Undo row {item.rowNumber}</label>:<p>Row {item.rowNumber}: {item.blockers.map(explain).join(' ')}</p>}</li>)}</ul><TextField label="Reason for undo" name="reason" required maxLength={500}/><label><input type="checkbox" required/> Reverse the selected entries while retaining their history.</label>
      </FinanceForm>}
      <Pages cursor={undoCursor} next={result.data?.nextCursor} set={checkUndo}/>
    </section>}
  </>;
}
