import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const id = '00000000-0000-4000-8000-000000000004';
const password = 'Synthetic private phrase 39!';
const csrf = 'c'.repeat(32);
const session = () => ({ user: { id, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() });
const profile = { id, email: 'adult@example.invalid', username: 'adult', displayName: 'Synthetic Adult', timezone: 'Asia/Kolkata', currency: 'INR', adultAttestedAt: '2026-11-02T00:00:00Z', version: 1 };
async function mockIdentity(context: BrowserContext, authenticated = false, version = '2026-12-15.1') {
  const state = { authenticated, recent: false, stale: false, calls: [] as { path: string; method: string; body: Record<string, unknown> }[] };
  await context.route('http://localhost:8080/**', async route => {
    const request = route.request(); const path = new URL(request.url()).pathname.replace('/api/v1', ''); const method = request.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Access-Control-Expose-Headers': 'ETag', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const body = request.postDataJSON() as Record<string, unknown> | null;
    state.calls.push({ path, method, body: body ?? {} });
    let status = 200; let result: unknown = {};
    if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], registrationOpen: true, capabilities: ['SERVICE_INFO', 'IDENTITY', 'PROFILE'], termsVersion: version, privacyVersion: '2026-12-15.1' };
    else if (path === '/auth/csrf') result = { token: csrf, headerName: 'X-CSRF-TOKEN' };
    else if (path === '/auth/session') { status = state.authenticated ? 200 : 401; result = state.authenticated ? session() : { code: 'AUTHENTICATION_REQUIRED' }; }
    else if (method !== 'GET' && request.headers()['x-csrf-token'] !== csrf) { status = 403; result = { code: 'CSRF_INVALID' }; }
    else if (path === '/auth/login') {
      if (body?.password === password) { state.authenticated = true; result = session(); }
      else { status = 401; result = { code: 'INVALID_CREDENTIALS', detail: 'private server details must not appear' }; }
    } else if (path === '/auth/logout' || path === '/auth/password-reset' || path === '/auth/email-verification' || path === '/auth/email-change/confirm') { state.authenticated = false; status = 204; }
    else if (path === '/auth/reauthentication') { state.recent = true; result = { reauthenticatedUntil: new Date(Date.now() + 300000).toISOString() }; }
    else if (path === '/auth/password-change') {
      if (!state.recent) { status = 403; result = { code: 'REAUTHENTICATION_REQUIRED' }; }
      else { status = 204; state.authenticated = false; }
    } else if (path === '/auth/sessions') result = { items: [{ id: '00000000-0000-4000-8000-000000000005', current: true, deviceLabel: 'Browser', createdAt: new Date().toISOString(), lastSeenAt: new Date().toISOString(), expiresAt: session().idleExpiresAt }], nextCursor: null };
    else if (path === '/profile') {
      if (method === 'PATCH' && state.stale) { status = 412; result = { code: 'STALE_VERSION' }; }
      else result = profile;
    } else { status = 202; result = { message: 'Generic acknowledgment' }; }
    await route.fulfill({ status, headers, contentType: 'application/json', body: status === 204 ? undefined : JSON.stringify(result) });
  });
  return state;
}
test('sign-in errors remain readable and sign-out clears access', async ({ page, context }) => {
  await mockIdentity(context); await page.goto('/account'); await expect(page).toHaveURL(/sign-in/);
  await page.getByLabel('Email or username').fill('adult'); await page.getByLabel('Password', { exact: true }).fill('wrong phrase');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click(); await expect(page.getByRole('alert')).toContainText('sign-in details are incorrect');
  await expect(page.getByText('private server details')).toHaveCount(0); await expect(page.getByLabel('Password', { exact: true })).toHaveValue('');
  await page.getByLabel('Password', { exact: true }).fill(password); await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Your account');
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.getByRole('button', { name: 'Sign out', exact: true }).click(); await expect(page).toHaveURL(/sign-in/);
  expect(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme'))).toEqual([]); expect(await page.evaluate(() => sessionStorage.length)).toBe(0);
});
test('registration records explicit adult and policy acceptance', async ({ page, context }) => {
  const state = await mockIdentity(context); await page.goto('/register');
  await page.getByLabel('Email address', { exact: true }).fill('adult@example.invalid'); await page.getByLabel('Username', { exact: true }).fill('adult');
  await page.getByLabel('Display name').fill('Synthetic Adult'); await page.getByLabel('New password', { exact: true }).fill(password);
  await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check(); await page.getByRole('checkbox', { name: /I accept/ }).check();
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations).toEqual([]);
  await page.getByRole('button', { name: 'Create account' }).click(); await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
  expect(state.calls.find(call => call.path === '/auth/register')?.body).toMatchObject({ adultAttested: true, acceptedTermsVersion: '2026-12-15.1', acceptedPrivacyVersion: '2026-12-15.1' });
});
test('email secrets leave the URL and need an explicit confirmation', async ({ page, context }) => {
  const state = await mockIdentity(context); const token = 's'.repeat(43);
  await page.goto('/reset-password#token=' + token); await expect(page).toHaveURL(/reset-password$/);
  expect(state.calls.some(call => call.path === '/auth/password-reset')).toBe(false);
  await page.getByLabel('New password', { exact: true }).fill(password); await page.getByRole('button', { name: 'Save new password' }).click();
  await expect(page).toHaveURL(/sign-in\?changed=1/); expect(state.calls.find(call => call.path === '/auth/password-reset')?.body.token).toBe(token);
  expect(state.calls.some(call => call.path.includes(token))).toBe(false);
  await page.goto('/verify-email#token=' + token); await expect(page).toHaveURL(/verify-email$/);
  await page.getByRole('button', { name: 'Confirm email' }).click(); await expect(page).toHaveURL(/sign-in\?changed=1/);
});
test('recovery and resend use generic acknowledgments', async ({ page, context }) => {
  const state = await mockIdentity(context);
  for (const path of ['/recover-password', '/resend-verification']) {
    await page.goto(path); await page.getByLabel('Email address', { exact: true }).fill('absent@example.invalid'); await page.getByRole('button', { name: 'Send email', exact: true }).click();
    await expect(page.getByRole('status')).toContainText('If this request can be completed');
  }
  expect(state.calls.filter(call => call.method === 'POST').map(call => call.path)).toEqual(['/auth/password-recovery', '/auth/email-verification/resend']);
});
test('profile conflicts keep the edit form available', async ({ page, context }) => {
  const state = await mockIdentity(context, true); state.stale = true; await page.goto('/account');
  await page.getByLabel('Display name').fill('Changed locally'); await page.getByRole('button', { name: 'Save profile' }).click();
  await expect(page.getByRole('alert')).toContainText('This record changed'); await expect(page.getByLabel('Display name')).toHaveValue('Changed locally');
});
test('password changes require reauthentication and clear another tab without loops', async ({ page, context }) => {
  const state = await mockIdentity(context, true); await page.goto('/account');
  const other = await context.newPage(); await other.goto('/account'); await expect(other.getByLabel('Display name')).toBeVisible();
  await page.getByLabel('New password', { exact: true }).fill(password); await page.getByRole('button', { name: 'Change password and sign out' }).click();
  await expect(page.getByRole('alert')).toContainText('Confirm your current password');
  await page.getByLabel('Current password', { exact: true }).fill(password); await page.getByRole('button', { name: 'Confirm password', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('Password confirmed');
  await page.getByLabel('New password', { exact: true }).fill(password); await page.getByRole('button', { name: 'Change password and sign out' }).click();
  await expect(page).toHaveURL(/sign-in/); await expect(other).toHaveURL(/sign-in/);
  expect(state.calls.filter(call => call.path === '/auth/session').length).toBeLessThanOrEqual(6);
});

test('registration pauses when the service terms differ from the page', async ({ context, page }) => {
  const state = await mockIdentity(context, false, 'new-terms');
  await page.goto('/register');
  await expect(page.getByText(/terms or privacy notice changed/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Create account' })).toBeDisabled();
  expect(state.calls.some(call => call.path === '/auth/register')).toBe(false);
});
