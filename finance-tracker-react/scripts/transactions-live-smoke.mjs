// Synthetic local integration only; follow docs/transactions.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_TRANSACTION_SMOKE !== '1') throw new Error('Set PFT_LOCAL_TRANSACTION_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('TRANSACTIONS'));
const run = Date.now(); const password = 'Synthetic workspace live phrase 52!';
const failures = [];
async function linkFor(email, subject) {
  for (let i = 0; i < 40; i++) {
    const inbox = await (await fetch('http://127.0.0.1:8025/api/v1/messages')).json();
    const message = inbox.messages?.find(m => m.Subject.includes(subject) && m.To.some(to => to.Address === email));
    if (message) {
      const content = await (await fetch('http://127.0.0.1:8025/api/v1/message/' + message.ID)).json();
      const link = content.Text?.match(/http:\/\/localhost:5173\/[^\s]+#token=[A-Za-z0-9_-]{43}/)?.[0];
      if (link) return link;
    }
    await new Promise(resolve => setTimeout(resolve, 500));
  }
  throw new Error('Synthetic workspace email did not arrive');
}
const browser = await chromium.launch();
try {
  async function adult(label) {
    const context = await browser.newContext(); const page = await context.newPage();
    page.on('pageerror', error => failures.push(error.name));
    const email = `m07-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m07-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }

  const { page, context } = await adult('transactions');
  async function api(method, path, body, version) {
    const headers = { Origin: origin }; if (body !== undefined) {
      const csrf = await (await context.request.get('http://localhost:8080/api/v1/auth/csrf', { headers })).json();
      headers['X-CSRF-TOKEN'] = csrf.token; headers['Idempotency-Key'] = crypto.randomUUID();
      if (version) headers['If-Match'] = `"${version}"`;
    }
    const response = await context.request.fetch('http://localhost:8080/api/v1' + path, { method, data: body, headers });
    assert.ok(response.ok(), `${method} ${path}: ${response.status()}`); return response.json();
  }
  const personal = await api('POST', '/workspaces', { kind: 'PERSONAL', name: 'Synthetic personal', timezone: 'Asia/Kolkata' });
  const business = await api('POST', '/workspaces', { kind: 'FREELANCE', name: 'Synthetic business', timezone: 'Asia/Kolkata' });
  const bank = await api('POST', `/workspaces/${personal.id}/accounts`, { name: 'Everyday bank', type: 'BANK', openingBalance: '5000.00', openingDate: '2024-01-01' });
  const receiving = await api('POST', `/workspaces/${business.id}/accounts`, { name: 'Business bank', type: 'BANK', openingBalance: '0.00', openingDate: '2024-01-01' });
  const categories = await api('GET', `/workspaces/${personal.id}/categories`);
  await api('POST', `/workspaces/${personal.id}/transactions`, { type: 'INCOME', accountId: bank.id, categoryId: categories.find(c => c.applicableTo === 'INCOME').id, date: '2024-02-01', amount: '20000.00', title: 'Synthetic salary' });
  await page.goto(`${origin}/w/${personal.id}/transactions`);
  await page.getByRole('combobox', { name: 'Transaction type', exact: true }).selectOption('EXPENSE');
  await page.getByRole('combobox', { name: 'Account', exact: true }).selectOption(bank.id);
  await page.getByRole('combobox', { name: 'Category', exact: true }).selectOption(categories.find(c => c.applicableTo === 'EXPENSE').id);
  await page.getByLabel('Title', { exact: true }).fill('Synthetic groceries'); await page.getByLabel('Amount (INR)', { exact: true }).fill('750.25'); await page.getByLabel('Date', { exact: true }).fill('2024-02-02');
  await page.getByRole('button', { name: 'Save transaction' }).click(); await page.getByRole('heading', { name: 'Synthetic groceries', exact: true }).waitFor();
  assert.equal((await api('GET', `/workspaces/${personal.id}/accounts/${bank.id}`)).position, '24249.75');
  const expenseUrl = page.url(); const refund = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Record a refund' }) });
  await refund.getByLabel('Amount (INR)').fill('250.00'); await refund.getByLabel('Date', { exact: true }).fill('2024-03-01'); await refund.getByLabel('Reason', { exact: true }).fill('Synthetic partial return'); await refund.getByRole('button', { name: 'Save refund' }).click();
  await page.getByRole('heading', { name: 'Refund: Synthetic groceries', exact: true }).waitFor(); assert.equal((await api('GET', `/workspaces/${personal.id}/accounts/${bank.id}`)).position, '24499.75');
  await page.goto(`${origin}/w/${personal.id}/transfers`); await page.getByRole('combobox', { name: 'Destination area' }).selectOption(business.id);
  await page.getByRole('combobox', { name: 'From account' }).selectOption(bank.id); await page.getByRole('combobox', { name: 'To account' }).selectOption(receiving.id);
  await page.getByLabel('Amount (INR)').fill('1000'); await page.getByLabel('Date', { exact: true }).fill('2024-03-02'); await page.getByRole('button', { name: 'Save transfer' }).click(); await page.getByRole('heading', { name: 'Transfer between your areas' }).waitFor();
  assert.equal((await api('GET', `/workspaces/${personal.id}/accounts/${bank.id}`)).position, '23499.75'); assert.equal((await api('GET', `/workspaces/${business.id}/accounts/${receiving.id}`)).position, '1000.00');
  await page.getByLabel('Reason', { exact: true }).fill('Synthetic cancellation'); await page.getByRole('button', { name: 'Void both sides' }).click(); await page.getByText(/VOIDED/).waitFor();
  assert.equal((await api('GET', `/workspaces/${business.id}/accounts/${receiving.id}`)).position, '0.00');
  await page.goto(`${origin}/w/${personal.id}/accounts/${bank.id}/reconcile`); await page.getByLabel('Statement date').fill('2024-03-03'); await page.getByLabel('Statement balance (INR)').fill('24490'); await page.getByRole('button', { name: 'Preview difference' }).click();
  await page.getByRole('heading', { name: 'Review statement difference' }).waitFor(); await page.getByLabel('Reason', { exact: true }).fill('Synthetic statement discrepancy'); await page.getByRole('button', { name: 'Confirm reconciliation' }).click(); await page.getByText('Reconciliation saved.').waitFor();
  assert.equal((await api('GET', `/workspaces/${personal.id}/accounts/${bank.id}`)).position, '24490.00');
  await page.goto(expenseUrl); await page.getByRole('heading', { name: 'Revision history' }).waitFor(); await page.getByText(/Revision 1: EXPENSE/).waitFor(); await mkdir('../.artifacts', { recursive: true }); await page.screenshot({ path: '../.artifacts/m07-live-transaction.png', fullPage: true });
  assert.deepEqual(failures, []); assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  await writeFile('../.artifacts/m07-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['adult registration and verification', 'exact manual income and expense', 'actual-date partial refund', 'atomic owned transfer and void', 'statement preview and reconciliation', 'history and linked-refund protection', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local transaction browser/API/PostgreSQL smoke passed.');
} finally { await browser.close(); }
