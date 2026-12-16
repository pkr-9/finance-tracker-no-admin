import { expect, test } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const uuid = (n: number) => '00000000-0000-4000-8000-' + String(n).padStart(12, '0');
const w = uuid(2), id = uuid(3), actor = uuid(1);
async function fixture(context: BrowserContext) {
  const job = { id, kind: 'TRANSACTIONS', status: 'READY', scopes: [{ workspaceId: w, kind: 'PERSONAL', name: 'My finances', membershipVersion: 1 }], requestedAt: new Date().toISOString(), snapshotAt: new Date().toISOString(), expiresAt: new Date(Date.now() + 86400000).toISOString(), byteCount: 25, errorCode: null };
  const state = { job, uncertain: false, deny: false, badFile: false, reads: 0, downloads: 0, writes: [] as { path: string; body: Record<string, unknown>; key?: string }[] };
  await context.route('http://localhost:8080/api/v1/**', async route => {
    const request = route.request(), path = new URL(request.url()).pathname.replace('/api/v1', '');
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,OPTIONS' };
    if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers });
    const area = { id: w, name: 'My finances', kind: 'PERSONAL', role: 'OWNER', currency: 'INR', timezone: 'Asia/Kolkata', status: 'ACTIVE', version: 1 }; let data: unknown, status = 200;
    if (request.method() === 'POST') {
      state.writes.push({ path, body: request.postDataJSON() as Record<string, unknown>, key: request.headers()['idempotency-key'] });
      if (path === '/auth/reauthentication') data = { validUntil: new Date(Date.now() + 300000).toISOString() };
      else { if (state.uncertain) return route.abort('failed'); state.job.kind = path === '/account-exports' ? 'ACCOUNT' : String(state.writes.at(-1)!.body.kind); data = state.job; status = 202; }
    } else if (path === '/auth/session') data = { user: { id: actor, displayName: 'Taylor', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 86400000).toISOString() };
    else if (path === '/auth/csrf') data = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') data = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['EXPORTS'] };
    else if (path === '/workspaces') data = { items: [area] };
    else if (path === '/workspaces/' + w) data = area;
    else if (path === '/exports/' + id) { state.reads++; if (state.deny) { status = 403; data = { code: 'EXPORT_SCOPE_REVOKED' }; } else data = state.job; }
    else if (path === '/exports/' + id + '/download') {
      state.downloads++;
      if (state.deny) return route.fulfill({ headers, status: 403, json: { code: 'EXPORT_SCOPE_REVOKED' } });
      return route.fulfill({ headers: { ...headers, 'Cache-Control': 'no-store' }, contentType: state.badFile ? 'text/html' : 'text/csv', body: state.badFile ? '<h1>Login</h1>' : 'amount\r\n-12.50\r\n' });
    } else { status = 404; data = { code: 'RESOURCE_NOT_FOUND' }; }
    return route.fulfill({ headers, status, json: data });
  }); return state;
}
test('period request retains its original filters and key after an uncertain outcome', async ({ page, context }) => {
  const state = await fixture(context); await page.goto(`/w/${w}/exports`); await page.getByLabel('From date').fill('2024-01-01'); await page.getByLabel('To date').fill('2024-12-31');
  state.uncertain = true; await page.getByRole('button', { name: 'Prepare CSV' }).click(); await expect(page.getByRole('button', { name: 'Retry original export request' })).toBeVisible(); await expect(page.getByLabel('From date')).toBeDisabled();
  state.uncertain = false; await page.getByRole('button', { name: 'Retry original export request' }).click(); await expect(page.getByRole('heading', { name: 'Your CSV export' })).toBeVisible();
  expect(state.writes[0]).toMatchObject({ body: { kind: 'TRANSACTIONS', filters: { from: '2024-01-01', to: '2024-12-31' } } }); expect(state.writes[0].key).toBe(state.writes[1].key);
});
test('account archive explains shared scope and requires acknowledgement and reauthentication', async ({ page, context }) => {
  const state = await fixture(context); await page.goto('/settings/data'); await expect(page.getByRole('heading', { name: 'Your data' })).toBeVisible();
  await page.getByLabel('Confirm your password').fill('synthetic password'); await page.getByRole('button', { name: 'Prepare account archive' }).click(); expect(state.writes).toHaveLength(0);
  await page.getByRole('checkbox').check(); await page.getByRole('button', { name: 'Prepare account archive' }).click(); await expect(page.getByRole('heading', { name: 'Your account archive' })).toBeVisible();
  expect(state.writes.map(item => item.path)).toEqual(['/auth/reauthentication', '/account-exports']); expect(state.writes[1].body).toEqual({ acknowledgedSharedScope: true }); expect(state.writes[1].key).toBeTruthy();
});
test('download uses an authenticated fetch and releases its temporary URL', async ({ page, context }) => {
  const state = await fixture(context); await page.addInitScript(() => { const original = URL.revokeObjectURL; Object.assign(window, { revokedExports: [] as string[] }); URL.revokeObjectURL = url => { (window as unknown as { revokedExports: string[] }).revokedExports.push(url); original.call(URL, url); }; });
  await page.goto('/exports/' + id); const download = page.waitForEvent('download'); await page.getByRole('button', { name: 'Download CSV', exact: true }).click();
  expect((await download).suggestedFilename()).toBe(`finance-export-${id}.csv`); expect(state.downloads).toBe(1);
  await expect.poll(() => page.evaluate(() => (window as unknown as { revokedExports: string[] }).revokedExports.length)).toBe(1);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([]); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
test('expired and failed files offer a new request without a download', async ({ page, context }) => {
  const state = await fixture(context); state.job.status = 'EXPIRED'; state.job.expiresAt = new Date(Date.now() - 1000).toISOString(); await page.goto('/exports/' + id);
  await expect(page.getByText('This export has expired.', { exact: true })).toBeVisible(); await expect(page.getByRole('button', { name: 'Download CSV' })).toHaveCount(0); expect(state.downloads).toBe(0);
  state.job.status = 'FAILED'; state.job.expiresAt = new Date(Date.now() + 86400000).toISOString(); await page.reload(); await expect(page.getByText('The export could not be completed.', { exact: true })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Request a fresh export' })).toBeVisible();
});
test('membership denial hides stored scope details and stops polling', async ({ page, context }) => {
  const state = await fixture(context); state.job.status = 'RUNNING'; await page.goto('/exports/' + id); await expect(page.getByText(/Preparing your file/)).toBeVisible(); state.deny = true;
  await expect(page.getByRole('heading', { name: 'Export unavailable' })).toBeVisible(); await expect(page.getByText('My finances — personal')).toHaveCount(0); const reads = state.reads; await page.waitForTimeout(3300); expect(state.reads).toBe(reads);
});
test('an HTML response is never downloaded as a financial file', async ({ page, context }) => {
  const state = await fixture(context); state.badFile = true; await page.goto('/exports/' + id); let downloads = 0; page.on('download', () => downloads++);
  await page.getByRole('button', { name: 'Download CSV', exact: true }).click(); await expect(page.getByRole('alert')).toBeVisible(); expect(downloads).toBe(0); await expect(page.getByText('The download has started. Store your copy privately.')).toHaveCount(0);
});
