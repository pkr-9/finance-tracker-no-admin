import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { chromium, expect } from '@playwright/test';
import { businessWorkflow } from './business-live-workflow.mjs';

const origin = 'http://localhost:5173';
const api = 'http://localhost:8080/api/v1';
const mail = 'http://127.0.0.1:8025/api/v1';
if (process.env.PFT_LOCAL_FREELANCE_SMOKE !== '1') throw new Error('Use the dedicated synthetic smoke database and set PFT_LOCAL_FREELANCE_SMOKE=1.');
const info = await (await fetch(api + '/service-info')).json();
assert.equal(info.environment, 'local');
assert.ok(info.capabilities.includes('FREELANCE_RECEIVABLES'));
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
  const username = 'm13-' + Date.now();
  const email = username + '@example.invalid';
  const password = randomUUID() + 'aA2!';
  await request('/auth/register', { username, email, displayName: 'Studio owner', password, adultAttested: true,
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

  const area = await request('/workspaces', { kind: 'FREELANCE', name: 'Synthetic studio', timezone: 'Asia/Kolkata' });
  const root = '/workspaces/' + area.id;
  const home = origin + '/w/' + area.id;
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date());
  const bank = await request(root + '/accounts', { name: 'Studio bank', type: 'BANK', openingBalance: '0', openingDate: today });
  const category = (await request(root + '/categories')).find(c => c.applicableTo === 'INCOME');
  const payment = await request(root + '/transactions', { type: 'INCOME', accountId: bank.id, categoryId: category.id, date: today, amount: '9000', title: 'Studio credit' });

  await page.goto(home + '/clients');
  await page.getByRole('button', { name: 'Add client' }).click();
  await page.getByLabel('Client name').fill('Example studio');
  await page.getByRole('button', { name: 'Save client' }).click();
  await page.getByRole('link', { name: 'Example studio', exact: true }).click();
  await page.getByRole('button', { name: 'Track invoice' }).click();
  await page.getByRole('combobox', { name: 'Client', exact: true }).selectOption({ label: 'Example studio' });
  await page.getByLabel('Invoice reference').fill('INV-SMOKE');
  await page.getByLabel('Invoice total (INR)').fill('10000');
  await page.getByRole('button', { name: 'Save invoice' }).click();
  await page.getByRole('heading', { name: 'INV-SMOKE' }).waitFor();
  const invoiceId = page.url().split('/').at(-1);
  await page.getByRole('link', { name: 'Record or link a receipt' }).click();
  await page.getByRole('combobox', { name: 'Payment source', exact: true }).selectOption('existing');
  await page.getByRole('combobox', { name: 'Recorded income', exact: true }).selectOption(payment.id);
  await page.getByLabel('Cash applied (INR)').fill('9000');
  await page.getByLabel('Withholding (INR)', { exact: true }).fill('1000');
  await page.getByLabel('Withholding date', { exact: true }).fill(today);
  await page.getByRole('button', { name: 'Save receipt' }).click();
  await page.getByRole('heading', { name: 'Allocation history' }).waitFor();
  assert.equal(page.url(), home + '/receipts/' + payment.id);
  async function checkAmounts(expectedBalance, expectedWithholding) {
    const invoice = (await request(root + '/invoices/' + invoiceId)).invoice;
    assert.equal(invoice.outstanding, expectedBalance);
    assert.equal(invoice.withholdingAllocated, expectedWithholding);
    assert.equal((await request(root + '/accounts/' + bank.id)).position, '9000.00');
    const report = await request(root + '/reports/summary?from=' + today + '&to=' + today);
    assert.equal(report.income.amount, '9000.00');
    const source = report.outstanding.sources.find(s => s.items.some(i => i.label === 'Invoice receivables'));
    assert.ok(source);
    assert.deepEqual(source.items.map(i => i.amount), [expectedBalance, expectedWithholding]);
  }
  await checkAmounts('0.00', '1000.00');
  await page.getByRole('button', { name: 'Replace allocations' }).click();
  await page.getByLabel('Withholding (INR)', { exact: true }).fill('500');
  await page.getByLabel('Reason for replacement').fill('Updated withholding statement');
  await page.getByRole('button', { name: 'Save allocation changes' }).click();
  await expect(page.getByText('Revision 2', { exact: true })).toBeVisible();
  await expect(page.getByText('Revision 1', { exact: true })).toBeVisible();
  await checkAmounts('500.00', '500.00');
  await page.setViewportSize({ width: 390, height: 844 });
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  await page.goto(home + '/clients');
  await page.getByRole('link', { name: 'Transactions for Example studio' }).click();
  await expect(page.getByRole('link', { name: 'Studio credit' })).toBeVisible();
  await expect(page.getByRole('combobox', { name: 'Client', exact: true })).toHaveValue((await request(root + '/clients')).items[0].id);
  assert.deepEqual(errors, []);
  if(process.argv.includes('--business')){
    await businessWorkflow({page,request,root,home,today,bank});
    assert.deepEqual(errors, []);
  }
  console.log('Packaged M13 workflow passed: client, invoice, existing credit, dated withholding, correction, history, client filter and mobile layout.');
} finally {
  await browser.close();
}
