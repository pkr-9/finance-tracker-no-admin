import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001', w = '00000000-0000-4000-8000-000000000002', other = '00000000-0000-4000-8000-000000000003';
const id = '00000000-0000-4000-8000-000000000004', a = '00000000-0000-4000-8000-000000000005', c = '00000000-0000-4000-8000-000000000006';
const opening = { id: a, name: 'Bank', type: 'BANK', currency: 'INR', archived: false, position: '100.00', owedAmount: '0.00', asOf: '2026-11-04', version: 2, openingDate: '2024-01-01', openingBalance: '100.00', openingEventId: a, openingHistory: [], moreOpeningHistory: false };
const transaction = { id, workspaceId: w, type: 'EXPENSE', status: 'POSTED', date: '2024-02-01', title: 'Groceries', amount: '100.00', currency: 'INR', notes: 'Receipt', source: 'MANUAL', version: 1, createdByDisplay: 'Synthetic Adult', createdAt: '2026-11-04T01:00:00Z', updatedAt: '2026-11-04T01:00:00Z', postings: [{ accountId: a, accountName: 'Bank', signedAmount: '-100.00', effectiveDate: '2024-02-01', reversal: false }], reportEffects: [{ categoryId: c, categoryName: 'Food', effectType: 'CONSUMPTION', signedAmount: '100.00', effectiveDate: '2024-02-01', reversal: false }], linkedResources: [], availableActions: ['EDIT', 'REFUND', 'VOID'], blockers: [], refundableAmount: '100.00', operationGroupId: null };
async function mock(context: BrowserContext) {
  const state = { transaction: structuredClone(transaction), calls: [] as { path: string; method: string; body: Record<string, unknown>; key?: string; etag?: string; query: string }[], uncertain: false, stale: false };
  const areas = [w, other].map((id, i) => ({ id, name: i ? 'Business' : 'Personal', kind: i ? 'FREELANCE' : 'PERSONAL', role: 'OWNER', status: 'ACTIVE', currency: 'INR', timezone: 'Asia/Kolkata', version: 1, limits: {} }));
  await context.route('http://localhost:8080/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname.replace('/api/v1', ''), method = request.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const body = request.postDataJSON() as Record<string, unknown> | null;
    state.calls.push({ path, method, body: body ?? {}, key: request.headers()['idempotency-key'], etag: request.headers()['if-match'], query: url.search });
    let result: unknown; let status = 200;
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['TRANSACTIONS'] };
    else if (path === '/workspaces') result = { items: areas };
    else if (areas.some(a => path === `/workspaces/${a.id}`)) result = areas.find(a => path.endsWith(a.id));
    else if (path.endsWith('/accounts')) result = [{ ...opening, name: path.includes(other) ? 'Business bank' : 'Bank' }, { ...opening, id: c, name: 'Card', type: 'CREDIT_CARD' }];
    else if (path.endsWith('/categories')) result = [{ id: c, name: 'Food', applicableTo: 'EXPENSE', archived: false, defaultCategory: false, version: 1 }, { id: a, name: 'Salary', applicableTo: 'INCOME', archived: false, defaultCategory: false, version: 1 }];
    else if (path.endsWith('/reconciliation-preview')) result = { calculatedBalance: '100.00', difference: '-20.00', accountVersion: 2 };
    else if (path.endsWith('/reconciliations')) { if (state.uncertain) { state.uncertain = false; await route.abort('failed'); return; } status = 201; result = { id, difference: '-20.00' }; }
    else if (path.includes('/accounts/')) result = opening;
    else if (path.endsWith('/history')) result = { items: [{ id, version: 1, type: state.transaction.type, amount: state.transaction.amount, date: '2024-02-01', title: state.transaction.title, reason: null, notes: 'Receipt', recordedAt: '2026-11-04T01:00:00Z', actorDisplay: 'Synthetic Adult', postings: state.transaction.postings, reportEffects: [] }], nextCursor: null };
    else if (path.endsWith('/void-preview')) result = { allowed: true, blockers: [], affectedReports: ['Account positions', 'Spending on original dates'], version: state.transaction.version };
    else if (path.endsWith('/void')) { state.transaction.status = 'VOIDED'; state.transaction.availableActions = []; result = state.transaction; }
    else if (path.endsWith('/refunds')) { state.transaction = { ...state.transaction, id: c, type: 'REFUND', title: 'Refund: Groceries', amount: String(body?.amount), availableActions: ['VOID'] }; status = 201; result = state.transaction; }
    else if (path === '/owned-area-transfers' || path.startsWith('/owned-area-transfers/')) { status = method === 'POST' ? 201 : 200; result = { id, version: 1, status: 'POSTED', from: { ...transaction, type: 'TRANSFER_LEG', amount: '25.00' }, to: { ...transaction, id: c, workspaceId: other, type: 'TRANSFER_LEG', amount: '25.00' } }; }
    else if (path.endsWith('/transactions') && method === 'GET') result = { items: [state.transaction], nextCursor: null, from: '2024-02-01', to: '2024-02-28' };
    else if (path.endsWith('/transactions') && method === 'POST') {
      Object.assign(state.transaction, body); status = 201; result = state.transaction;
      if (state.uncertain) { state.uncertain = false; await route.abort('failed'); return; }
    } else if (path.includes('/transactions/') && method === 'PATCH') {
      if (state.stale) { status = 412; result = { code: 'STALE_VERSION' }; }
      else { Object.assign(state.transaction, body, { version: state.transaction.version + 1 }); result = state.transaction; }
    } else if (path.endsWith('/transfers') && method === 'POST') { status = 201; Object.assign(state.transaction, { type: 'TRANSFER', title: 'Transfer', amount: body?.amount, availableActions: ['VOID', 'EDIT_TRANSFER'], reportEffects: [] }); result = state.transaction; }
    else if (path.includes('/transactions/')) result = state.transaction;
    else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, contentType: 'application/json', body: JSON.stringify(result) });
  }); return state;
}
test('manual entry retains decimal strings and uncertain retry intent', async ({ page, context }) => {
  const state = await mock(context); state.uncertain = true; await page.goto(`/w/${w}/transactions`);
  await page.getByRole('combobox', { name: 'Transaction type', exact: true }).selectOption('EXPENSE');
  await page.getByRole('combobox', { name: 'Account', exact: true }).selectOption(a); await page.getByRole('combobox', { name: 'Category', exact: true }).selectOption(c);
  await page.getByLabel('Title', { exact: true }).fill('Groceries'); await page.getByLabel('Amount (INR)', { exact: true }).fill('750.25'); await page.getByLabel('Date', { exact: true }).fill('2024-02-01');
  await page.getByRole('button', { name: 'Save transaction' }).click(); await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible(); await page.getByRole('button', { name: 'Retry saved request' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Groceries');
  const writes = state.calls.filter(c => c.method === 'POST' && c.path.endsWith('/transactions')); expect(writes).toHaveLength(2); expect(writes[0].key).toBe(writes[1].key); expect(writes[0].body).toEqual(writes[1].body); expect(writes[0].body.amount).toBe('750.25');
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
test('correction conflict keeps the draft and history visible', async ({ page, context }) => {
  const state = await mock(context); state.stale = true; await page.goto(`/w/${w}/transactions/${id}`); await page.getByRole('button', { name: 'Edit transaction' }).click();
  const form = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Correct transaction' }) });
  await form.getByLabel('Amount (INR)').fill('120.00'); await form.getByLabel('Reason', { exact: true }).fill('Receipt corrected'); await form.getByRole('button', { name: 'Save correction' }).click();
  await expect(form.getByRole('alert')).toContainText('This record changed'); await expect(form.getByLabel('Amount (INR)')).toHaveValue('120.00');
  expect(state.calls.find(c => c.method === 'PATCH')?.etag).toBe('"1"'); await expect(page.getByRole('heading', { name: 'Revision history' })).toBeVisible();
});
test('refund and void use distinct explained workflows', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/transactions/${id}`);
  const form = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Record a refund' }) });
  await form.getByLabel('Amount (INR)').fill('25'); await form.getByLabel('Date', { exact: true }).fill('2024-02-02'); await form.getByLabel('Reason', { exact: true }).fill('Partial return'); await form.getByRole('button', { name: 'Save refund' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Refund: Groceries'); await page.getByRole('button', { name: 'Review void' }).click(); await page.getByLabel('Reason', { exact: true }).fill('Mistake'); await page.getByRole('button', { name: 'Confirm void' }).click();
  await expect(page.getByText(/REFUND · VOIDED/)).toBeVisible(); expect(state.calls.find(c => c.path.endsWith('/void'))?.etag).toBe('"1"');
});
test('reconciliation confirms the preview version and clears an edited preview', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/accounts/${a}/reconcile`); await page.getByLabel('Statement balance (INR)').fill('80'); await page.getByLabel('Statement date').fill('2024-02-01'); await page.getByRole('button', { name: 'Preview difference' }).click();
  await expect(page.getByRole('heading', { name: 'Review statement difference' })).toBeVisible(); await page.getByLabel('Statement balance (INR)').fill('90'); await expect(page.getByRole('button', { name: 'Confirm reconciliation' })).toHaveCount(0);
  await page.getByLabel('Statement balance (INR)').fill('80'); await page.getByRole('button', { name: 'Preview difference' }).click(); await page.getByLabel('Reason', { exact: true }).fill('Statement checked'); await page.getByRole('button', { name: 'Confirm reconciliation' }).click(); await expect(page.getByText('Reconciliation saved.')).toBeVisible();
  const write = state.calls.find(c => c.path.endsWith('/reconciliations'))!; expect(write.etag).toBe('"2"'); expect(write.body.statementBalance).toBe('80.00'); expect(write.key).toBeTruthy();
});
test('transfer between owned areas sends both scopes', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/transfers`); await page.getByRole('combobox', { name: 'Destination area' }).selectOption(other);
  await page.getByRole('combobox', { name: 'From account' }).selectOption(a); await page.getByRole('combobox', { name: 'To account' }).selectOption(a); await page.getByLabel('Amount (INR)').fill('25'); await page.getByLabel('Date', { exact: true }).fill('2024-02-01'); await page.getByRole('button', { name: 'Save transfer' }).click();
  await expect(page.getByRole('heading', { name: 'Transfer between your areas' })).toBeVisible(); expect(state.calls.find(c => c.method === 'POST' && c.path === '/owned-area-transfers')?.body).toMatchObject({ fromWorkspaceId: w, toWorkspaceId: other, amount: '25.00' });
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});
test('filters stay scoped and excessive precision stays local', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/transactions`); await page.getByLabel('Search titles').fill('rent'); await page.getByLabel('From date').fill('2024-02-01'); await page.getByLabel('To date').fill('2024-02-28'); await page.getByRole('button', { name: 'Apply filters' }).click();
  await expect.poll(() => state.calls.filter(c => c.path.endsWith('/transactions') && c.method === 'GET').at(-1)?.query).toContain('q=rent');
  await page.getByRole('combobox', { name: 'Account', exact: true }).selectOption(a); await page.getByRole('combobox', { name: 'Category', exact: true }).selectOption(a); await page.getByLabel('Title', { exact: true }).fill('Salary'); await page.getByLabel('Amount (INR)').fill('1.001'); await page.getByRole('button', { name: 'Save transaction' }).click();
  await expect(page.getByRole('alert')).toContainText('two decimal places'); expect(state.calls.some(c => c.method === 'POST' && c.path.endsWith('/transactions'))).toBe(false);
});

test('uncertain reconciliation freezes the reviewed statement until retry', async ({ page, context }) => {
  const state = await mock(context); state.uncertain = true; await page.goto(`/w/${w}/accounts/${a}/reconcile`);
  await page.getByLabel('Statement balance (INR)').fill('80'); await page.getByRole('button', { name: 'Preview difference' }).click(); await page.getByLabel('Reason', { exact: true }).fill('Checked statement'); await page.getByRole('button', { name: 'Confirm reconciliation' }).click();
  await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible(); await expect(page.getByLabel('Statement balance (INR)')).toBeDisabled(); await expect(page.getByRole('button', { name: 'Preview difference' })).toBeDisabled();
  await page.getByRole('button', { name: 'Retry saved request' }).click(); await expect(page.getByText('Reconciliation saved.')).toBeVisible(); await expect(page.getByLabel('Statement balance (INR)')).toBeEnabled();
  const writes = state.calls.filter(c => c.path.endsWith('/reconciliations')); expect(writes).toHaveLength(2); expect(writes[0].key).toBe(writes[1].key); expect(writes[0].body).toEqual(writes[1].body);
});
