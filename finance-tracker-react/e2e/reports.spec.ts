import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001', w = '00000000-0000-4000-8000-000000000002', other = '00000000-0000-4000-8000-000000000003';
const a = '00000000-0000-4000-8000-000000000004', c = '00000000-0000-4000-8000-000000000005', event = '00000000-0000-4000-8000-000000000006';
const metric = (amount: string, reportMeasure: string, workspaceId = w, accountId: string | null = null, categoryId: string | null = null, from = '2024-02-01', to = '2024-02-29') => ({ amount, available: true, definition: reportMeasure === 'PERIOD_SURPLUS' ? 'Actual income minus recorded spending. Not an account balance.' : 'Recorded activity for the selected scope.', drillDown: { workspaceId, accountId, categoryId, from, to, reportMeasure } });
const supplement = (group: string) => ({ group, status: 'NOT_AVAILABLE', sources: [] });
const areas = [w, other].map((id, i) => ({ id, name: i ? 'Shared home' : 'Personal', kind: i ? 'HOUSEHOLD' : 'PERSONAL', role: 'OWNER', status: 'ACTIVE', currency: 'INR', timezone: 'Asia/Kolkata', version: 1, limits: {} }));
function summary(workspaceId = w, accountId: string | null = null, from = '2024-02-01', to = '2024-02-29', income = '1000.00') {
  const m = (amount: string, measure: string) => metric(amount, measure, workspaceId, accountId, null, from, to);
  return { scope: { workspaceId, name: workspaceId === w ? 'Personal' : 'Shared home', kind: workspaceId === w ? 'PERSONAL' : 'HOUSEHOLD', currency: 'INR', timezone: 'Asia/Kolkata', from, to, accountId }, income: m(income, 'INCOME'), consumption: m('-250.00', 'CONSUMPTION'), periodSurplus: m('1250.00', 'PERIOD_SURPLUS'), cashInflow: m('1250.00', 'CASH_INFLOW'), cashOutflow: m('0.00', 'CASH_OUTFLOW'), netCashChange: m('1250.00', 'NET_CASH_CHANGE'), openingMovements: m('0.00', 'OPENING_MOVEMENT'), adjustments: m('0.00', 'ADJUSTMENT_MOVEMENT'), transfers: m('0.00', 'TRANSFER_MOVEMENT'), startingPosition: '5000.00', closingPosition: '6250.00', accountPositions: [{ id: a, name: 'Bank', type: 'BANK', archived: true, startingPosition: '5000.00', position: '6250.00', owedAmount: '0.00', asOf: to }], expected: supplement('EXPECTED'), outstanding: supplement('OUTSTANDING'), householdConsumption: { ...supplement('HOUSEHOLD_SHARES'), status: accountId ? 'EXCLUDED_BY_ACCOUNT_FILTER' : 'NOT_AVAILABLE' }, exclusions: ['Expected activity is separate from actual cash.'], generatedAt: '2026-11-04T01:00:00Z' };
}
async function mock(context: BrowserContext) {
  const state = { calls: [] as { path: string; query: string }[], denied: false, empty: false, income: '1000.00' };
  await context.route('http://localhost:8080/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname.replace('/api/v1', '');
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Cache-Control': 'no-store' };
    if (request.method() === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    state.calls.push({ path, query: url.search }); let result: unknown; let status = 200;
    const area = path.includes(other) ? other : w, account = url.searchParams.get('accountId'), from = url.searchParams.get('from') ?? '2024-02-01', to = url.searchParams.get('to') ?? '2024-02-29'; const report = summary(area, account, from, to, state.income);
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['REPORTS'] };
    else if (path === '/workspaces') result = { items: areas };
    else if (areas.some(a => path === `/workspaces/${a.id}`)) result = areas.find(a => path.endsWith(a.id));
    else if (path.endsWith('/reports/summary')) { result = report; if (state.denied) { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; } }
    else if (path.endsWith('/reports/categories')) result = { scope: report.scope, items: state.empty ? [] : [{ categoryId: c, name: 'Clothing', archived: true, income: metric('0.00', 'INCOME', area, account, c, from, to), consumption: metric('-250.00', 'CONSUMPTION', area, account, c, from, to) }] };
    else if (path.endsWith('/reports/trends')) result = { scope: report.scope, bucket: url.searchParams.get('bucket') ?? 'MONTH', items: [{ start: from, from, to, income: report.income, consumption: report.consumption, periodSurplus: report.periodSurplus, cashInflow: report.cashInflow, cashOutflow: report.cashOutflow, netCashChange: report.netCashChange }] };
    else if (path === '/reports/overview') result = { from, to, areas: state.empty ? [] : [summary(w), summary(other, null, from, to, '600.00')], householdConsumption: supplement('HOUSEHOLD_SHARES') };
    else if (path.endsWith('/accounts')) result = [{ id: a, name: 'Bank', type: 'BANK', archived: true }];
    else if (path.endsWith('/categories')) result = [{ id: c, name: 'Clothing', applicableTo: 'EXPENSE', archived: true }];
    else if (path.endsWith('/transactions')) result = { from, to, items: [{ id: event, title: 'Refund: Clothing', amount: '250.00', reportContribution: '-250.00', type: 'REFUND', status: 'POSTED', date: from }], nextCursor: url.searchParams.has('cursor') ? null : 'next-page' };
    else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, contentType: 'application/json', body: JSON.stringify(result) });
  }); return state;
}
test('dashboard explains separate measures and drill filters survive refresh and back', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/dashboard?from=2024-02-01&to=2024-02-29&accountId=${a}`);
  await expect(page.getByRole('heading', { name: 'Personal dashboard' })).toBeVisible(); await expect(page.getByText('Period surplus', { exact: true })).toBeVisible();
  await expect(page.getByText('Choose the whole area to see consumption shares.', { exact: false })).toBeVisible();
  await page.getByRole('link', { name: 'Spending after refunds: −₹250.00. View transactions' }).click();
  await expect(page.getByLabel('From date')).toHaveValue('2024-02-01'); await expect(page.getByLabel('Filter account')).toHaveValue(a); await expect(page.getByText('Report contribution: −₹250.00')).toBeVisible();
  await page.reload(); await expect(page.getByText('Report contribution: −₹250.00')).toBeVisible();
  await page.getByRole('button', { name: 'Next page' }).click(); await expect(page).toHaveURL(/cursor=next-page/); await page.goBack(); await expect(page).not.toHaveURL(/cursor=/);
  expect(state.calls.filter(c => c.path.endsWith('/transactions')).every(c => c.query.includes('reportMeasure=CONSUMPTION') && c.query.includes(`accountId=${a}`))).toBe(true);
});
test('category and trend tables handle negative refunds with an optional accessible chart', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/reports?from=2024-02-01&to=2024-02-29&bucket=DAY`);
  await expect(page.getByText('Clothing (archived)', { exact: true })).toBeVisible(); await expect(page.getByRole('table')).toHaveCount(2);
  await page.getByRole('button', { name: 'Show chart' }).click(); await expect(page.locator('figure svg')).toBeVisible(); await expect(page.getByText('Daily totals include periods', { exact: false })).toBeVisible();
  expect(state.calls.some(c => c.path.endsWith('/transactions'))).toBe(false);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.getByRole('link', { name: 'Clothing spending: −₹250.00. View transactions' }).click(); await expect(page.getByLabel('Filter category')).toHaveValue(c);
});
test('overview keeps personal and household totals separate', async ({ page, context }) => {
  await mock(context); await page.goto('/overview'); await expect(page.getByRole('heading', { name: 'Your financial overview' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Personal', exact: true })).toBeVisible(); await expect(page.getByRole('heading', { name: 'Shared home', exact: true })).toBeVisible();
  await expect(page.getByText('Shared household area', { exact: true })).toBeVisible(); await expect(page.getByText(/grand total/i)).toHaveCount(0);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  await page.getByRole('link', { name: 'Shared home', exact: true }).click(); await expect(page.getByRole('heading', { name: 'Shared home dashboard' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Income: ₹600.00. View transactions' })).toHaveCount(0); // The area response comes from its own endpoint, never the overview cache.
});
test('empty reports and denied access are explicit without old totals', async ({ page, context }) => {
  const state = await mock(context); state.empty = true; await page.goto(`/w/${w}/reports`); await expect(page.getByText('No income or spending for this period.')).toBeVisible();
  state.denied = true; await page.goto(`/w/${w}/dashboard`); await expect(page.getByRole('alert')).toBeVisible(); await expect(page.getByText('Period surplus', { exact: true })).toHaveCount(0);
  await page.goto('/overview'); await expect(page.getByRole('link', { name: 'Create your first area' })).toBeVisible();
});
test('report date and account filters are URL scoped and reset cleanly', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/reports`); await page.getByLabel('From date').fill('2024-02-28'); await page.getByLabel('To date').fill('2024-03-01'); await page.getByLabel('Report account').selectOption(a); await page.getByLabel('Trend interval').selectOption('DAY'); await page.getByRole('button', { name: 'Apply report filters' }).click();
  await expect.poll(() => state.calls.filter(c => c.path.endsWith('/reports/trends')).at(-1)?.query).toContain('from=2024-02-28'); await expect(page).toHaveURL(/bucket=DAY/);
  await page.reload(); await expect(page.getByLabel('To date')).toHaveValue('2024-03-01'); await page.getByRole('button', { name: 'Reset filters' }).click(); await expect(page).not.toHaveURL(/from=/);
});

test('revoked report access removes an already displayed total', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/dashboard`); await expect(page.getByText('Period surplus', { exact: true })).toBeVisible();
  state.denied = true; await page.evaluate(() => window.dispatchEvent(new Event('online')));
  await expect(page.getByRole('alert')).toBeVisible(); await expect(page.getByText('Period surplus', { exact: true })).toHaveCount(0);
});
