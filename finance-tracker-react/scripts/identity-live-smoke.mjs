// Run only against the isolated local smoke database and Mailpit described in docs/identity.md.
import assert from 'node:assert/strict';
import { chromium } from '@playwright/test';
import { mkdir, writeFile } from 'node:fs/promises';
if (process.env.PFT_LOCAL_IDENTITY_SMOKE !== '1') throw new Error('Set PFT_LOCAL_IDENTITY_SMOKE=1 only for the documented synthetic local environment');
const origin = 'http://localhost:5173';
const mailOrigin = 'http://127.0.0.1:8025';
const email = `m04-${Date.now()}@example.invalid`;
const username = email.split('@')[0];
const password = 'Synthetic live phrase 39!';
const changed = 'Changed synthetic phrase 40!';
const reset = 'Recovered synthetic phrase 41!';
async function linkFor(subject) {
  for (let attempt = 0; attempt < 40; attempt++) {
    const list = await (await fetch(mailOrigin + '/api/v1/messages')).json();
    const message = list.messages?.find(item => item.Subject?.includes(subject) && item.To?.some(to => to.Address === email));
    if (message) {
      const content = await (await fetch(mailOrigin + '/api/v1/message/' + message.ID)).json();
      const link = content.Text?.match(/http:\/\/localhost:5173\/[^\s]+#token=[A-Za-z0-9_-]{43}/)?.[0];
      if (link) return link;
    }
    await new Promise(resolve => setTimeout(resolve, 500));
  }
  throw new Error('Expected synthetic identity email was not delivered to local Mailpit');
}
const browser = await chromium.launch();
try {
  const context = await browser.newContext(); const page = await context.newPage();
  const failures = []; page.on('pageerror', error => failures.push(error.name));
  await page.goto(origin + '/register');
  await page.getByLabel('Email address', { exact: true }).fill(email);
  await page.getByLabel('Username', { exact: true }).fill(username);
  await page.getByLabel('Display name').fill('Synthetic M04 smoke');
  await page.getByLabel('New password', { exact: true }).fill(password);
  await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check();
  await page.getByRole('checkbox', { name: /I accept/ }).check();
  await page.getByRole('button', { name: 'Create account' }).click();
  await page.getByRole('heading', { name: 'Check your email' }).waitFor();
  const recoveryAllowedAfter = Date.now() + 61_000;
  const verify = await linkFor('verify your email');
  await page.goto(verify); await page.getByRole('button', { name: 'Confirm email' }).click();
  await page.waitForURL(/sign-in\?changed=1/);
  async function login(pass) {
    await page.getByLabel('Email or username').fill(email);
    await page.getByLabel('Password', { exact: true }).fill(pass);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    await page.getByRole('heading', { level: 1, name: 'Your account' }).waitFor();
  }
  await login(password);
  await page.getByLabel('Display name').fill('Updated synthetic name');
  await page.getByRole('button', { name: 'Save profile' }).click();
  await page.getByText('Profile saved.', { exact: true }).waitFor();
  await mkdir('../.artifacts', { recursive: true });
  await page.screenshot({ path: '../.artifacts/m04-live-account.png', fullPage: true });
  const other = await context.newPage(); await other.goto(origin + '/account'); await other.getByLabel('Display name').waitFor();
  await page.getByLabel('Current password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Confirm password', exact: true }).click();
  await page.getByText('Password confirmed.', { exact: false }).waitFor();
  await page.getByLabel('New password', { exact: true }).fill(changed);
  await page.getByRole('button', { name: 'Change password and sign out' }).click();
  await page.waitForURL(/sign-in/); await other.waitForURL(/sign-in/);
  await login(changed); await page.getByRole('button', { name: 'Sign out', exact: true }).click(); await page.waitForURL(/sign-in/);
  // Respect the real one-email-per-address-per-minute quota shared with registration.
  const deliveryWait = recoveryAllowedAfter - Date.now();
  if (deliveryWait > 0) await new Promise(resolve => setTimeout(resolve, deliveryWait));
  await page.goto(origin + '/recover-password'); await page.getByLabel('Email address', { exact: true }).fill(email);
  await page.getByRole('button', { name: 'Send email', exact: true }).click(); await page.getByRole('heading', { name: 'Check your email' }).waitFor();
  await page.goto(await linkFor('reset your password')); await page.getByLabel('New password', { exact: true }).fill(reset);
  await page.getByRole('button', { name: 'Save new password' }).click(); await page.waitForURL(/sign-in/); await login(reset);
  assert.deepEqual(failures, []);
  assert.deepEqual(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme')), []);
  assert.equal(await page.evaluate(() => sessionStorage.length), 0);
  const cookies = await context.cookies('http://localhost:8080');
  assert.ok(cookies.some(cookie => cookie.name === 'PFT_LOCAL_SESSION' && cookie.httpOnly && cookie.sameSite === 'Lax'));
  await writeFile('../.artifacts/m04-live-smoke.json', JSON.stringify({ passed: true, syntheticOnly: true, checks: ['register', 'Mailpit delivery', 'fragment verification', 'login', 'profile ETag update', 'reauthentication', 'password change', 'cross-tab clearing', 'logout', 'recovery', 'reset', 'HttpOnly cookie', 'no private browser storage'] }, null, 2) + '\n');
  console.log('Real local browser/API/Mailpit identity smoke passed.');
} finally { await browser.close(); }
