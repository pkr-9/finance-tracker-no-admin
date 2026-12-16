// Synthetic local integration only; follow docs/reports.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_REPORT_SMOKE !== '1') throw new Error('Set PFT_LOCAL_REPORT_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('REPORTS'));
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
    const email = `m08-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m08-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }

  const { page, context } = await adult('reports');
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
  const expense = await api('POST', `/workspaces/${personal.id}/transactions`, { type: 'EXPENSE', accountId: bank.id, categoryId: categories.find(c => c.applicableTo === 'EXPENSE').id, date: '2024-02-02', amount: '750.25', title: 'Synthetic groceries' });
  await api('POST', `/workspaces/${personal.id}/transactions/${expense.id}/refunds`, { amount: '250', date: '2024-03-01', reason: 'Synthetic return' });
  await api('POST', '/owned-area-transfers', { fromWorkspaceId: personal.id, fromAccountId: bank.id, toWorkspaceId: business.id, toAccountId: receiving.id, amount: '1000', date: '2024-03-02' });
  const reportPath = `/workspaces/${personal.id}/reports`;
  const february = await api('GET', reportPath + '/summary?from=2024-02-01&to=2024-02-29');
  assert.equal(february.income.amount, '20000.00'); assert.equal(february.consumption.amount, '750.25'); assert.equal(february.periodSurplus.amount, '19249.75');
  const march = await api('GET', reportPath + '/summary?from=2024-03-01&to=2024-03-31');
  assert.equal(march.consumption.amount, '-250.00'); assert.equal(march.income.amount, '0.00'); assert.equal(march.cashInflow.amount, '250.00'); assert.equal(march.transfers.amount, '-1000.00'); assert.equal(march.netCashChange.amount, '-750.00');
  const dashboard = `${origin}/w/${personal.id}/dashboard?from=2024-03-01&to=2024-03-31`;
  await page.goto(dashboard); await page.getByRole('link', { name: 'Spending after refunds: −₹250.00. View transactions' }).waitFor();
  await mkdir('../.artifacts', { recursive: true }); await page.evaluate(() => window.scrollTo(0, 0)); await page.screenshot({ path: '../.artifacts/m08-live-dashboard.png', fullPage: true });
  await page.getByRole('link', { name: 'Spending after refunds: −₹250.00. View transactions' }).click(); await page.getByText('Report contribution: −₹250.00').waitFor();
  assert.equal(await page.getByLabel('From date').inputValue(), '2024-03-01'); await page.reload(); await page.getByText('Report contribution: −₹250.00').waitFor();
  await page.goto(`${origin}/w/${personal.id}/reports?from=2024-02-01&to=2024-03-31`); await page.getByRole('link', { name: 'Uncategorized spending: ₹500.25. View transactions' }).waitFor();
  await page.getByRole('button', { name: 'Show chart' }).click(); await page.locator('figure svg').waitFor();
  await page.evaluate(() => window.scrollTo(0, 0)); await page.screenshot({ path: '../.artifacts/m08-live-trends.png', fullPage: true }); await page.setViewportSize({ width: 390, height: 844 });
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true); await page.evaluate(() => window.scrollTo(0, 0)); await page.screenshot({ path: '../.artifacts/m08-live-mobile.png', fullPage: true });
  await page.goto(`${origin}/overview?from=2024-03-01&to=2024-03-31`); await page.getByRole('heading', { name: 'Synthetic personal', exact: true }).waitFor(); await page.getByRole('heading', { name: 'Synthetic business', exact: true }).waitFor();
  assert.equal(await page.getByText(/grand total/i).count(), 0);
  assert.deepEqual(failures, []); assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  await writeFile('../.artifacts/m08-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['adult verification with real session', 'SQL income/spending/surplus', 'refund date and transfer exclusions', 'signed report drill-down and reload', 'category/trend table and lazy chart', 'mobile overflow', 'separate private area overview', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local reporting browser/API/PostgreSQL smoke passed.');
} finally { await browser.close(); }
