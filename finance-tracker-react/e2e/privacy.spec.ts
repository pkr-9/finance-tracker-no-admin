import { expect, test } from '@playwright/test';
import type { BrowserContext, Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001', area = '00000000-0000-4000-8000-000000000002';
async function fixture(context: BrowserContext) {
  const state = { signedIn: true, transfer: false, sole: false, uncertain: false, closing: false, completed: false, writes: [] as { path: string; body: Record<string, unknown>; key?: string }[] };
  await context.route('http://localhost:8080/api/v1/**', async route => {
    const request = route.request(), path = new URL(request.url()).pathname.replace('/api/v1', '');
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,OPTIONS' };
    if (request.method() === 'OPTIONS') return route.fulfill({ headers, status: 204 });
    const dates = { readableUntil: '2027-01-02T12:00:00Z', purgeDueAt: '2027-02-01T12:00:00Z' };
    const receipt = { requestId: area, state: state.completed ? 'COMPLETED' : 'REQUESTED', requestedAt: '2026-12-03T12:00:00Z', purgeDueAt: dates.readableUntil, completedAt: state.completed ? '2026-12-04T12:00:00Z' : null };
    const workspace = { id: area, kind: 'HOUSEHOLD', name: 'Family', role: 'OWNER', currency: 'INR', timezone: 'Asia/Kolkata', status: state.closing ? 'CLOSING' : 'ACTIVE', version: 1, closure: state.closing ? { reason: 'USER', state: 'REQUESTED', ...dates } : null };
    let data: unknown = {}, status = 200;
    if (request.method() === 'POST') {
      state.writes.push({ path, body: request.postDataJSON() as Record<string, unknown>, key: request.headers()['idempotency-key'] });
      if (path === '/auth/reauthentication') data = {};
      else if (path === '/account-deletion-status') data = receipt;
      else if (path === '/account-deletion-requests') { if (state.uncertain) return route.abort('failed'); state.signedIn = false; data = receipt; status = 202; }
      else if (path.endsWith('/closure')) { if (state.uncertain) return route.abort('failed'); state.closing = true; data = { workspaceId: area, status: 'CLOSING', ...dates }; status = 202; }
      else status = 404;
    } else if (path === '/auth/session') { if (state.signedIn) data = { user: { id: actor, displayName: 'Taylor', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 86400000).toISOString() }; else { status = 401; data = { code: 'UNAUTHENTICATED' }; } }
    else if (path === '/auth/csrf') data = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') data = { apiVersion: 'v1', registrationOpen: false, supportedFrontendVersions: ['0.18.0', '0.17.0'], capabilities: ['PRIVACY'] };
    else if (path === '/account-deletion-preview') data = { areas: [{ id: area, kind: 'HOUSEHOLD', name: 'Family', ownershipTransferRequired: state.transfer, soleAdultClosure: state.sole }], privatePurgeDays: 30, backupMaximumDays: 35, receiptRetentionDays: 42 };
    else if (path === '/workspaces') data = { items: [workspace] };
    else if (path === '/workspaces/' + area) data = workspace;
    else if (path.endsWith('/members')) data = { adults: [{ userId: actor, participantId: actor, displayName: 'Taylor', role: 'OWNER' }], dependents: [] };
    else if (path.endsWith('/invitations')) data = { items: [] };
    else { status = 404; data = { code: 'RESOURCE_NOT_FOUND' }; }
    return route.fulfill({ headers, status, json: data });
  }); return state;
}
async function acknowledge(page: Page) {
  for (const checkbox of await page.getByRole('checkbox').all()) await checkbox.check();
  await page.getByLabel('Confirm your password', { exact: true }).fill('synthetic privacy phrase');
}
test('deletion requires acknowledgments and preserves its receipt through sign-out', async ({ page, context }) => {
  const state = await fixture(context); state.sole = true; await page.goto('/settings/privacy');
  const token = await page.getByLabel('Deletion receipt code').inputValue(); expect(token).toMatch(/^[A-Za-z0-9_-]{43}$/); await page.screenshot({ path: test.info().outputPath('privacy.png'), fullPage: true });
  await page.getByRole('button', { name: 'Permanently delete my account' }).click(); expect(state.writes).toHaveLength(0);
  await acknowledge(page); await page.getByRole('button', { name: 'Permanently delete my account' }).click();
  await expect(page.getByRole('heading', { name: 'Deletion receipt', exact: true })).toBeVisible(); await expect(page.getByLabel('Deletion receipt code')).toHaveValue(token);
  await expect(page).toHaveURL(/\/deletion-receipt$/); await page.getByRole('button', { name: 'Check deletion status' }).click(); await expect(page.getByRole('heading', { name: 'Deletion requested' })).toBeVisible();
  expect(state.writes.map(x => x.path)).toEqual(['/auth/reauthentication', '/account-deletion-requests', '/account-deletion-status']);
  expect(state.writes[1].body).toMatchObject({ receiptToken: token, acknowledgedSharedRetention: true, acknowledgedBackupRetention: true, acknowledgedSoleOwnerClosure: true }); expect(state.writes[1].key).toBeTruthy();
  expect(await page.evaluate(() => JSON.stringify({ local: { ...localStorage }, session: { ...sessionStorage } }))).not.toContain(token);
});
test('an owner must resolve transfer blockers before deletion can be submitted', async ({ page, context }) => {
  const state = await fixture(context); state.transfer = true; await page.goto('/settings/privacy');
  await expect(page.getByRole('link', { name: 'Transfer household ownership first' })).toHaveAttribute('href', `/w/${area}/settings`); await expect(page.getByRole('button', { name: 'Permanently delete my account' })).toBeDisabled();
  state.transfer = false; await page.getByRole('button', { name: 'Reload deletion preview' }).click(); await expect(page.getByRole('button', { name: 'Permanently delete my account' })).toBeEnabled(); expect(state.writes).toHaveLength(0);
});
test('interrupted deletion directs the user to the original receipt instead of sending another request', async ({ page, context }) => {
  const state = await fixture(context); state.uncertain = true; await page.goto('/settings/privacy'); const token = await page.getByLabel('Deletion receipt code').inputValue(); await acknowledge(page);
  await page.getByRole('button', { name: 'Permanently delete my account' }).click(); await expect(page.getByText(/The response was interrupted/)).toBeVisible(); await expect(page.getByRole('button', { name: 'Permanently delete my account' })).toHaveCount(0);
  await page.getByRole('link', { name: 'Check this deletion receipt' }).click(); await expect(page.getByLabel('Deletion receipt code')).toHaveValue(token); await page.getByRole('button', { name: 'Check deletion status' }).click(); await expect(page.getByRole('heading', { name: 'Deletion requested' })).toBeVisible(); expect(state.writes.filter(x => x.path === '/account-deletion-requests')).toHaveLength(1);
});
test('public completion receipt is accessible and clears the secret from the address', async ({ page, context }) => {
  const state = await fixture(context); state.signedIn = false; state.completed = true; await page.goto('/deletion-receipt#receipt=' + 'x'.repeat(43));
  await page.getByRole('button', { name: 'Check deletion status' }).click(); await expect(page.getByRole('heading', { name: 'Deletion completed' })).toBeVisible(); await page.screenshot({ path: test.info().outputPath('receipt.png'), fullPage: true }); await expect(page).toHaveURL(/\/deletion-receipt$/);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([]); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
test('closure retries the same intent and shows the read and removal dates', async ({ page, context }) => {
  const state = await fixture(context); state.uncertain = true; await page.goto(`/w/${area}/closure`); await page.getByLabel('Reason for closing').fill('No longer needed'); await acknowledge(page);
  await page.getByRole('button', { name: 'Close this area permanently' }).click(); await expect(page.getByRole('button', { name: 'Retry original closure request' })).toBeVisible(); await expect(page.getByLabel('Reason for closing')).toBeDisabled();
  state.uncertain = false; await page.getByLabel('Confirm your password').fill('synthetic privacy phrase'); await page.getByRole('button', { name: 'Retry original closure request' }).click(); await expect(page.getByRole('heading', { name: 'Closure scheduled' })).toBeVisible(); await page.screenshot({ path: test.info().outputPath('closure.png'), fullPage: true });
  const closures = state.writes.filter(x => x.path.endsWith('/closure')); expect(closures).toHaveLength(2); expect(closures[0]).toEqual(closures[1]);
});
test('closing settings display exports and omit ordinary editing controls', async ({ page, context }) => {
  const state = await fixture(context); state.closing = true; await page.goto(`/w/${area}/settings`); await expect(page.getByRole('heading', { name: 'This area is closing' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Export this area' })).toBeVisible(); await expect(page.getByRole('button', { name: 'Save area settings' })).toHaveCount(0); await expect(page.getByRole('button', { name: 'Send invitation' })).toHaveCount(0);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([]);
});
