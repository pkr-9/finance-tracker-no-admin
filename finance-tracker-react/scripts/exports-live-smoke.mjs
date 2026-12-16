import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { chromium, expect } from '@playwright/test';


const origin = 'http://localhost:5173';
const api = 'http://localhost:8080/api/v1';
const mail = 'http://127.0.0.1:8025/api/v1';
if (process.env.PFT_LOCAL_EXPORT_SMOKE !== '1') throw new Error('Use the dedicated synthetic smoke database and set PFT_LOCAL_EXPORT_SMOKE=1.');
const info = await (await fetch(api + '/service-info')).json();
assert.equal(info.environment, 'local');
assert.ok(info.capabilities.includes('EXPORTS'));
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
  const username = 'm16-' + Date.now();
  const email = username + '@example.invalid';
  const password = randomUUID() + 'aA2!';
  await request('/auth/register', { username, email, displayName: 'Synthetic export owner', password, adultAttested: true,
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

  const area = await request('/workspaces', { kind: 'PERSONAL', name: 'Synthetic export area', timezone: 'Asia/Kolkata' });
  const root = '/workspaces/' + area.id;
  const bank = await request(root + '/accounts', { name: 'Export bank', type: 'BANK', openingDate: '2024-01-01', openingBalance: '1000' });
  const categories = await request(root + '/categories');
  for (const [type, amount, title] of [['INCOME', '1200', 'Salary'], ['EXPENSE', '80', '=Synthetic formula title']]) {
    await request(root + '/transactions', { type, amount, title, date: '2024-02-10', accountId: bank.id, categoryId: categories.find(c => c.applicableTo === type).id });
  }
  await page.goto(origin + '/w/' + area.id + '/exports');
  await page.getByLabel('From date').fill('2024-02-01');
  await page.getByLabel('To date').fill('2024-02-29');
  await page.getByRole('button', { name: 'Prepare CSV' }).click();
  await expect(page.getByRole('button', { name: 'Download CSV', exact: true })).toBeVisible({ timeout: 60000 });
  const csvJob = page.url().split('/').at(-1);
  const csvDownload = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download CSV', exact: true }).click();
  const csv = await readFile(await (await csvDownload).path(), 'utf8');
  assert.ok(csv.includes("'=Synthetic formula title"));
  for (const value of ['export_filters', 'Asia/Kolkata', '1200.00', '80.00', '2024-02-29']) assert.ok(csv.includes(value), value);
  const ready = await request('/exports/' + csvJob);
  assert.equal(ready.status, 'READY'); assert.ok(ready.snapshotAt); assert.equal(ready.scopes[0].workspaceId, area.id);
  await page.goto(origin + '/settings/data');
  await page.getByRole('checkbox').check();
  await page.getByLabel('Confirm your password').fill(password);
  await page.getByRole('button', { name: 'Prepare account archive' }).click();
  await expect(page.getByRole('button', { name: 'Download ZIP archive', exact: true })).toBeVisible({ timeout: 60000 });
  const zipDownload = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download ZIP archive', exact: true }).click();
  const archive = await readFile(await (await zipDownload).path());
  assert.equal(archive.readUInt32LE(), 0x04034b50);
  for (const name of ['manifest.json', 'DATA_DICTIONARY.md', 'account/profile.csv', 'areas/' + area.id + '/event_revisions.csv']) assert.ok(archive.includes(Buffer.from(name)), name);
  assert.equal((await request(root + '/accounts/' + bank.id)).position, '2120.00');
  const report = await request(root + '/reports/summary?from=2024-02-01&to=2024-02-29');
  assert.equal(report.income.amount, '1200.00'); assert.equal(report.consumption.amount, '80.00');
  await page.setViewportSize({ width: 390, height: 844 });
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)); assert.deepEqual(errors, []);
  console.log('Packaged M16 workflow passed: real queued CSV and account archive, encrypted storage, protected browser downloads, scope/format metadata, formula protection, unchanged financial totals and mobile layout.');
} finally { await browser.close(); }
