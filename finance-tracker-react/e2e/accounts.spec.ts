import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001';
const w = '00000000-0000-4000-8000-000000000002';
const other = '00000000-0000-4000-8000-000000000003';
const id = '00000000-0000-4000-8000-000000000004';
const categoryId = '00000000-0000-4000-8000-000000000005';
const csrf = 'c'.repeat(32);
const account = { id, name: 'Card', type: 'CREDIT_CARD', currency: 'INR', archived: false, position: '-1200.50', owedAmount: '1200.50', asOf: '2026-11-03', version: 2, openingDate: '2024-01-01', openingBalance: '-1200.50', openingEventId: id, openingHistory: [{ id, version: 1, date: '2024-01-01', amount: '-1200.50', reason: null, recordedAt: '2026-11-03T10:00:00Z' }], moreOpeningHistory: false };
async function mock(context: BrowserContext, member = false) {
  const state = { accounts: [] as typeof account[], categories: [{ id: categoryId, name: 'Uncategorized', applicableTo: 'EXPENSE', archived: false, defaultCategory: true, version: 1 }], calls: [] as { path: string; method: string; body: Record<string, unknown>; key?: string; etag?: string }[], uncertain: false, stale: false };
  const areas = [w, other].map((area, index) => ({ id: area, name: index ? 'Other area' : 'Home', kind: index ? 'PERSONAL' : 'HOUSEHOLD', role: member && !index ? 'MEMBER' : 'OWNER', status: 'ACTIVE', currency: 'INR', timezone: 'Asia/Kolkata', version: 1, limits: {} }));
  await context.route('http://localhost:8080/**', async route => {
    const request = route.request(); const url = new URL(request.url()); const path = url.pathname.replace('/api/v1', ''); const method = request.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Access-Control-Expose-Headers': 'ETag', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const body = request.postDataJSON() as Record<string, unknown> | null;
    state.calls.push({ path, method, body: body ?? {}, key: request.headers()['idempotency-key'], etag: request.headers()['if-match'] });
    let result: unknown; let status = 200;
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: csrf, headerName: 'X-CSRF-TOKEN' };
    else if (method !== 'GET' && request.headers()['x-csrf-token'] !== csrf) { status = 403; result = { code: 'CSRF_INVALID' }; }
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['ACCOUNTS', 'CATEGORIES'] };
    else if (path === '/workspaces') result = { items: areas };
    else if (path === `/workspaces/${w}` || path === `/workspaces/${other}`) result = areas.find(a => a.id === path.split('/')[2]);
    else if (path.endsWith('/accounts') && method === 'GET') result = path.includes(other) ? [] : state.accounts.filter(a => url.searchParams.get('includeArchived') === 'true' || !a.archived);
    else if (path.endsWith('/accounts') && method === 'POST') {
      if (!state.accounts.length) state.accounts.push({ ...account, name: String(body?.name), type: String(body?.type), position: String(body?.openingBalance), openingBalance: String(body?.openingBalance), openingDate: String(body?.openingDate) });
      if (state.uncertain) { state.uncertain = false; await route.abort('failed'); return; }
      status = 201; result = state.accounts[0];
    } else if (path.includes('/accounts/') && (method === 'PATCH' || path.endsWith('/opening-correction'))) {
      if (state.stale) { status = 412; result = { code: 'STALE_VERSION' }; }
      else { Object.assign(state.accounts[0], body, { version: state.accounts[0].version + 1 }); result = path.endsWith('/opening-correction') ? { account: state.accounts[0] } : state.accounts[0]; }
    } else if (path.includes('/accounts/')) result = state.accounts[0];
    else if (path.endsWith('/categories') && method === 'GET') result = state.categories.filter(c => url.searchParams.get('includeArchived') === 'true' || !c.archived);
    else if (path.endsWith('/categories') && method === 'POST') { const c = { id, name: String(body?.name), applicableTo: String(body?.applicableTo), archived: false, defaultCategory: false, version: 1 }; state.categories.push(c); status = 201; result = c; }
    else if (path.includes('/categories/') && method === 'PATCH') { const c = state.categories.find(c => c.id === path.split('/').at(-1))!; Object.assign(c, body, { version: c.version + 1 }); result = c; }
    else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, contentType: 'application/json', body: JSON.stringify(result) });
  });
  return state;
}
test('card setup sends decimal strings and safely retries an uncertain save', async ({ page, context }) => {
  const state = await mock(context); state.uncertain = true; await page.goto(`/w/${w}/accounts`);
  await page.getByLabel('Account name', { exact: true }).fill('Everyday card'); await page.getByRole('combobox', { name: 'Account type', exact: true }).selectOption('CREDIT_CARD');
  await page.getByLabel('Opening balance (INR)', { exact: true }).fill('-1200.50'); await page.getByLabel('Opening date', { exact: true }).fill('2024-01-01');
  await page.getByRole('button', { name: 'Create account', exact: true }).click(); await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible();
  await expect(page.getByLabel('Account name', { exact: true })).toBeDisabled(); await page.getByRole('button', { name: 'Retry saved request' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Everyday card'); await expect(page.getByText(/Amount owed:/)).toContainText('₹1,200.50');
  const writes = state.calls.filter(c => c.path.endsWith('/accounts') && c.method === 'POST'); expect(writes).toHaveLength(2); expect(writes[0].key).toBe(writes[1].key); expect(writes[0].body).toEqual(writes[1].body); expect(writes[0].body.openingBalance).toBe('-1200.50');
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
test('opening conflict preserves the draft and uses an account ETag', async ({ page, context }) => {
  const state = await mock(context); state.accounts.push({ ...account }); state.stale = true; await page.goto(`/w/${w}/accounts/${id}`);
  await page.getByLabel('Corrected opening balance (INR)').fill('-1100.25'); await page.getByLabel('Reason for correction').fill('Statement checked');
  await page.getByRole('button', { name: 'Save opening correction' }).click(); await expect(page.getByRole('alert')).toContainText('This record changed');
  await expect(page.getByLabel('Corrected opening balance (INR)')).toHaveValue('-1100.25');
  const write = state.calls.find(c => c.path.endsWith('/opening-correction'))!; expect(write.etag).toBe('"2"'); expect(write.body.openingDate).toBe('2024-01-01'); expect(write.key).toMatch(/^[0-9a-f-]{36}$/);
});

test('reconstructed accounts explain the unverified balance and offer reconciliation', async ({ page, context }) => {
  const state = await mock(context);
  state.accounts.push(Object.assign({ ...account, name: 'Unassigned legacy account', type: 'CASH', position: '776.56', openingBalance: '0.00' }, { legacyReconstructed: true }));
  await page.goto(`/w/${w}/accounts`);
  await expect(page.getByText(/Legacy accounts show reconstructed activity/)).toBeVisible();
  await page.getByRole('link', { name: 'Unassigned legacy account', exact: true }).click();
  await expect(page.getByText(/initial zero is a reference point/)).toBeVisible();
  await expect(page.getByRole('link', { name: 'Reconcile statement' })).toHaveAttribute('href', `/w/${w}/accounts/${id}/reconcile`);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});
test('archiving preserves account details and can be reversed', async ({ page, context }) => {
  const state = await mock(context); state.accounts.push({ ...account }); await page.goto(`/w/${w}/accounts/${id}`);
  await page.getByLabel('Archive this account').check(); await page.getByRole('button', { name: 'Save account settings' }).click(); await expect(page.getByText('CREDIT CARD · Archived', { exact: false })).toBeVisible();
  await page.getByRole('link', { name: 'Accounts', exact: true }).click(); await expect(page.getByRole('link', { name: 'Card', exact: true })).toHaveCount(0);
  await page.getByLabel('Show archived accounts').check(); await page.getByRole('link', { name: 'Card', exact: true }).click();
  await page.getByLabel('Archive this account').uncheck(); await page.getByRole('button', { name: 'Save account settings' }).click();
  await expect(page.getByText('CREDIT CARD · Archived', { exact: false })).toHaveCount(0); expect(state.accounts[0].position).toBe('-1200.50');
});
test('category create rename archive and protected defaults', async ({ page, context }) => {
  await mock(context); await page.goto(`/w/${w}/categories`); await expect(page.getByRole('button', { name: 'Edit Uncategorized' })).toHaveCount(0);
  await page.getByLabel('New category name').fill('Food'); await page.getByRole('button', { name: 'Create category' }).click();
  await page.getByRole('button', { name: 'Edit Food' }).click(); await page.getByLabel('Category name', { exact: true }).fill('Groceries'); await page.getByLabel('Archive this category').check(); await page.getByRole('button', { name: 'Save category' }).click();
  await expect(page.getByRole('heading', { name: 'Groceries', exact: true })).toHaveCount(0); await page.getByLabel('Show archived categories').check(); await expect(page.getByRole('heading', { name: 'Groceries', exact: true })).toBeVisible();
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});
test('household members can read but cannot configure accounts or categories', async ({ page, context }) => {
  const state = await mock(context, true); state.accounts.push({ ...account }); await page.goto(`/w/${w}/accounts`);
  await expect(page.getByRole('button', { name: 'Create account' })).toHaveCount(0); await expect(page.getByText(/Every household member/)).toBeVisible();
  await page.getByRole('link', { name: 'Card', exact: true }).click(); await expect(page.getByRole('heading', { name: 'Opening history' })).toBeVisible(); await expect(page.getByRole('button', { name: 'Save opening correction' })).toHaveCount(0);
  await page.getByRole('link', { name: 'Categories', exact: true }).click(); await expect(page.getByRole('button', { name: 'Create category' })).toHaveCount(0);
});
test('invalid money stays local and changing area clears the draft', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/accounts`); await page.getByLabel('Account name', { exact: true }).fill('Private draft'); await page.getByLabel('Opening balance (INR)').fill('1.001');
  await page.getByRole('button', { name: 'Create account' }).click(); await expect(page.getByRole('alert')).toContainText('two decimal places'); expect(state.calls.some(c => c.path.endsWith('/accounts') && c.method === 'POST')).toBe(false);
  await page.getByRole('link', { name: 'Change area', exact: true }).click(); await page.getByRole('link', { name: 'Other area', exact: true }).click(); await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await expect(page.getByLabel('Account name', { exact: true })).toHaveValue(''); await expect(page.getByLabel('Opening balance (INR)')).toHaveValue('0.00');
  expect(await page.evaluate(() => Object.keys(localStorage).filter(key => key !== 'finance-theme'))).toEqual([]); expect(await page.evaluate(() => sessionStorage.length)).toBe(0);
});
