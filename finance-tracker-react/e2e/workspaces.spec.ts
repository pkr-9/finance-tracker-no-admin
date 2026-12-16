import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001';
const personal = '00000000-0000-4000-8000-000000000002';
const household = '00000000-0000-4000-8000-000000000003';
const created = '00000000-0000-4000-8000-000000000004';
const csrf = 'c'.repeat(32);
const area = (id: string, name: string, kind: string, role = 'OWNER') => ({ id, name, kind, role, status: 'ACTIVE', currency: 'INR', timezone: 'Asia/Kolkata', version: 1, limits: {} });
async function mock(context: BrowserContext, member = false) {
  const state = { areas: [area(personal, 'Private life', 'PERSONAL'), area(household, 'Shared home', 'HOUSEHOLD', member ? 'MEMBER' : 'OWNER')], calls: [] as { path: string; method: string; body: Record<string, unknown>; key?: string }[], failCreate: false, stale: false };
  await context.route('http://localhost:8080/**', async route => {
    const request = route.request(); const path = new URL(request.url()).pathname.replace('/api/v1', ''); const method = request.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Access-Control-Expose-Headers': 'ETag', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const body = request.postDataJSON() as Record<string, unknown> | null;
    state.calls.push({ path, method, body: body ?? {}, key: request.headers()['idempotency-key'] });
    let status = 200; let result: unknown;
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: csrf, headerName: 'X-CSRF-TOKEN' };
    else if (method !== 'GET' && request.headers()['x-csrf-token'] !== csrf) { status = 403; result = { code: 'CSRF_INVALID' }; }
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], registrationOpen: true, capabilities: ['WORKSPACES'] };
    else if (path === '/workspaces' && method === 'GET') result = { items: state.areas, nextCursor: null };
    else if (path === '/workspaces' && method === 'POST') {
      if (!state.areas.some(a => a.id === created)) state.areas.push(area(created, String(body?.name), String(body?.kind)));
      if (state.failCreate) { state.failCreate = false; await route.abort('failed'); return; }
      status = 201; result = state.areas.find(a => a.id === created);
    } else if (path.endsWith('/members')) result = { adults: [{ userId: actor, participantId: actor, displayName: 'Synthetic Adult', role: member ? 'MEMBER' : 'OWNER', version: 1 }], dependents: [], nextCursor: null };
    else if (path.endsWith('/invitations')) result = { items: [], nextCursor: null };
    else if (path === '/invitations/resolve') result = { householdName: 'Invited home', inviterDisplayName: 'Another adult', expiresAt: new Date(Date.now() + 86400000).toISOString(), sharingSummary: 'Shared household spending is visible. Your private records remain private.' };
    else if (path === '/invitations/acceptance') { const joined = area(created, 'Invited home', 'HOUSEHOLD', 'MEMBER'); state.areas.push(joined); result = joined; }
    else if (path.startsWith('/workspaces/')) {
      const selected = state.areas.find(a => a.id === path.split('/')[2]);
      if (!selected) { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
      else if (method === 'PATCH' && state.stale) { status = 412; result = { code: 'STALE_VERSION' }; }
      else { if (method === 'PATCH') Object.assign(selected, body, { version: selected.version + 1 }); result = selected; }
    } else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, contentType: 'application/json', body: JSON.stringify(result) });
  });
  return state;
}
test('area setup and switching clear previous drafts and expose private/shared scope', async ({ page, context }) => {
  await mock(context); await page.goto('/areas'); await page.getByRole('link', { name: 'Private life', exact: true }).click();
  await expect(page.getByRole('complementary', { name: 'Current finance area' })).toContainText('Private personal area');
  await page.getByLabel('Area name', { exact: true }).fill('Unsaved private name');
  await page.getByRole('link', { name: 'Change area', exact: true }).click(); await page.getByRole('link', { name: 'Shared home', exact: true }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Shared home'); await expect(page.getByLabel('Area name', { exact: true })).toHaveValue('Shared home');
  await expect(page.getByRole('complementary', { name: 'Current finance area' })).toContainText('Shared household');
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  expect(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme'))).toEqual([]);
});
test('members cannot see owner controls and unknown areas stay unavailable', async ({ page, context }) => {
  await mock(context, true); await page.goto(`/w/${household}/settings`);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Shared home'); await expect(page.getByRole('heading', { name: 'Household members' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Send invitation' })).toHaveCount(0); await expect(page.getByRole('button', { name: 'Save area settings' })).toHaveCount(0);
  await page.goto(`/w/${created}/settings`); await expect(page.getByRole('heading', { level: 1 })).toHaveText('Area unavailable');
});
test('invitation fragment survives initial session bootstrap and needs explicit review and acceptance', async ({ page, context }) => {
  const state = await mock(context); const token = 'i'.repeat(43); await page.goto('/join-household#token=' + token);
  await expect(page).toHaveURL(/join-household$/); await expect(page.getByRole('button', { name: 'Review invitation' })).toBeVisible();
  expect(state.calls.some(c => c.path === '/invitations/resolve')).toBe(false);
  await page.getByRole('button', { name: 'Review invitation' }).click(); await expect(page.getByRole('heading', { name: 'Invited home' })).toBeVisible();
  expect(state.calls.some(c => c.path === '/invitations/acceptance')).toBe(false);
  await page.getByRole('checkbox', { name: /understand what household/ }).check(); await page.getByRole('button', { name: 'Accept invitation' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Invited home');
  expect(state.calls.find(c => c.path === '/invitations/acceptance')?.key).toMatch(/^[0-9a-f-]{36}$/);
  expect(await page.evaluate(() => sessionStorage.length)).toBe(0);
});
test('uncertain area creation reuses the original intent', async ({ page, context }) => {
  const state = await mock(context); state.failCreate = true; await page.goto('/areas');
  await page.getByLabel('Area type').selectOption('FREELANCE'); await page.getByLabel('Area name', { exact: true }).fill('Independent work');
  await page.getByRole('button', { name: 'Create area' }).click(); await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible();
  await expect(page.getByLabel('Area name', { exact: true })).toBeDisabled(); await page.getByRole('button', { name: 'Retry saved request' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Independent work');
  const writes = state.calls.filter(c => c.path === '/workspaces' && c.method === 'POST'); expect(writes).toHaveLength(2); expect(writes[0].key).toBe(writes[1].key); expect(writes[0].body).toEqual(writes[1].body);
});
test('stale area edit keeps the local draft until explicit reload', async ({ page, context }) => {
  const state = await mock(context); state.stale = true; await page.goto(`/w/${personal}/settings`);
  await page.getByLabel('Area name', { exact: true }).fill('Local draft'); await page.getByRole('button', { name: 'Save area settings' }).click();
  await expect(page.getByRole('alert')).toContainText('This record changed'); await expect(page.getByLabel('Area name', { exact: true })).toHaveValue('Local draft');
});
