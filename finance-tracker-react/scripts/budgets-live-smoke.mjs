// Synthetic local integration only; follow docs/budgets.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_BUDGET_SMOKE !== '1') throw new Error('Set PFT_LOCAL_BUDGET_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('BUDGETS'));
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
    const email = `m09-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m09-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }

  const { page, context } = await adult('budgets');
  async function api(method, path, body, version) {
    const headers = { Origin: origin }; if (method !== 'GET') {
      const csrf = await (await context.request.get('http://localhost:8080/api/v1/auth/csrf', { headers })).json();
      headers['X-CSRF-TOKEN'] = csrf.token; headers['Idempotency-Key'] = crypto.randomUUID();
      if (version) headers['If-Match'] = `"${version}"`;
    }
    const response = await context.request.fetch('http://localhost:8080/api/v1' + path, { method, data: body, headers });
    assert.ok(response.ok(), `${method} ${path}: ${response.status()}`); return response.status() === 204 ? undefined : response.json();
  }
  const personal = await api('POST', '/workspaces', { kind: 'PERSONAL', name: 'Synthetic personal', timezone: 'Asia/Kolkata' });
  const bank = await api('POST', `/workspaces/${personal.id}/accounts`, { name: 'Everyday bank', type: 'BANK', openingBalance: '5000.00', openingDate: '2024-01-01' });
  const categories = await api('GET', `/workspaces/${personal.id}/categories`), category = categories.find(c => c.applicableTo === 'EXPENSE');
  async function expense(amount, date) { return api('POST', `/workspaces/${personal.id}/transactions`, { type: 'EXPENSE', accountId: bank.id, categoryId: category.id, date, amount, title: 'Synthetic groceries' }); }
  const original = await expense('800.00', '2024-02-02');
  await page.goto(`${origin}/w/${personal.id}/budgets?month=2024-02`); await page.getByLabel('Budget category').selectOption(category.id); await page.getByLabel('Monthly limit (INR)').fill('1000'); await page.getByRole('button', { name: 'Create budget', exact: true }).click();
  await page.getByRole('link', { name: 'Uncategorized spending: ₹800.00. View transactions' }).waitFor();
  let budgets = await api('GET', `/workspaces/${personal.id}/budgets?month=2024-02`); assert.equal(budgets[0].spent, '800.00'); assert.equal(budgets[0].remaining, '200.00'); assert.equal(budgets[0].percentUsed, '80.00');
  await expense('200.00', '2024-02-03'); await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await page.getByText('Limit reached', { exact: true }).waitFor();
  await expense('0.01', '2024-02-04'); await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await page.getByText('Limit exceeded', { exact: true }).waitFor(); await page.getByText('−₹0.01', { exact: true }).waitFor();
  await mkdir('../.artifacts', { recursive: true }); await page.evaluate(() => window.scrollTo(0, 0)); await page.screenshot({ path: '../.artifacts/m09-live-desktop.png', fullPage: true });
  await page.getByRole('link', { name: 'Uncategorized spending: ₹1,000.01. View transactions' }).click(); assert.equal(await page.getByLabel('From date').inputValue(), '2024-02-01'); assert.equal(await page.getByLabel('To date').inputValue(), '2024-02-29'); await page.getByText('Report contribution: ₹800.00').waitFor();
  await api('POST', `/workspaces/${personal.id}/transactions/${original.id}/refunds`, { amount: '250.00', date: '2024-03-01', reason: 'Synthetic return' });
  await api('POST', `/workspaces/${personal.id}/budgets`, { categoryId: category.id, month: '2024-03', limit: '100.00' });
  await page.goto(`${origin}/w/${personal.id}/budgets?month=2024-03`); await page.getByRole('link', { name: 'Uncategorized spending: −₹250.00. View transactions' }).waitFor(); await page.getByText('₹350.00', { exact: true }).waitFor();
  await page.setViewportSize({ width: 390, height: 844 }); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true); await page.evaluate(() => window.scrollTo(0, 0)); await page.screenshot({ path: '../.artifacts/m09-live-mobile.png', fullPage: true });
  await page.getByRole('button', { name: 'Edit Uncategorized budget' }).click(); await page.locator('article').getByLabel('Monthly limit (INR)').fill('0'); await page.getByLabel('Enable threshold alerts').uncheck(); await page.getByRole('button', { name: 'Save budget changes' }).click(); await page.getByText('A zero limit has no percentage.', { exact: false }).waitFor();
  budgets = await api('GET', `/workspaces/${personal.id}/budgets?month=2024-03`); assert.equal(budgets[0].version, 2); assert.equal(budgets[0].percentUsed, null); assert.equal(budgets[0].alertsEnabled, false);
  await page.getByRole('button', { name: 'Remove Uncategorized budget' }).click(); await page.getByRole('button', { name: 'Confirm removal' }).click(); await page.getByText('No budgets for this month yet.').waitFor();
  assert.deepEqual(await api('GET', `/workspaces/${personal.id}/budgets?month=2024-03`), []);
  const report = await api('GET', `/workspaces/${personal.id}/reports/summary?from=2024-03-01&to=2024-03-31`); assert.equal(report.consumption.amount, '-250.00');
  assert.deepEqual(failures, []); assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  await writeFile('../.artifacts/m09-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['adult verification with real session', 'late budget sees existing spending', 'below/reached/exceeded exact states', 'leap-month transaction drill-down', 'actual-date refund and negative progress', 'mobile layout', 'versioned zero-limit/alert update', 'budget removal preserves report spending', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local budget browser/API/PostgreSQL smoke passed.');
} finally { await browser.close(); }
