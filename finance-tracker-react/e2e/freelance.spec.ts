import { expect,test } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const uuid=(n:number)=>'00000000-0000-4000-8000-'+String(n).padStart(12,'0');
const w=uuid(2),client=uuid(3),invoice=uuid(4),event=uuid(5),base='/w/'+w;
const initial={id:invoice,clientId:client,clientName:'Studio',reference:'INV-001',issuedDate:'2024-02-01',dueDate:'2024-03-01',total:'10000.00',
  adjustmentTotal:'0.00',cashAllocated:'0.00',withholdingAllocated:'0.00',outstanding:'10000.00',status:'OPEN',overdue:true,notes:null,version:1};
type Allocation={invoiceId:string;cashAmount:string;withholdingAmount:string;withholdingDate:string|null;reference:string|null};
async function fixture(context:BrowserContext){
  const state={lost:false,stale:false,version:1,status:'ACTIVE',invoice:{...initial},rows:[] as Allocation[],
    reads:[] as string[],writes:[] as {path:string;body:string|null;etag?:string;key?:string}[]};
  await context.route('http://localhost:8080/api/v1/**',async route=>{
    const req=route.request(),path=new URL(req.url()).pathname.replace('/api/v1','');
    const headers={'Access-Control-Allow-Origin':'http://127.0.0.1:4173','Access-Control-Allow-Credentials':'true','Access-Control-Allow-Headers':'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity','Access-Control-Allow-Methods':'GET,POST,PATCH,OPTIONS'};
    if(req.method()==='OPTIONS')return route.fulfill({status:204,headers});
    const area={id:w,name:'Business',kind:'FREELANCE',role:'OWNER',currency:'INR',timezone:'Asia/Kolkata',status:'ACTIVE',version:1};
    const receipt=()=>({receipt:{eventId:event,date:'2024-02-15',title:'Studio payment',cashAmount:'1200.00',allocatedCash:'0.00',withholding:'0.00',advance:'1200.00',status:'ACTIVE',version:state.version},
      history:[{version:state.version,recordedAt:'2024-02-15T12:00:00Z',reason:null,allocations:state.rows}],beforeRevision:null});
    let data:unknown,status=200;
    if(req.method()!=='GET'){
      state.writes.push({path,body:req.postData(),etag:req.headers()['if-match'],key:req.headers()['idempotency-key']});
      if(state.lost && state.writes.length===1)return route.abort();
      if(state.stale){status=412;data={code:'STALE_VERSION'};}
      else if(path.includes('/receipts')){state.rows=req.postDataJSON().invoiceAllocations;state.version++;data=receipt();}
      else data=state.invoice;
    }else{
      state.reads.push(path);
      if(path==='/auth/session')data={user:{id:uuid(1),displayName:'Taylor',emailVerified:true},authenticatedAt:new Date().toISOString(),idleExpiresAt:new Date(Date.now()+1800000).toISOString(),absoluteExpiresAt:new Date(Date.now()+86400000).toISOString()};
      else if(path==='/auth/csrf')data={token:'c'.repeat(32),headerName:'X-CSRF-TOKEN'};
      else if(path==='/service-info')data={apiVersion:'v1',supportedFrontendVersions:['0.18.0'],capabilities:['FREELANCE_RECEIVABLES']};
      else if(path==='/workspaces')data={items:[area]};
      else if(path==='/workspaces/'+w)data=area;
      else if(path.endsWith('/clients'))data={items:[{id:client,name:'Studio',archived:false,version:1}],nextCursor:null};
      else if(path.endsWith('/invoices'))data={items:[state.invoice],nextCursor:null};
      else if(path.endsWith('/invoices/'+invoice))data={invoice:state.invoice,changes:[],payments:[],beforeChange:null,nextPaymentCursor:null};
      else if(path.endsWith('/receipts'))data={items:[],nextCursor:null};
      else if(path.endsWith('/receipts/'+event))data=receipt();
      else if(path.endsWith('/transactions'))data={items:[{id:event,title:'Studio bank credit',date:'2024-02-15',amount:'1200.00',status:'POSTED',type:'INCOME'}],nextCursor:null};
      else if(path.endsWith('/accounts'))data=[{id:uuid(6),name:'Bank',archived:false}];
      else {status=404;data={code:'RESOURCE_NOT_FOUND'};}
    }
    await route.fulfill({headers,status,json:data});
  });return state;
}
test('noncash withholding captures no account and retries the original command',async({page,context})=>{
  const state=await fixture(context);state.lost=true;
  await page.goto(base+'/invoices/'+invoice);
  await page.getByRole('link',{name:'Record or link a receipt'}).click();
  await page.getByLabel('Payment source').selectOption('withholding');
  await expect(page.getByLabel('Receiving account')).toHaveCount(0);
  await page.getByLabel('Withholding (INR)',{exact:true}).fill('1000');
  await page.getByLabel('Withholding date',{exact:true}).fill('2024-02-15');
  await expect(page.getByText('Available to allocate:',{exact:false})).toBeVisible();
  await page.getByRole('button',{name:'Save receipt',exact:true}).click();
  await expect(page.getByLabel('Payment source')).toBeDisabled();
  await page.getByRole('button',{name:'Retry saved request'}).click();
  await expect(page).toHaveURL(new RegExp('/receipts/'+event+'$'));
  expect(state.writes).toHaveLength(2);expect(state.writes[0]).toEqual(state.writes[1]);
  const body=JSON.parse(state.writes[0].body!);
  expect(body.newReceipt).toBeUndefined();expect(body.existingEventId).toBeUndefined();
  expect(body.invoiceAllocations[0]).toMatchObject({invoiceId:invoice,withholdingAmount:'1000.00',cashAmount:'0.00',withholdingDate:'2024-02-15'});
});
test('existing credit shows the advance and rejects excess cash before saving',async({page,context})=>{
  const state=await fixture(context);
  await page.goto(base+'/receipts?invoice='+invoice);
  await page.getByLabel('Payment source').selectOption('existing');await page.getByRole('combobox',{name:'Recorded income',exact:true}).selectOption(event);
  await page.getByLabel('Cash applied (INR)').fill('1201');
  await page.getByRole('button',{name:'Save receipt',exact:true}).click();
  await expect(page.getByRole('alert').filter({hasText:'Allocated cash must fit'})).toBeVisible();expect(state.writes).toHaveLength(0);
  await page.getByLabel('Cash applied (INR)').fill('1000');await expect(page.getByText('Unallocated cash: ₹200.00')).toBeVisible();
  await page.getByRole('button',{name:'Save receipt',exact:true}).click();
  await expect(page.getByRole('heading',{name:'Allocation history'})).toBeVisible();
  const body=JSON.parse(state.writes[0].body!);expect(body.existingEventId).toBe(event);expect(body.newReceipt).toBeUndefined();
  expect((await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
});
test('allocation correction can be saved while the separate invoice balance read is pending',async({page,context})=>{
  const state=await fixture(context);
  state.rows=[{invoiceId:invoice,cashAmount:'1000.00',withholdingAmount:'100.00',withholdingDate:'2024-02-15',reference:null}];
  let finishRead!:()=>void;
  const gate=new Promise<void>(resolve=>{finishRead=resolve;});
  await context.route('http://localhost:8080/api/v1/workspaces/'+w+'/invoices/'+invoice+'*',async route=>{
    await gate;
    await route.fallback();
  });
  try {
    await page.goto(base+'/receipts/'+event);
    await page.getByRole('button',{name:'Replace allocations'}).click();
    await page.getByLabel('Withholding (INR)',{exact:true}).fill('50');
    await page.getByLabel('Reason for replacement').fill('Corrected certificate');
    await page.getByRole('button',{name:'Save allocation changes'}).click();
    await expect(page.getByText('Revision 2',{exact:true})).toBeVisible();
    expect(state.writes).toHaveLength(1);
    expect(state.writes[0].etag).toBe('"1"');
    expect(JSON.parse(state.writes[0].body!).invoiceAllocations[0].withholdingAmount).toBe('50.00');
  } finally { finishRead(); }
});

test('stale invoice changes preserve the draft until the owner reloads',async({page,context})=>{
  const state=await fixture(context);state.stale=true;await page.goto(base+'/invoices/'+invoice);
  await page.getByRole('button',{name:'Edit invoice',exact:true}).click();await page.getByLabel('Reference',{exact:true}).fill('Draft change');
  await page.getByLabel('Reason',{exact:true}).fill('Client correction');await page.getByRole('button',{name:'Save changes',exact:true}).click();
  await expect(page.getByLabel('Reference',{exact:true})).toHaveValue('Draft change');
  await expect(page.getByRole('button',{name:'Save changes',exact:true})).toBeDisabled();
  await page.getByRole('button',{name:'Discard draft and reload'}).click();await expect(page.getByRole('button',{name:'Edit invoice'})).toBeVisible();
  expect(state.writes[0].etag).toBe('"1"');
});
