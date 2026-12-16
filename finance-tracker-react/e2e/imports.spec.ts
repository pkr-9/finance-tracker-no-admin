import { expect,test } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const uuid=(n:number)=>'00000000-0000-4000-8000-'+String(n).padStart(12,'0');
const w=uuid(2),id=uuid(3),account=uuid(4),category=uuid(5),event=uuid(6),base='/w/'+w+'/imports';
async function fixture(context:BrowserContext){
  const job={id,workspaceId:w,accountId:account,status:'READY',totalRows:1,validRows:1,needsReviewRows:0,skippedRows:0,linkedRows:0,importedRows:0,failedRows:0,processedRows:0,cancelledRows:0,toImport:1,toSkip:0,toLink:0,expiresAt:new Date(Date.now()+86400000).toISOString(),previewExpired:false,duplicateFile:false,headers:['date','title','amount'],delimiter:'COMMA',mapping:null,errors:[],version:3};
  const state={job,stale:false,deny:false,uploadFailure:false,rowsFailure:false,detailReads:0,kind:'PERSONAL',role:'OWNER',
    writes:[] as {path:string;body:Record<string,unknown>;key?:string;etag?:string;raw:string}[],
    row:{rowNumber:1,cells:['2024-02-01','=HYPERLINK("untrusted")','-20'],values:{date:'2024-02-01',type:'EXPENSE',amount:'20.00',title:'Groceries',categoryId:category,transferAccountId:null,household:null},fingerprint:'f'.repeat(64),errors:[] as string[],candidates:[],decision:'IMPORT',existingEventId:null,existingVersion:null,outcome:null as string|null,eventId:null as string|null,undoOutcome:null,outcomeCode:null}};
  await context.route('http://localhost:8080/api/v1/**',async route=>{
    const request=route.request(),path=new URL(request.url()).pathname.replace('/api/v1','');
    const headers={'Access-Control-Allow-Origin':'http://127.0.0.1:4173','Access-Control-Allow-Credentials':'true','Access-Control-Allow-Headers':'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity','Access-Control-Allow-Methods':'GET,POST,PATCH,PUT,OPTIONS'};
    if(request.method()==='OPTIONS')return route.fulfill({status:204,headers});
    const area={id:w,name:'My finances',kind:state.kind,role:state.role,currency:'INR',timezone:'Asia/Kolkata',status:'ACTIVE',version:1};let data:unknown,status=200;
    if(request.method()!=='GET'){
      const raw=request.postData()??'',body=request.headers()['content-type']?.includes('application/json')?request.postDataJSON() as Record<string,unknown>:{};
      state.writes.push({path,body,raw,key:request.headers()['idempotency-key'],etag:request.headers()['if-match']});
      if(state.stale){status=412;data={code:'STALE_VERSION'};}
      else if(path.endsWith('/imports')){if(state.uploadFailure)return route.abort('failed');state.job.status='UPLOADED';data=state.job;status=202;}
      else if(path.endsWith('/mapping')){state.job.status='READY';state.job.version++;data=state.job;status=202;}
      else if(path.endsWith('/decisions')){state.job.status='READY';state.row.decision='SKIP';state.job.toImport=0;state.job.toSkip=1;state.job.version++;data=state.job;}
      else if(path.endsWith('/commit')){state.job.status='COMPLETED';state.job.importedRows=1;state.job.processedRows=1;state.job.version++;state.row.outcome='IMPORTED';state.row.eventId=event;data=state.job;status=202;}
      else if(path.endsWith('/undo-preview'))data={version:state.job.version,items:[{eventId:event,rowNumber:1,eligible:false,blockers:['IMPORTED_RECORD_CHANGED'],outcome:null}]};
      else if(path.endsWith('/cancellation')){state.job.status='CANCELLED';data=state.job;}
      else data={};
    }else if(path==='/auth/session')data={user:{id:uuid(1),displayName:'Taylor',emailVerified:true},authenticatedAt:new Date().toISOString(),idleExpiresAt:new Date(Date.now()+1800000).toISOString(),absoluteExpiresAt:new Date(Date.now()+86400000).toISOString()};
    else if(path==='/auth/csrf')data={token:'c'.repeat(32),headerName:'X-CSRF-TOKEN'};
    else if(path==='/service-info')data={apiVersion:'v1',supportedFrontendVersions:['0.18.0'],capabilities:['IMPORTS']};
    else if(path==='/workspaces')data={items:[area]};
    else if(path==='/workspaces/'+w)data=area;
    else if(path.endsWith('/accounts'))data=[{id:account,name:'Everyday bank',archived:false},{id:uuid(7),name:'Savings',archived:false}];
    else if(path.endsWith('/categories'))data=[{id:category,name:'Groceries',applicableTo:'EXPENSE',archived:false}];
    else if(path.endsWith('/imports'))data={items:[state.job],nextCursor:null};
    else if(path.endsWith('/imports/'+id)){state.detailReads++;if(state.deny){status=403;data={code:'OWNER_REQUIRED'};}else data=state.job;}
    else if(path.endsWith('/rows')){if(state.rowsFailure)return route.abort('failed');data={items:[state.job.previewExpired?{...state.row,cells:[],values:null}:state.row],nextCursor:null,previewExpired:state.job.previewExpired};}
    else if(path.endsWith('/members'))data={adults:[{participantId:uuid(8),displayName:'Taylor',userId:uuid(1)}],dependents:[]};
    else if(path.endsWith('/transactions'))data={items:[],nextCursor:null};
    else {status=404;data={code:'RESOURCE_NOT_FOUND'};}
    return route.fulfill({headers,status,json:data});
  });return state;
}
test('uploads with a retained command after uncertain result and maps explicitly',async({page,context})=>{
  const state=await fixture(context);await page.goto(base);await page.getByLabel('Destination account').selectOption(account);
  await page.getByLabel('CSV file').setInputFiles({name:'statement.csv',mimeType:'text/csv',buffer:Buffer.from('date,title,amount\n2024-02-01,Food,-20')});
  state.uploadFailure=true;await page.getByRole('button',{name:'Upload and map columns'}).click();await expect(page.getByRole('button',{name:'Retry upload'})).toBeVisible();
  state.uploadFailure=false;await page.getByRole('button',{name:'Retry upload'}).click();await expect(page.getByRole('heading',{name:'Review your import'})).toBeVisible();
  expect(state.writes[0].key).toBe(state.writes[1].key);expect(state.writes[1].raw).toContain('Food,-20');
  await page.getByRole('button',{name:'Map columns',exact:true}).click();await page.getByLabel('Amount interpretation').selectOption('SIGNED');await page.getByLabel('Default expense category').selectOption(category);
  await page.getByRole('button',{name:'Build review preview'}).click();await expect(page.getByRole('heading',{name:'Confirm the import'})).toBeVisible();
  expect(state.writes[2]).toMatchObject({etag:'"3"',body:{columns:{amountMode:'SIGNED',dateColumn:0,amountColumn:2},expenseCategoryId:category}});
});
test('retains a stale row draft and warns before navigation',async({page,context})=>{
  const state=await fixture(context);await page.goto(base+'/'+id);await page.getByRole('button',{name:'Review row 1',exact:true}).click();await page.getByLabel('Title',{exact:true}).fill('Corrected groceries');
  state.stale=true;await page.getByRole('button',{name:'Save row decision'}).click();await expect(page.getByRole('button',{name:'Discard draft and reload'})).toBeVisible();await expect(page.getByLabel('Title',{exact:true})).toHaveValue('Corrected groceries');
  await page.getByRole('link',{name:'All imports'}).click();await expect(page.getByText('Leave this page and discard your unsaved import changes?')).toBeVisible();await page.getByRole('button',{name:'Keep editing'}).click();
  expect(state.writes[0].etag).toBe('"3"');await page.getByRole('button',{name:'Discard draft and reload'}).click();await expect(page.getByRole('button',{name:'Review row 1',exact:true})).toBeVisible();
});
test('requires confirmation, renders raw text safely and exposes saved links accessibly',async({page,context})=>{
  const state=await fixture(context);await page.goto(base+'/'+id);await page.getByText('Original cells',{exact:true}).click();await expect(page.getByText('=HYPERLINK("untrusted")',{exact:true})).toBeVisible();
  await page.getByRole('button',{name:'Confirm and import'}).click();expect(state.writes).toHaveLength(0);
  await page.getByLabel('I reviewed the account, signs, dates, categories and row decisions.').check();await page.getByRole('button',{name:'Confirm and import'}).click();
  await expect(page.getByRole('link',{name:'View saved transaction for row 1'})).toBeVisible();expect(state.writes[0]).toMatchObject({etag:'"3"',body:{acknowledgedCounts:{import:1,skip:0,link:0}}});expect(state.writes[0].key).toBeTruthy();
  expect((await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21aa']).analyze()).violations).toEqual([]);expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
});
test('expired preview keeps saved results and reports blocked undo',async({page,context})=>{
  const state=await fixture(context);Object.assign(state.job,{status:'COMPLETED',previewExpired:true,importedRows:1,processedRows:1});Object.assign(state.row,{outcome:'IMPORTED',eventId:event});await page.goto(base+'/'+id);
  await expect(page.getByText('The temporary file and preview have expired. Saved transaction links and eligible undo remain available.')).toBeVisible();await expect(page.getByText('Original cells',{exact:true})).toHaveCount(0);
  await page.getByRole('button',{name:'Check undo eligibility'}).click();await expect(page.getByText(/This record was changed or voided after import/)).toBeVisible();await expect(page.getByRole('checkbox',{name:'Undo row 1'})).toHaveCount(0);
});
test('shared purchases require explicit beneficiaries and transfer review has no automatic match',async({page,context})=>{
  const state=await fixture(context);state.kind='HOUSEHOLD';state.row.decision='REVIEW';state.row.errors=['HOUSEHOLD_SPLIT_REQUIRED'];state.job.status='REVIEW_REQUIRED';await page.goto(base+'/'+id);await page.getByRole('button',{name:'Review row 1',exact:true}).click();
  await expect(page.getByLabel('Shared title')).toHaveValue('Groceries');await expect(page.getByText('Who consumed it',{exact:true})).toBeVisible();await page.getByRole('button',{name:'Add beneficiary'}).click();await expect(page.getByRole('combobox',{name:'Beneficiary 1',exact:true})).toHaveValue('');
  await page.getByLabel('Record as').selectOption('transfer');await expect(page.getByLabel('Other account')).toHaveValue('');await expect(page.getByText(/One transfer records both account sides/)).toBeVisible();expect(state.writes).toHaveLength(0);
});
test('owner denial stops background polling',async({page,context})=>{
  const state=await fixture(context);state.job.status='COMMITTING';state.job.expiresAt=new Date(Date.now()+4500).toISOString();await page.goto(base+'/'+id);await expect(page.getByText('Processing 0 of 1.',{exact:false})).toBeVisible();state.deny=true;
  await expect(page.getByRole('alert')).toBeVisible();const count=state.detailReads;await page.waitForTimeout(2500);expect(state.detailReads).toBe(count);
});
test('an open review refreshes and hides raw cells when its preview expires',async({page,context})=>{
  const now=Date.now();await page.clock.install({time:new Date(now)});
  const state=await fixture(context);state.job.expiresAt=new Date(now+601000).toISOString();await page.goto(base+'/'+id);
  await expect(page.getByText('Original cells',{exact:true})).toBeVisible();state.job.previewExpired=true;state.job.status='EXPIRED';state.job.version++;
  await page.clock.fastForward(602000);
  await expect(page.getByText('The temporary file and preview have expired. Saved transaction links and eligible undo remain available.')).toBeVisible({timeout:15000});
  await expect(page.getByText('Original cells',{exact:true})).toHaveCount(0);
});
test('expiry closes a private row draft even when its row refresh fails',async({page,context})=>{
  const now=Date.now();await page.clock.install({time:new Date(now)});
  const state=await fixture(context);state.job.expiresAt=new Date(now+601000).toISOString();await page.goto(base+'/'+id);
  await page.getByRole('button',{name:'Review row 1',exact:true}).click();await expect(page.getByLabel('Title',{exact:true})).toHaveValue('Groceries');
  state.rowsFailure=true;state.job.previewExpired=true;state.job.status='EXPIRED';state.job.version++;
  await page.clock.fastForward(602000);
  await expect(page.getByText('The temporary file and preview have expired. Saved transaction links and eligible undo remain available.')).toBeVisible({timeout:15000});
  await expect(page.getByLabel('Title',{exact:true})).toHaveCount(0);await expect(page.getByText('Original cells',{exact:true})).toHaveCount(0);
  await expect(page.getByRole('heading',{name:/Groceries/})).toHaveCount(0);
});
