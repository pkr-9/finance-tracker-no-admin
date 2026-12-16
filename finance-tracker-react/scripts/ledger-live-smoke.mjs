// Synthetic local integration only; follow docs/ledger.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_LEDGER_SMOKE !== '1') throw new Error('Set PFT_LOCAL_LEDGER_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('ACCOUNTS'));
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
    const email = `m06-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m06-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }
  const { page } = await adult('ledger');
  await page.goto(origin + '/areas'); await page.getByLabel('Area type').selectOption('PERSONAL');
  await page.getByLabel('Area name', { exact: true }).fill('Synthetic ledger area'); await page.getByRole('button', { name: 'Create area' }).click();
  await page.getByRole('heading', { name: 'Synthetic ledger area', exact: true }).waitFor(); await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await page.getByLabel('Account name', { exact: true }).fill('Synthetic card'); await page.getByRole('combobox', { name: 'Account type', exact: true }).selectOption('CREDIT_CARD');
  await page.getByLabel('Opening balance (INR)').fill('-1200.50'); await page.getByLabel('Opening date', { exact: true }).fill('2024-01-01');
  await page.getByRole('button', { name: 'Create account', exact: true }).click(); await page.getByRole('heading', { name: 'Synthetic card', exact: true }).waitFor();
  assert.match(await page.getByText(/Amount owed:/).innerText(), /1,200.50/);
  await page.getByLabel('Corrected opening balance (INR)').fill('-1100.25'); await page.getByLabel('Reason for correction').fill('Synthetic statement correction');
  await page.getByRole('button', { name: 'Save opening correction' }).click(); await page.getByText('Synthetic statement correction', { exact: true }).waitFor();
  assert.match(await page.getByText(/Amount owed:/).innerText(), /1,100.25/);
  const accountUrl = page.url();
  await page.getByLabel('Archive this account').check(); await page.getByRole('button', { name: 'Save account settings' }).click();
  await page.getByText('CREDIT CARD · Archived', { exact: false }).waitFor();
  await page.getByRole('link', { name: 'Accounts', exact: true }).click(); assert.equal(await page.getByRole('link', { name: 'Synthetic card', exact: true }).count(), 0);
  await page.getByLabel('Show archived accounts').check(); await page.getByRole('link', { name: 'Synthetic card', exact: true }).click();
  await page.getByLabel('Archive this account').uncheck(); await page.getByRole('button', { name: 'Save account settings' }).click();
  await page.getByText('CREDIT CARD · Archived', { exact: false }).waitFor({ state: 'hidden' });
  await page.getByRole('link', { name: 'Categories', exact: true }).click(); await page.getByLabel('New category name').fill('Synthetic food'); await page.getByRole('button', { name: 'Create category' }).click();
  await page.getByRole('button', { name: 'Edit Synthetic food' }).click(); await page.getByLabel('Category name', { exact: true }).fill('Synthetic groceries'); await page.getByRole('button', { name: 'Save category' }).click();
  await page.getByRole('heading', { name: 'Synthetic groceries', exact: true }).waitFor();
  assert.equal(await page.getByRole('button', { name: 'Edit Uncategorized' }).count(), 0);
  await page.goto(accountUrl); await page.getByText('Synthetic statement correction', { exact: true }).waitFor();
  await mkdir('../.artifacts', { recursive: true }); await page.screenshot({ path: '../.artifacts/m06-live-account.png', fullPage: true });
  assert.deepEqual(failures, []); assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []); assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  await writeFile('../.artifacts/m06-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['registered and verified synthetic adult', 'private area and card setup', 'exact negative opening and owed amount', 'explained opening correction and history', 'account archive and restore', 'category creation and rename', 'protected defaults', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local ledger browser/API/PostgreSQL smoke passed.');
} finally { await browser.close(); }
