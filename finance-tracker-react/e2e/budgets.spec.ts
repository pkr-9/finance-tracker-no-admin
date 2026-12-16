import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001', w = '00000000-0000-4000-8000-000000000002', c = '00000000-0000-4000-8000-000000000003', extra = '00000000-0000-4000-8000-000000000004', id = '00000000-0000-4000-8000-000000000005';
const initial = { id, categoryId: c, categoryName: 'Groceries', categoryArchived: false, month: '2024-02', limit: '1000.00', spent: '800.00', remaining: '200.00', percentUsed: '80.00' as string | null, state: 'BELOW', alertsEnabled: true, alertThresholdPercent: 80, version: 1 };
async function mock(context: BrowserContext) {
  const state = { budgets: [{ ...initial }], denied: false, role: 'OWNER', lostCreate: false, stale: false, removed: false, writes: [] as { method: string; body: string | null; key?: string; etag?: string }[], reads: [] as string[] };
  await context.route('http://localhost:8080/api/v1/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname.replace('/api/v1', ''), method = request.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const area = { id: w, name: 'Personal', kind: 'PERSONAL', role: state.role, currency: 'INR', timezone: 'Asia/Kolkata', status: 'ACTIVE', version: 1 };
    let result: unknown; let status = 200;
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['BUDGETS'] };
    else if (path === '/workspaces') result = { items: [area] };
    else if (path === `/workspaces/${w}`) result = area;
    else if (path.endsWith('/categories')) result = [{ id: c, name: 'Groceries', applicableTo: 'EXPENSE', archived: state.budgets[0]?.categoryArchived ?? false }, { id: extra, name: 'Travel', applicableTo: 'EXPENSE', archived: false }];
    else if (path.endsWith('/accounts')) result = [];
    else if (path.endsWith('/transactions')) { state.reads.push(url.search); result = { from: url.searchParams.get('from'), to: url.searchParams.get('to'), items: [], nextCursor: null }; }
    else if (path.includes('/budgets') && method === 'GET') { state.reads.push(url.search); result = state.budgets.filter(b => b.month === url.searchParams.get('month')); if (state.denied) { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; } }
    else if (path.includes('/budgets')) {
      state.writes.push({ method, body: request.postData(), key: request.headers()['idempotency-key'], etag: request.headers()['if-match'] });
      if (method === 'POST') { if (state.lostCreate && state.writes.length === 1) { await route.abort(); return; } const body = request.postDataJSON(); const created = { ...initial, ...body, id: extra, categoryName: 'Travel', spent: '0.00', remaining: body.limit, percentUsed: '0.00' }; state.budgets.push(created); result = created; status = 201; }
      else if (method === 'PATCH') { if (state.stale) { status = 412; result = { code: 'STALE_VERSION' }; } else { state.budgets[0] = { ...state.budgets[0], ...request.postDataJSON(), version: state.budgets[0].version + 1 }; result = state.budgets[0]; } }
      else { state.budgets = []; state.removed = true; status = 204; }
    } else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, ...(status === 204 ? {} : { contentType: 'application/json', body: JSON.stringify(result) }) });
  }); return state;
}
const open = `/w/${w}/budgets?month=2024-02`;
test('exact progress states, refunds and zero limits are readable and accessible on both viewports', async ({ page, context }) => {
  const state = await mock(context); await page.goto(open);
  await expect(page.getByText('Below budget', { exact: true })).toBeVisible(); await expect(page.getByText('80.00% used', { exact: false })).toBeVisible();
  state.budgets[0] = { ...initial, spent: '1000.00', remaining: '0.00', percentUsed: '100.00', state: 'REACHED' }; await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await expect(page.getByText('Limit reached', { exact: true })).toBeVisible();
  state.budgets[0] = { ...initial, spent: '1000.01', remaining: '-0.01', percentUsed: '100.00', state: 'EXCEEDED' }; await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await expect(page.getByText('Limit exceeded', { exact: true })).toBeVisible(); await expect(page.getByText('−₹0.01', { exact: true })).toBeVisible();
  state.budgets[0] = { ...initial, spent: '-100.00', remaining: '1100.00', percentUsed: '-10.00' }; await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await expect(page.getByText('₹1,100.00', { exact: true })).toBeVisible(); await expect(page.getByRole('progressbar')).toHaveAttribute('value', '0');
  state.budgets[0] = { ...initial, limit: '0.00', spent: '0.00', remaining: '0.00', percentUsed: null, state: 'REACHED' }; await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await expect(page.getByText('A zero limit has no percentage.', { exact: false })).toBeVisible(); await expect(page.getByRole('progressbar')).toHaveCount(0);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
test('month and category drill-down preserve exact leap-month filters through refresh and history', async ({ page, context }) => {
  const state = await mock(context); await page.goto(open); await page.getByRole('link', { name: 'Groceries spending: ₹800.00. View transactions' }).click();
  await expect(page.getByLabel('From date')).toHaveValue('2024-02-01'); await expect(page.getByLabel('To date')).toHaveValue('2024-02-29'); await expect(page.getByLabel('Filter category')).toHaveValue(c); await expect(page).toHaveURL(/reportMeasure=CONSUMPTION/);
  await page.reload(); await expect(page.getByLabel('To date')).toHaveValue('2024-02-29'); await page.goBack(); await expect(page.getByLabel('Budget month')).toHaveValue('2024-02');
  await page.getByLabel('Budget month').fill('2024-03'); await page.getByRole('button', { name: 'View month', exact: true }).click(); await expect(page.getByText('No budgets for this month yet.')).toBeVisible();
  await page.reload(); await expect(page.getByLabel('Budget month')).toHaveValue('2024-03'); expect(state.reads.some(r => r.includes('month=2024-03'))).toBe(true);
});
test('uncertain creation freezes fields and retries the same key and exact decimal body', async ({ page, context }) => {
  const state = await mock(context); state.lostCreate = true; await page.goto(open); await page.getByLabel('Budget category').selectOption(extra); await page.getByLabel('Monthly limit (INR)').fill('999999999.99'); await page.getByRole('button', { name: 'Create budget', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Retry saved budget request' })).toBeVisible(); await expect(page.getByLabel('Monthly limit (INR)')).toBeDisabled();
  await page.getByRole('button', { name: 'Retry saved budget request' }).click(); await expect(page.getByRole('heading', { name: 'Travel', exact: true })).toBeVisible();
  expect(state.writes).toHaveLength(2); expect(state.writes[0].key).toBeTruthy(); expect(state.writes[0]).toEqual(state.writes[1]); expect(JSON.parse(state.writes[1].body!).limit).toBe('999999999.99');
});
test('stale editing preserves the draft until explicit reload and uses the new version', async ({ page, context }) => {
  const state = await mock(context); await page.goto(open); await page.getByRole('button', { name: 'Edit Groceries budget' }).click(); const edit = page.locator('article').getByLabel('Monthly limit (INR)'); await edit.fill('1500.00');
  state.stale = true; state.budgets[0] = { ...initial, limit: '1200.00', version: 2 }; await page.getByRole('button', { name: 'Save budget changes' }).click();
  await expect(page.getByRole('button', { name: 'Discard draft and reload saved budget' })).toBeVisible(); await expect(edit).toHaveValue('1500.00');
  await page.getByRole('button', { name: 'Discard draft and reload saved budget' }).click(); await expect(edit).toHaveValue('1200.00'); state.stale = false; await edit.fill('1500.00'); await page.getByRole('button', { name: 'Save budget changes' }).click(); await expect(page.getByRole('button', { name: 'Edit Groceries budget' })).toBeVisible();
  expect(state.writes.map(r => r.etag)).toEqual(['"1"', '"2"']);
});
test('members have read-only budgets and revoked reads remove cached totals', async ({ page, context }) => {
  const state = await mock(context); state.role = 'MEMBER'; await page.goto(open); await expect(page.getByText('Below budget', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /Edit .* budget|Remove .* budget|Create budget/ })).toHaveCount(0);
  state.denied = true; await page.getByRole('button', { name: 'Reload saved budgets' }).click(); await expect(page.getByRole('alert')).toBeVisible(); await expect(page.getByText('Below budget', { exact: true })).toHaveCount(0); await expect(page.getByText('₹800.00', { exact: true })).toHaveCount(0);
});
test('archived categories retain editable budgets and removal requires confirmation and an ETag', async ({ page, context }) => {
  const state = await mock(context); state.budgets[0].categoryArchived = true; await page.goto(open); await expect(page.getByRole('heading', { name: 'Groceries (archived)', exact: true })).toBeVisible();
  await expect(page.getByLabel('Budget category').locator('option', { hasText: 'Groceries' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Remove Groceries budget' }).click(); expect(state.writes).toHaveLength(0); await page.getByRole('button', { name: 'Keep budget' }).click(); expect(state.removed).toBe(false);
  await page.getByRole('button', { name: 'Remove Groceries budget' }).click(); await page.getByRole('button', { name: 'Confirm removal' }).click(); await expect(page.getByText('No budgets for this month yet.')).toBeVisible(); expect(state.writes).toEqual([{ method: 'DELETE', body: null, key: undefined, etag: '"1"' }]);
});
test('invalid month URLs do not issue budget requests or display stale data', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/budgets?month=2024-2`); await expect(page.getByText('Choose a valid month using YYYY-MM.')).toBeVisible(); expect(state.reads).toEqual([]);
});
