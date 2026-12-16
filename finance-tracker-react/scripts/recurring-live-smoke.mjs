// Synthetic local integration only; follow docs/recurring.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium, expect } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_RECURRING_SMOKE !== '1') throw new Error('Set PFT_LOCAL_RECURRING_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('RECURRING'));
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
    const email = `m10-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m10-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }

  const { page, context } = await adult('recurring');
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
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date());
  const root = `/workspaces/${personal.id}`;
  await api('POST', root + '/budgets', { categoryId: category.id, month: today.slice(0, 7), limit: '1000.00' });
  await page.goto(`${origin}/w/${personal.id}/recurring`); await page.getByRole('button', { name: 'Add recurring plan' }).click();
  await page.getByLabel('Plan name', { exact: true }).fill('Monthly rent'); await page.getByLabel('Planned account').selectOption(bank.id); await page.getByLabel('Planned category').selectOption(category.id);
  await page.getByLabel('Expected amount (INR)').fill('800.00'); await page.getByLabel('Transaction title').fill('Rent'); await page.getByRole('button', { name: 'Create recurring plan', exact: true }).click();
  await page.getByRole('link', { name: 'Monthly rent', exact: true }).waitFor();
  let rules = await api('GET', root + '/recurring-rules'); assert.equal(rules.items.length, 1); const ruleId = rules.items[0].id;
  let summary = await api('GET', root + `/reports/summary?from=${today}&to=${today}`); assert.equal(summary.consumption.amount, '0.00'); assert.equal(summary.expected.sources[0].items[1].amount, '800.00');
  await page.getByRole('button', { name: 'Record payment', exact: true }).click(); await expect(page.getByRole('combobox', { name: 'Paid from or into account', exact: true })).toHaveValue(bank.id); await page.getByLabel('Actual amount (INR)').fill('825.25'); await page.getByRole('button', { name: 'Confirm payment', exact: true }).click(); await page.getByRole('link', { name: 'View recorded payment' }).waitFor();
  let dates = await api('GET', root + `/occurrences?from=${today}&to=${today}`); const eventId = dates.items[0].eventId; assert.equal(dates.items[0].status, 'POSTED');
  let account = await api('GET', root + `/accounts/${bank.id}`); assert.equal(account.position, '4174.75'); let budgets = await api('GET', root + `/budgets?month=${today.slice(0, 7)}`); assert.equal(budgets[0].spent, '825.25');
  summary = await api('GET', root + `/reports/summary?from=${today}&to=${today}`); assert.equal(summary.consumption.amount, '825.25'); assert.equal(summary.expected.sources[0].items[1].amount, '0.00');
  await page.getByRole('button', { name: 'Reset outcome', exact: true }).click(); await page.getByLabel('Reason', { exact: true }).fill('Review original payment'); await page.getByRole('button', { name: 'Confirm reset' }).click(); await page.getByRole('button', { name: 'Link recorded payment' }).waitFor();
  account = await api('GET', root + `/accounts/${bank.id}`); assert.equal(account.position, '4174.75');
  await page.getByRole('button', { name: 'Link recorded payment' }).click(); await page.getByRole('combobox', { name: 'Recorded payment', exact: true }).selectOption(eventId); await page.getByRole('button', { name: 'Confirm payment link' }).click(); await page.getByRole('link', { name: 'View recorded payment' }).waitFor();
  const actuals = await api('GET', root + `/transactions?from=${today}&to=${today}&type=EXPENSE`); assert.equal(actuals.items.length, 1);
  await page.getByRole('link', { name: 'Monthly rent', exact: true }).click(); await page.getByRole('button', { name: 'Edit future schedule' }).click(); await expect(page.getByRole('combobox', { name: 'Planned account', exact: true })).toHaveValue(bank.id); await expect(page.getByRole('combobox', { name: 'Planned category', exact: true })).toHaveValue(category.id); await page.getByLabel('Expected amount (INR)').fill('900.00'); await page.getByRole('button', { name: 'Save future schedule' }).click(); await page.getByRole('button', { name: 'Edit future schedule' }).waitFor();
  rules = await api('GET', root + '/recurring-rules'); assert.equal(rules.items[0].version, 2); dates = await api('GET', root + `/occurrences?from=${today}&to=${today}`); assert.equal(dates.items[0].expectedAmount, '800.00'); assert.equal(dates.items[0].eventId, eventId);
  await page.getByRole('button', { name: 'Pause plan', exact: true }).click(); await page.getByRole('button', { name: 'Confirm pause' }).click(); await page.getByRole('button', { name: 'Resume plan' }).click(); await page.getByLabel('Missed dates').selectOption('KEEP_EXPECTED'); await page.getByRole('button', { name: 'Confirm resume' }).click(); await page.getByRole('button', { name: 'Pause plan', exact: true }).waitFor();
  await mkdir('../.artifacts', { recursive: true }); await page.screenshot({ path: '../.artifacts/m10-live-desktop.png', fullPage: true }); await page.setViewportSize({ width: 390, height: 844 }); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true); await page.screenshot({ path: '../.artifacts/m10-live-mobile.png', fullPage: true });
  await page.getByRole('button', { name: 'Stop plan', exact: true }).click(); await page.getByRole('button', { name: 'Confirm stop' }).click(); await page.getByText('This plan is stopped permanently.', { exact: false }).waitFor();
  assert.equal((await api('GET', root + `/recurring-rules/${ruleId}`)).state, 'STOPPED'); assert.equal((await api('GET', root + `/accounts/${bank.id}`)).position, '4174.75');
  assert.deepEqual(failures, []); assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  await writeFile('../.artifacts/m10-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['adult registration/email/session', 'UI plan creation without actual spending', 'explicit actual posting updates budget and report', 'reset preserves money', 'link existing event without duplicate', 'future edit preserves paid snapshot', 'pause and explicit resume policy', 'permanent stop', 'desktop/mobile layout', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local recurring browser/API/PostgreSQL smoke passed.');
} catch (error) {
  const page = browser.contexts().flatMap(c => c.pages())[0];
  if (page) { await page.screenshot({ path: '../.artifacts/m10-live-failure.png', fullPage: true }); await writeFile('../.artifacts/m10-live-failure.txt', await page.locator('main').innerText() + '\nInvalid controls: ' + JSON.stringify(await page.locator('input:invalid,select:invalid').evaluateAll(nodes => nodes.map(n => ({ name: n.name, value: n.value, validation: n.validationMessage }))))); }
  throw error;
} finally { await browser.close(); }
