import { expect,test } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const uuid=(n:number)=>'00000000-0000-4000-8000-'+String(n).padStart(12,'0');
const w=uuid(2),client=uuid(3),cost=uuid(4),claim=uuid(5),base='/w/'+w;
async function fixture(context:BrowserContext){
  const state={status:'ACTIVE',stale:false,classification:{eventId:cost,nature:'OPERATING',businessUsePercent:'100.00',taxReview:'NEEDS_REVIEW',clientId:null,version:1},
    writes:[] as {method:string;path:string;body:Record<string,unknown>;etag?:string;none?:string}[],
    plan:{year:2026,yearStart:'2026-04-01',yearEnd:'2027-03-31',estimatedLiability:null as string|null,recordedWithholding:'500.00',recordedTaxPayments:'0.00',remainingPlanningAmount:null as string|null,notes:null,version:null as number|null,payments:[],plannedPayments:[] as object[],assumptions:['Planned amounts do not reduce the remaining estimate.']}};
  await context.route('http://localhost:8080/api/v1/**',async route=>{
    const req=route.request(),path=new URL(req.url()).pathname.replace('/api/v1','');
    const headers={'Access-Control-Allow-Origin':'http://127.0.0.1:4173','Access-Control-Allow-Credentials':'true','Access-Control-Allow-Headers':'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,If-None-Match,Idempotency-Key,X-User-Activity','Access-Control-Allow-Methods':'GET,POST,PATCH,PUT,DELETE,OPTIONS'};
    if(req.method()==='OPTIONS')return route.fulfill({status:204,headers});
    const area={id:w,name:'Business',kind:'FREELANCE',role:'OWNER',currency:'INR',timezone:'Asia/Kolkata',status:state.status,version:1};
    let data:unknown,status=200;
    if(req.method()!=='GET'){
      const body=req.postData()?req.postDataJSON():{};
      state.writes.push({method:req.method(),path,body,etag:req.headers()['if-match'],none:req.headers()['if-none-match']});
      if(state.stale){status=412;data={code:'STALE_VERSION'};}
      else if(path.endsWith('/business-classification')){state.classification={...state.classification,...body,version:2};data=state.classification;}
      else if(req.method()==='PUT'){Object.assign(state.plan,body,{version:2,remainingPlanningAmount:'19500.00'});data=state.plan;}
      else if(path.includes('/planned-payments')){state.plan.plannedPayments=[];status=204;}
      else if(path.endsWith('/receipts'))data={receipt:{eventId:uuid(9),version:1},history:[]};
      else data={id:claim,...body,version:1};
    }else if(path==='/auth/session')data={user:{id:uuid(1),displayName:'Taylor',emailVerified:true},authenticatedAt:new Date().toISOString(),idleExpiresAt:new Date(Date.now()+1800000).toISOString(),absoluteExpiresAt:new Date(Date.now()+86400000).toISOString()};
    else if(path==='/auth/csrf')data={token:'c'.repeat(32),headerName:'X-CSRF-TOKEN'};
    else if(path==='/service-info')data={apiVersion:'v1',supportedFrontendVersions:['0.18.0'],capabilities:['FREELANCE_RECEIVABLES','FREELANCE_BUSINESS']};
    else if(path==='/workspaces')data={items:[area]};
    else if(path==='/workspaces/'+w)data=area;
    else if(path.endsWith('/clients'))data={items:[{id:client,name:'Studio',archived:false,version:1}],nextCursor:null};
    else if(path.endsWith('/transactions'))data={items:[{id:cost,title:'Travel',date:'2026-11-10',amount:'1200.00',status:'POSTED',type:'EXPENSE'}],nextCursor:null};
    else if(path.endsWith('/business-classification'))data=state.classification;
    else if(path.includes('/business-history/'))data={items:[],beforeVersion:null};
    else if(path.endsWith('/reports/freelance'))data={metrics:[{code:'CONSUMPTION',label:'Operating business costs',amount:'600.00',definition:'Business portion',drillDown:base+'/transactions?reportMeasure=CONSUMPTION'}],assumptions:['Uses your classifications.']};
    else if(path.endsWith('/reimbursement-claims'))data={items:[{id:claim,clientId:client,clientName:'Studio',costEventId:cost,title:'Travel',expectedAmount:'1200.00',recovered:'0.00',outstanding:'1200.00',waived:false,status:'OPEN',notes:null,version:1}],nextCursor:null};
    else if(path.endsWith('/equipment'))data={items:[{id:uuid(8),purchaseEventId:cost,description:'Laptop',acquisitionDate:'2026-11-10',purchaseCost:'1200.00',businessUsePercent:'50.00',disposedDate:'2026-11-11',version:2}],nextCursor:null};
    else if(path.includes('/tax-plans/'))data=state.plan;
    else if(path.endsWith('/accounts'))data=[{id:uuid(6),name:'Bank',archived:false}];
    else if(path.endsWith('/invoices')||path.endsWith('/receipts'))data={items:[],nextCursor:null};
    else {status=404;data={code:'RESOURCE_NOT_FOUND'};}
    return route.fulfill({headers,status,...(status===204?{}:{json:data})});
  });return state;
}
test('classification edits preserve stale drafts and expose accessible report links',async({page,context})=>{
  const state=await fixture(context);
  await page.goto(base+'/business');await page.getByRole('combobox',{name:'Recorded cost',exact:true}).selectOption(cost);
  await page.getByRole('button',{name:'Edit classification'}).click();
  await page.getByLabel('Business use (%)').fill('50');await page.getByLabel('Reason',{exact:true}).fill('Shared personal use');
  state.stale=true;await page.getByRole('button',{name:'Save classification'}).click();
  await expect(page.getByRole('button',{name:'Discard draft and reload'})).toBeVisible();
  await expect(page.getByLabel('Business use (%)')).toHaveValue('50');expect(state.writes[0].etag).toBe('"1"');
  await page.getByRole('button',{name:'Discard draft and reload'}).click();
  await expect(page.getByRole('link',{name:'View operating business costs'})).toHaveAttribute('href',base+'/transactions?reportMeasure=CONSUMPTION');
  expect((await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
});
test('a missing tax estimate uses a creation precondition and planned deletion uses its version',async({page,context})=>{
  const state=await fixture(context);
  state.plan.plannedPayments=[{id:uuid(7),dueDate:'2027-03-01',amount:'1000.00',notes:null,completedPaymentId:null,version:3}];
  await page.goto(base+'/tax');await expect(page.getByText('Enter an annual estimate')).toHaveCount(2);
  await page.getByRole('button',{name:'Set annual estimate'}).click();
  await page.getByLabel('Estimated annual liability (INR)').fill('20000');
  await page.getByRole('button',{name:'Save annual estimate'}).click();
  await expect(page.getByRole('button',{name:'Set annual estimate'})).toBeVisible();
  expect(state.writes[0]).toMatchObject({method:'PUT',none:'*',body:{estimatedLiability:'20000.00'}});
  await page.getByRole('button',{name:/^Remove /}).click();await page.getByRole('button',{name:'Confirm removal'}).click();
  await expect(page.getByText('No planned dates.')).toBeVisible();
  expect(state.writes[1]).toMatchObject({method:'DELETE',etag:'"3"'});
  expect((await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21aa']).analyze()).violations).toEqual([]);
});
test('receipt recovery participates in the same cash limit as invoice allocation',async({page,context})=>{
  const state=await fixture(context);
  await page.goto(base+'/receipts?claim='+claim);
  await page.getByLabel('Receiving account').selectOption(uuid(6));
  await page.getByLabel('Cash received (INR)').fill('1000');
  await page.getByLabel('Payment title').fill('Client recovery');
  await page.getByLabel('Recovery allocated (INR)').fill('1200');
  await page.getByRole('button',{name:'Save receipt',exact:true}).click();
  await expect(page.getByRole('alert').filter({hasText:'Allocated cash must fit'})).toBeVisible();
  expect(state.writes).toHaveLength(0);
  await page.getByLabel('Recovery allocated (INR)').fill('600');
  await expect(page.getByText('Unallocated cash: ₹400.00')).toBeVisible();
});
test('equipment correction can clear disposal without changing its purchase',async({page,context})=>{
  const state=await fixture(context);
  await page.goto(base+'/equipment');await page.getByRole('button',{name:'Edit Laptop'}).click();
  await page.getByLabel('Disposed on (optional)').fill('');await page.getByLabel('Reason',{exact:true}).fill('Date entered in error');
  await page.getByRole('button',{name:'Save equipment'}).click();
  await expect.poll(()=>state.writes.length).toBe(1);
  expect(state.writes[0]).toMatchObject({method:'PATCH',etag:'"2"',body:{disposedDate:null,businessUsePercent:'50.00'}});
  expect(state.writes[0].body.purchaseEventId).toBeUndefined();
});
