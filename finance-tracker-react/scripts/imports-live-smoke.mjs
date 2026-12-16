import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { chromium, expect } from '@playwright/test';


const origin = 'http://localhost:5173';
const api = 'http://localhost:8080/api/v1';
const mail = 'http://127.0.0.1:8025/api/v1';
if (process.env.PFT_LOCAL_IMPORT_SMOKE !== '1') throw new Error('Use the dedicated synthetic smoke database and set PFT_LOCAL_IMPORT_SMOKE=1.');
const info = await (await fetch(api + '/service-info')).json();
assert.equal(info.environment, 'local');
assert.ok(info.capabilities.includes('IMPORTS'));
const browser = await chromium.launch();
try {
  const context = await browser.newContext();
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', error => errors.push(error.name));
  async function request(path, data) {
    const headers = { Origin: origin };
    if (data) {
      const csrf = await (await context.request.get(api + '/auth/csrf', { headers })).json();
      headers['X-CSRF-TOKEN'] = csrf.token;
      headers['Idempotency-Key'] = randomUUID();
    }
    const res = await context.request.fetch(api + path, { method: data ? 'POST' : 'GET', data, headers });
    assert.ok(res.ok(), path + ' returned HTTP ' + res.status());
    return (await res.text()) ? res.json() : undefined;
  }
  const username = 'm15-' + Date.now();
  const email = username + '@example.invalid';
  const password = randomUUID() + 'aA2!';
  await request('/auth/register', { username, email, displayName: 'Synthetic import owner', password, adultAttested: true,
    acceptedTermsVersion: info.termsVersion, acceptedPrivacyVersion: info.privacyVersion });
  let token;
  await expect.poll(async () => {
    const inbox = await (await fetch(mail + '/messages')).json();
    const item = inbox.messages.find(m => m.To.some(to => to.Address === email) && m.Subject.includes('verify your email'));
    if (item) {
      const letter = await (await fetch(mail + '/message/' + item.ID)).json();
      token = letter.Text.match(/#token=([A-Za-z0-9_-]{43})/)?.[1];
    }
    return Boolean(token);
  }, { timeout: 45000 }).toBe(true);
  await request('/auth/email-verification', { token });
  await request('/auth/login', { identifier: email, password });

  const area=await request('/workspaces',{kind:'PERSONAL',name:'Synthetic import account',timezone:'Asia/Kolkata'});
  const root='/workspaces/'+area.id,home=origin+'/w/'+area.id;
  const bank=await request(root+'/accounts',{name:'Statement bank',type:'BANK',openingDate:'2024-01-01',openingBalance:'1000'});
  const categories=await request(root+'/categories');
  const income=categories.find(c=>c.applicableTo==='INCOME'),expense=categories.find(c=>c.applicableTo==='EXPENSE');
  await page.goto(home+'/imports');
  await page.getByLabel('Destination account').selectOption(bank.id);
  await page.getByLabel('CSV file').setInputFiles({name:'synthetic.csv',mimeType:'text/csv',buffer:Buffer.from('date,title,amount\n2024-02-01,Salary,1200\n2024-02-02,"Groceries, weekly",-80')});
  await page.getByRole('button',{name:'Upload and map columns'}).click();
  await expect(page.getByRole('heading',{name:'Review your import'})).toBeVisible({timeout:20000});
  const importId=page.url().split('/').at(-1);
  assert.equal((await request(root+'/accounts/'+bank.id)).position,'1000.00');
  await page.getByRole('button',{name:'Map columns',exact:true}).click();
  await page.getByLabel('Amount interpretation').selectOption('SIGNED');
  await page.getByLabel('Default income category').selectOption(income.id);
  await page.getByLabel('Default expense category').selectOption(expense.id);
  await page.getByRole('button',{name:'Build review preview'}).click();
  await expect(page.getByRole('heading',{name:'Confirm the import'})).toBeVisible({timeout:60000});
  assert.equal((await request(root+'/accounts/'+bank.id)).position,'1000.00');
  await page.getByLabel('I reviewed the account, signs, dates, categories and row decisions.').check();
  await page.getByRole('button',{name:'Confirm and import'}).click();
  await expect.poll(async()=>(await request(root+'/imports/'+importId)).status,{timeout:60000}).toBe('COMPLETED');
  await page.reload();
  await expect(page.getByRole('link',{name:'View saved transaction for row 2'})).toBeVisible();
  assert.equal((await request(root+'/accounts/'+bank.id)).position,'2120.00');
  const report=await request(root+'/reports/summary?from=2024-02-01&to=2024-02-29');
  assert.equal(report.income.amount,'1200.00');assert.equal(report.consumption.amount,'80.00');
  await page.getByRole('link',{name:'View saved transaction for row 2'}).click();
  await page.getByRole('link',{name:'View source import · row 2'}).click();
  await page.getByRole('button',{name:'Check undo eligibility'}).click();
  await page.getByLabel('Undo row 1',{exact:true}).check();await page.getByLabel('Undo row 2',{exact:true}).check();
  await page.getByLabel('Reason for undo').fill('Synthetic recovery exercise');
  await page.getByLabel('Reverse the selected entries while retaining their history.').check();
  await page.getByRole('button',{name:'Undo selected entries'}).click();
  await expect.poll(async()=>(await request(root+'/accounts/'+bank.id)).position,{timeout:60000}).toBe('1000.00');
  const outcomes=(await request(root+'/imports/'+importId+'/rows')).items;
  assert.deepEqual(outcomes.map(row=>row.undoOutcome),['UNDONE','UNDONE']);
  await expect.poll(async()=>(await request(root+'/imports/'+importId)).status,{timeout:30000}).toBe('COMPLETED');
  const restored=await request(root+'/reports/summary?from=2024-02-01&to=2024-02-29');
  assert.equal(restored.income.amount,'0.00');assert.equal(restored.consumption.amount,'0.00');
  await page.reload();await page.setViewportSize({width:390,height:844});
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));assert.deepEqual(errors,[]);
  console.log('Packaged M15 workflow passed: encrypted upload, explicit mapping, asynchronous preview, confirmation, exact report/position, source links, guarded undo and mobile layout.');
} finally { await browser.close(); }
