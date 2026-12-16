import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FreelanceArea,Pages } from './FreelanceArea';
import { BusinessHistory } from './BusinessHistory';
import { input } from './formInput';
import { RecordedCostSelect } from './RecordedCostSelect';
import { useEquipmentQuery } from './businessApi';
import type { Equipment } from './businessApi';
import { FinanceForm } from '../accounts/FinanceForm';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { moneyInput,formatMoney } from '../../shared/money';
import { workspaceToday,formatDate } from '../../shared/dates';
export function Component(){return <FreelanceArea>{(scope,area)=><EquipmentList scope={scope} area={area}/>}</FreelanceArea>;}
function EquipmentList({scope,area}:{scope:Scope;area:Workspace}){
  const [cursor,setCursor]=useState<string>(),[disposed,setDisposed]=useState(false),[pending,setPending]=useState(false);
  const [draft,setDraft]=useState<Equipment|'new'>();
  const query=useEquipmentQuery({...scope,cursor,includeDisposed:disposed});
  const edit=draft && draft!=='new'?draft:undefined,today=workspaceToday(area.timezone),home='/w/'+scope.workspaceId;
  const close=()=>{setDraft(undefined);void query.refetch();};
  return <><PageHeading>Equipment</PageHeading><p>Link equipment to its recorded purchase. Disposal records the date. Record sale proceeds separately in Transactions.</p>
    {draft?<><FinanceForm scope={scope} path={`/workspaces/${scope.workspaceId}/equipment`+(edit?'/'+edit.id:'')} patch={!!edit} version={edit?.version}
      label="Save equipment" onSuccess={close} onReload={close} onPendingChange={setPending}
      body={d=>({description:input(d,'description'),businessUsePercent:moneyInput(input(d,'percent'),{allowZero:true}),
        ...(edit?{disposedDate:input(d,'disposed')||null,reason:input(d,'reason')}:{purchaseEventId:input(d,'event'),acquisitionDate:input(d,'acquired')})})}>
      {!edit && <RecordedCostSelect scope={scope} today={today}/>}
      <TextField label="Description" name="description" required maxLength={200} defaultValue={edit?.description}/>
      {!edit && <TextField label="Acquired on" name="acquired" type="date" max={today} required defaultValue={today}/>}
      <TextField label="Business use (%)" name="percent" inputMode="decimal" required defaultValue={edit?.businessUsePercent??'100'}/>
      {edit && <><TextField label="Disposed on (optional)" name="disposed" type="date" max={today} min={edit.acquisitionDate} defaultValue={edit.disposedDate??''}/>
        <TextField label="Reason" name="reason" required maxLength={500}/></>}
    </FinanceForm>{edit && <BusinessHistory scope={scope} id={edit.id}/>}<Button disabled={pending} onClick={close}>Cancel</Button></>:<>
      {area.status==='ACTIVE' && <Button onClick={()=>setDraft('new')}>Add equipment</Button>}
      <label><input type="checkbox" checked={disposed} onChange={e=>{setDisposed(e.target.checked);setCursor(undefined);}}/> Include disposed equipment</label>
      {query.error?<ErrorNotice error={query.error as ApiError}/>:!query.currentData?<p role="status">Loading equipment…</p>:<>
        {!query.currentData.items.length && <p>No equipment on this page.</p>}<ul className="area-cards">{query.currentData.items.map(e=><li key={e.id}>
          <h2>{e.description}</h2><p>{formatMoney(e.purchaseCost)} · Business use {e.businessUsePercent}% · Acquired {formatDate(e.acquisitionDate)}{e.disposedDate && ' · Disposed '+formatDate(e.disposedDate)}</p>
          <Link to={home+'/transactions/'+e.purchaseEventId}>Purchase</Link>{area.status==='ACTIVE' && <Button onClick={()=>setDraft(e)}>Edit {e.description}</Button>}
        </li>)}</ul><Pages cursor={cursor} next={query.currentData.nextCursor} set={setCursor}/></>}</>}
    <p>Business-use shares are recorded for your review. Equipment values have no automatic depreciation calculation.</p>
  </>;
}
