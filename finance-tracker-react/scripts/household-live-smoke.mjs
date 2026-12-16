// Synthetic local integration only; follow docs/household.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium, expect } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_HOUSEHOLD_SMOKE !== '1') throw new Error('Set PFT_LOCAL_HOUSEHOLD_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('HOUSEHOLD'));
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
    const email = `m11-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m11-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }

  const { page, context } = await adult('owner');
  const member = await adult('member');
  async function api(method, path, body, version, ctx = context) {
    const headers = { Origin: origin }; if (method !== 'GET') {
      const csrf = await (await ctx.request.get('http://localhost:8080/api/v1/auth/csrf', { headers })).json();
      headers['X-CSRF-TOKEN'] = csrf.token; headers['Idempotency-Key'] = crypto.randomUUID();
      if (version) headers['If-Match'] = `"${version}"`;
    }
    const response = await ctx.request.fetch('http://localhost:8080/api/v1' + path, { method, data: body, headers });
    assert.ok(response.ok(), `${method} ${path}: ${response.status()}`); return response.status() === 204 ? undefined : response.json();
  }

  const area = await api('POST', '/workspaces', { kind: 'HOUSEHOLD', name: 'Synthetic household', timezone: 'Asia/Kolkata' });
  const personal = await api('POST', '/workspaces', { kind: 'PERSONAL', name: 'Synthetic private', timezone: 'Asia/Kolkata' });
  await api('POST', `/workspaces/${area.id}/invitations`, { email: member.email });
  const invitation = await linkFor(member.email, 'invitation');
  await api('POST', '/invitations/acceptance', { token: new URL(invitation).hash.slice(7), acknowledgedSharedVisibility: true }, undefined, member.context);
  const members = await api('GET', `/workspaces/${area.id}/members`);
  const ownerProfile = await api('GET', '/profile');
  const owner = members.adults.find(m => m.userId === ownerProfile.id), other = members.adults.find(m => m.userId !== ownerProfile.id);
  assert.ok(owner && other);
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date());
  const root = `/workspaces/${area.id}`;
  const joint = await api('POST', root + '/accounts', { name: 'Joint wallet', type: 'BANK', openingBalance: '2000', openingDate: '2024-01-01' });
  const bank = await api('POST', `/workspaces/${personal.id}/accounts`, { name: 'Private bank', type: 'BANK', openingBalance: '1000', openingDate: '2024-01-01' });
  const category = (await api('GET', root + '/categories')).find(c => c.applicableTo === 'EXPENSE');
  const privateCategory = (await api('GET', `/workspaces/${personal.id}/categories`)).find(c => c.applicableTo === 'EXPENSE');
  const payment = await api('POST', `/workspaces/${personal.id}/transactions`, { type: 'EXPENSE', accountId: bank.id, categoryId: privateCategory.id, date: today, amount: '600', title: 'My recorded payment' });
  await api('POST', root + '/budgets', { categoryId: category.id, month: today.slice(0, 7), limit: '1500' });
  await page.goto(`${origin}/w/${area.id}/household`); await page.getByRole('button', { name: 'Add shared purchase' }).click();
  await page.getByLabel('Total amount (INR)', { exact: true }).fill('1200'); await page.getByLabel('Shared title', { exact: true }).fill('Shared groceries'); await page.getByRole('combobox', { name: 'Shared category', exact: true }).selectOption(category.id);
  await page.getByRole('combobox', { name: 'Payer 1', exact: true }).selectOption(`person:${owner.participantId}`); await page.getByLabel('Payer 1 amount (INR)', { exact: true }).fill('600'); await page.getByRole('button', { name: 'Add payer', exact: true }).click();
  await page.getByRole('combobox', { name: 'Payer 2', exact: true }).selectOption(`account:${joint.id}`); await page.getByLabel('Payer 2 amount (INR)', { exact: true }).fill('600');
  await page.getByRole('combobox', { name: 'Beneficiary 1', exact: true }).selectOption(owner.participantId); await page.getByRole('button', { name: 'Add beneficiary', exact: true }).click(); await page.getByRole('combobox', { name: 'Beneficiary 2', exact: true }).selectOption(other.participantId);
  await page.getByRole('button', { name: 'Review split', exact: true }).click(); await page.getByLabel('I have reviewed the shared details and member balances.').check(); await page.getByRole('button', { name: 'Confirm shared purchase' }).click(); await page.waitForURL(/household\/events\//);
  const eventId = page.url().split('/').at(-1); let event = await api('GET', root + '/transactions/' + eventId);
  assert.equal(event.amount, '1200.00'); assert.equal((await api('GET', root + `/accounts/${joint.id}`)).position, '1400.00');
  let balances = await api('GET', root + '/household/balances'); assert.equal(balances.participants.find(p => p.participantId === owner.participantId).amount, '300.00');
  assert.equal((await api('GET', root + `/budgets?month=${today.slice(0, 7)}`))[0].spent, '1200.00');
  await page.getByRole('button', { name: 'Link my private payment' }).click(); await page.getByRole('combobox', { name: 'My private finance area', exact: true }).selectOption(personal.id); await page.getByRole('combobox', { name: 'My recorded payment', exact: true }).selectOption(payment.id); await page.getByLabel('Classify this as my household funding', { exact: false }).check(); await page.getByRole('button', { name: 'Confirm my funding link' }).click(); await page.getByRole('link', { name: 'My recorded movement' }).waitFor();
  assert.equal((await api('GET', `/workspaces/${personal.id}/accounts/${bank.id}`)).position, '400.00');
  const personalReport = await api('GET', `/workspaces/${personal.id}/reports/summary?from=${today}&to=${today}`); assert.equal(personalReport.consumption.amount, '0.00'); assert.equal(personalReport.householdConsumption.sources[0].items[0].amount, '600.00');
  const sharedForMember = JSON.stringify(await api('GET', root + '/transactions/' + eventId, undefined, undefined, member.context)); for (const privateValue of [personal.id, bank.id, payment.id, 'Private bank']) assert.equal(sharedForMember.includes(privateValue), false);
  assert.deepEqual((await api('GET', root + `/household/events/${eventId}/my-funding`, undefined, undefined, member.context)).items, []);
  await page.getByRole('button', { name: 'Correct shared purchase' }).click(); await expect(page.getByLabel('Total amount (INR)', { exact: true })).toHaveValue('1200.00'); await page.getByLabel('Shared title', { exact: true }).fill('Reviewed groceries'); await page.getByLabel('Correction reason').fill('Receipt checked');
  await page.getByRole('button', { name: 'Review split', exact: true }).click(); await page.getByLabel('I have reviewed the shared details and member balances.').check(); await page.getByRole('button', { name: 'Confirm shared correction' }).click(); await page.getByRole('heading', { name: 'Reviewed groceries' }).waitFor(); await page.getByText('You have no private funding links for this entry.').waitFor(); assert.equal((await api('GET', `/workspaces/${personal.id}/accounts/${bank.id}`)).position, '400.00');
  await page.getByRole('button', { name: 'Record shared refund' }).click(); await page.getByLabel('Returned to Synthetic owner (INR)').fill('100'); await page.getByLabel('Reduction for Synthetic member (INR)').fill('100'); await page.getByLabel('Refund reason').fill('Returned groceries'); await page.getByLabel('I have reviewed who received money and whose share changes.').check(); await page.getByRole('button', { name: 'Confirm shared refund' }).click(); await page.waitForURL(url => url.pathname.endsWith('/' + eventId) === false && url.pathname.includes('/household/events/'));
  assert.equal((await api('GET', root + `/reports/summary?from=${today}&to=${today}`)).consumption.amount, '1100.00');
  await page.goto(`${origin}/w/${area.id}/household`); await page.getByRole('button', { name: 'Record joint contribution' }).click(); await page.getByRole('combobox', { name: 'Joint account receiving money', exact: true }).selectOption(joint.id); await page.getByLabel('Amount (INR)', { exact: true }).fill('50'); await page.getByRole('button', { name: 'Confirm contribution' }).click(); await page.waitForURL(/household\/events\//); assert.equal((await api('GET', root + `/accounts/${joint.id}`)).position, '1450.00');
  const child = await api('POST', root + '/dependents', { alias: 'Pocket', responsibleAdultParticipantId: owner.participantId }); const pocket = await api('POST', root + '/accounts', { name: 'Child pocket', type: 'CASH', openingBalance: '0', openingDate: '2024-01-01' });
  await page.goto(`${origin}/w/${area.id}/household`); await page.getByRole('button', { name: 'Record allowance' }).click(); await page.getByRole('combobox', { name: 'Dependent', exact: true }).selectOption(child.id); await page.getByRole('combobox', { name: 'Allowance source account', exact: true }).selectOption(joint.id); await page.getByRole('combobox', { name: 'Tracked pocket account', exact: true }).selectOption(pocket.id); await page.getByLabel('Amount (INR)', { exact: true }).fill('25'); await page.getByRole('button', { name: 'Confirm allowance' }).click(); await page.waitForURL(/household\/events\//); assert.equal((await api('GET', root + `/accounts/${pocket.id}`)).position, '25.00'); assert.equal((await api('GET', root + `/reports/summary?from=${today}&to=${today}`)).consumption.amount, '1100.00');
  await page.goto(`${origin}/w/${area.id}/household/events/${eventId}`); await page.getByRole('heading', { name: 'Reviewed groceries' }).waitFor();
  await mkdir('../.artifacts', { recursive: true }); await page.screenshot({ path: '../.artifacts/m11-live-desktop.png', fullPage: true }); await page.setViewportSize({ width: 390, height: 844 }); assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true); await page.screenshot({ path: '../.artifacts/m11-live-mobile.png', fullPage: true });
  assert.deepEqual(failures, []); assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  await writeFile('../.artifacts/m11-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['two adult registration/email/session', 'invitation acceptance', 'UI mixed-funding purchase and review', 'exact obligations and category budget', 'private existing payment no duplicate cash', 'private reports and shared redaction', 'UI correction detaches private link while preserving cash', 'UI allocated refund', 'UI joint contribution', 'UI tracked allowance without consumption', 'desktop/mobile layout', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local household browser/API/PostgreSQL smoke passed.');
  if (process.argv.includes('--settlements')) {
    const { verifySettlements } = await import('./settlement-live-checks.mjs');
    await verifySettlements({ api, origin, area, owner, other, member, page, personal, bank, failures });
  }
} catch (error) {
  const page = browser.contexts().flatMap(c => c.pages())[0];
  if (page) { await page.screenshot({ path: '../.artifacts/m11-live-failure.png', fullPage: true }); await writeFile('../.artifacts/m11-live-failure.txt', await page.locator('main').innerText() + '\nInvalid controls: ' + JSON.stringify(await page.locator('input:invalid,select:invalid').evaluateAll(nodes => nodes.map(n => ({ name: n.name, value: n.value, validation: n.validationMessage }))))); }
  throw error;
} finally { await browser.close(); }
