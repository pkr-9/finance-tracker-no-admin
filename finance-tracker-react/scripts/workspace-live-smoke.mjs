// Synthetic local integration only; follow docs/workspaces.md. Never point this at user data.
import assert from 'node:assert/strict';
import { chromium } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_WORKSPACE_SMOKE !== '1') throw new Error('Set PFT_LOCAL_WORKSPACE_SMOKE=1 for the isolated local smoke database');
const origin = 'http://localhost:5173';
const info = await (await fetch('http://localhost:8080/api/v1/service-info')).json();
assert.equal(info.environment, 'local'); assert.ok(info.capabilities.includes('WORKSPACES'));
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
    const email = `m05-${label}-${run}@example.invalid`;
    await page.goto(origin + '/register'); await page.getByLabel('Email address', { exact: true }).fill(email);
    await page.getByLabel('Username', { exact: true }).fill(`m05-${label}-${run}`); await page.getByLabel('Display name').fill('Synthetic ' + label);
    await page.getByLabel('New password', { exact: true }).fill(password);
    await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
    await page.getByRole('button', { name: 'Create account' }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
    await page.goto(await linkFor(email, 'verify your email')); await page.getByRole('button', { name: 'Confirm email' }).click(); await page.waitForURL(/sign-in/);
    await page.getByLabel('Email or username').fill(email); await page.getByLabel('Password', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
    return { context, page, email };
  }
  const owner = await adult('owner'); const member = await adult('member');
  async function createArea(kind, name) {
    await owner.page.goto(origin + '/areas'); await owner.page.getByLabel('Area type').selectOption(kind);
    await owner.page.getByLabel('Area name', { exact: true }).fill(name); await owner.page.getByRole('button', { name: 'Create area' }).click();
    await owner.page.getByRole('heading', { name, exact: true }).waitFor(); return owner.page.url();
  }
  const privateUrl = await createArea('PERSONAL', 'Synthetic private area');
  const sharedUrl = await createArea('HOUSEHOLD', 'Synthetic shared home');
  await owner.page.getByLabel('New dependent alias').fill('Synthetic alias'); await owner.page.getByRole('button', { name: 'Add dependent alias' }).click();
  await owner.page.getByRole('heading', { name: 'Synthetic alias', exact: true }).waitFor();
  await owner.page.getByLabel('Adult’s email address').fill(member.email); await owner.page.getByRole('button', { name: 'Send invitation' }).click();
  await owner.page.getByRole('heading', { name: member.email, exact: true }).waitFor();
  await member.page.goto(await linkFor(member.email, 'household invitation'));
  await member.page.getByRole('button', { name: 'Review invitation' }).click(); await member.page.getByRole('heading', { name: 'Synthetic shared home', exact: true }).waitFor();
  assert.ok(!member.page.url().includes('#token='));
  await member.page.getByRole('checkbox', { name: /understand what household/ }).check(); await member.page.getByRole('button', { name: 'Accept invitation' }).click();
  await member.page.getByRole('heading', { level: 1, name: 'Synthetic shared home' }).waitFor();
  assert.equal(await member.page.getByRole('button', { name: 'Send invitation' }).count(), 0);
  await member.page.goto(privateUrl); await member.page.getByRole('heading', { name: 'Area unavailable' }).waitFor();
  await owner.page.goto(sharedUrl); await owner.page.getByLabel('Confirm your password for transfer').fill(password);
  await owner.page.getByRole('button', { name: 'Confirm password for transfer' }).click(); await owner.page.getByText('Password confirmed for five minutes.').waitFor();
  await owner.page.getByRole('checkbox', { name: /understand that I will become a member/ }).check();
  await owner.page.getByRole('button', { name: 'Transfer household ownership' }).click();
  await owner.page.getByText(/You are a household member/).waitFor(); assert.equal(await owner.page.getByRole('button', { name: 'Send invitation' }).count(), 0);
  await member.page.goto(sharedUrl); await member.page.getByRole('button', { name: 'Send invitation' }).waitFor();
  await member.page.getByRole('button', { name: 'Archive Synthetic alias', exact: true }).click(); await member.page.getByRole('button', { name: 'Confirm archive' }).click();
  await member.page.getByText('No dependent aliases yet.').waitFor();
  await mkdir('../.artifacts', { recursive: true }); await member.page.screenshot({ path: '../.artifacts/m05-live-household.png', fullPage: true });
  assert.deepEqual(failures, []);
  for (const page of [owner.page, member.page]) {
    assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []);
    assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  }
  await writeFile('../.artifacts/m05-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['two verified accounts', 'private and household creation', 'dependent alias', 'encrypted job to Mailpit', 'fragment review and acceptance', 'private-area isolation', 'member controls', 'reauthenticated ownership transfer', 'old-owner controls cleared', 'dependent archive', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local workspace browser/API/Mailpit smoke passed.');
} finally { await browser.close(); }
