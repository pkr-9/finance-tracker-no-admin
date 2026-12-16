import { test, expect } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const actor = '00000000-0000-4000-8000-000000000001', w = '00000000-0000-4000-8000-000000000002', c = '00000000-0000-4000-8000-000000000003', a = '00000000-0000-4000-8000-000000000004', id = '00000000-0000-4000-8000-000000000005', oid = '00000000-0000-4000-8000-000000000006', event = '00000000-0000-4000-8000-000000000007';
const initial = { id, workspaceId: w, name: 'Rent plan', state: 'ACTIVE', version: 1, scheduleVersion: 1, templateKind: 'BASIC', template: { type: 'EXPENSE', accountId: a, categoryId: c, amount: '100.00', title: 'Rent', notes: null }, frequency: 'MONTHLY', interval: 1, startDate: '2024-01-31', endDate: null, dayOfMonth: 31, timezone: 'Asia/Kolkata', nextDate: '2024-02-29', generatedThrough: '2024-04-30', generationPending: false, pausedDay: null };
const initialOccurrence = { id: oid, ruleId: id, ruleName: 'Rent plan', ruleState: 'ACTIVE', date: '2024-02-29', ruleVersion: 1, version: 1, status: 'OVERDUE', eventId: null as string | null, reason: null, timezone: 'Asia/Kolkata', templateKind: 'BASIC', template: initial.template, expectedAmount: '100.00', direction: 'EXPENSE' };
async function mock(context: BrowserContext) {
  const state = { rule: { ...initial }, occurrence: { ...initialOccurrence }, denied: false, role: 'OWNER', lost: false, stale: false, writes: [] as { path: string; body: string | null; key?: string; etag?: string }[], reads: [] as string[] };
  await context.route('http://localhost:8080/api/v1/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname.replace('/api/v1', ''), method = request.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const area = { id: w, name: 'Personal', kind: 'PERSONAL', role: state.role, currency: 'INR', timezone: 'Asia/Kolkata', status: 'ACTIVE', version: 1 }; let result: unknown; let status = 200;
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['RECURRING'] };
    else if (path === '/workspaces') result = { items: [area] };
    else if (path === `/workspaces/${w}`) result = area;
    else if (path.endsWith('/categories')) result = [{ id: c, name: 'Housing', applicableTo: 'EXPENSE', archived: false }];
    else if (path.endsWith('/accounts')) result = [{ id: a, name: 'Bank', archived: false }];
    else if (path.endsWith('/transactions')) { state.reads.push(url.search); result = { items: [{ id: event, date: '2024-02-28', title: 'Rent paid', amount: '125.00', status: 'POSTED' }], nextCursor: null, from: '2024-02-01', to: '2024-02-29' }; }
    else if (method === 'GET' && (path.includes('/recurring-rules') || path.includes('/occurrences'))) {
      state.reads.push(url.search); result = path.endsWith('/occurrences') ? { items: [state.occurrence], from: '2024-02-01', to: '2024-02-29', nextCursor: null, generationPending: false, horizonDays: 90 } : path.endsWith('/recurring-rules') ? { items: [state.rule], nextCursor: null } : state.rule;
      if (state.denied) { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    } else if (path.includes('/recurring-rules') || path.includes('/occurrences')) {
      state.writes.push({ path, body: request.postData(), key: request.headers()['idempotency-key'], etag: request.headers()['if-match'] });
      if (state.lost && state.writes.length === 1) { await route.abort(); return; }
      if (state.stale) { status = 412; result = { code: 'STALE_VERSION' }; }
      else if (path.includes('/occurrences')) { state.occurrence = { ...state.occurrence, version: state.occurrence.version + 1, status: path.endsWith('/skip') ? 'SKIPPED' : path.endsWith('/outcome-reset') ? 'OVERDUE' : 'POSTED', eventId: path.endsWith('/posting') ? event : null }; result = state.occurrence; }
      else { state.rule = { ...state.rule, ...request.postDataJSON(), version: state.rule.version + 1 }; state.occurrence.ruleState = state.rule.state; result = state.rule; if (path.endsWith('/recurring-rules') && method === 'POST') status = 201; }
    } else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, contentType: 'application/json', body: JSON.stringify(result) });
  }); return state;
}
const open = `/w/${w}/recurring`, detail = `${open}/${id}`;
test('plans and outcomes are readable, accessible and fit both viewports', async ({ page, context }) => {
  await mock(context); await page.goto(open); await expect(page.getByRole('heading', { name: 'Recurring plans', exact: true })).toBeVisible(); await expect(page.getByRole('button', { name: 'Record payment', exact: true })).toBeVisible();
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.getByRole('button', { name: 'Add recurring plan' }).click(); expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});
test('uncertain payment retries freeze exact body, key and occurrence version', async ({ page, context }) => {
  const state = await mock(context); state.lost = true; await page.goto(open); await page.getByRole('button', { name: 'Record payment', exact: true }).click(); await page.getByLabel('Actual amount (INR)').fill('125.25'); await page.getByRole('button', { name: 'Confirm payment', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible(); await expect(page.getByLabel('Actual amount (INR)')).toBeDisabled(); await page.getByRole('button', { name: 'Retry saved request' }).click();
  await expect(page.getByRole('link', { name: 'View recorded payment' })).toBeVisible(); expect(state.writes).toHaveLength(2); expect(state.writes[0]).toEqual(state.writes[1]); expect(state.writes[1].etag).toBe('"1"'); expect(JSON.parse(state.writes[1].body!).actualInput.amount).toBe('125.25');
  await page.getByRole('button', { name: 'Reset outcome', exact: true }).click(); await expect(page.getByText('This detaches the outcome', { exact: false })).toBeVisible(); await page.getByLabel('Reason', { exact: true }).fill('Correct actual payment'); await page.getByRole('button', { name: 'Confirm reset' }).click(); await expect(page.getByRole('button', { name: 'Record payment', exact: true })).toBeVisible(); expect(state.writes[2].etag).toBe('"2"');
});
test('linking searches a bounded category and direction and sends only the selected event', async ({ page, context }) => {
  const state = await mock(context); await page.goto(open); await page.getByRole('button', { name: 'Link recorded payment' }).click(); await page.getByRole('combobox', { name: 'Recorded payment', exact: true }).selectOption(event); await page.getByRole('button', { name: 'Confirm payment link' }).click();
  await expect(page.getByRole('link', { name: 'View recorded payment' })).toBeVisible(); expect(JSON.parse(state.writes[0].body!)).toEqual({ existingEventId: event }); expect(state.reads.some(q => q.includes('categoryId=' + c) && q.includes('type=EXPENSE') && q.includes('limit=20'))).toBe(true);
});
test('resume requires an explicit missed-date choice and stopping requires confirmation', async ({ page, context }) => {
  const state = await mock(context); await page.goto(detail); await page.getByRole('button', { name: 'Pause plan', exact: true }).click(); expect(state.writes).toHaveLength(0); await page.getByRole('button', { name: 'Confirm pause' }).click(); await expect(page.getByRole('button', { name: 'Resume plan' })).toBeVisible(); await expect(page.getByRole('button', { name: 'Record payment', exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: 'Resume plan' }).click(); await page.getByRole('button', { name: 'Confirm resume' }).click(); expect(state.writes).toHaveLength(1); await page.getByLabel('Missed dates').selectOption('KEEP_EXPECTED'); await page.getByRole('button', { name: 'Confirm resume' }).click(); await expect(page.getByRole('button', { name: 'Pause plan', exact: true })).toBeVisible(); expect(JSON.parse(state.writes[1].body!)).toEqual({ state: 'ACTIVE', missedDatesPolicy: 'KEEP_EXPECTED' });
  await page.getByRole('button', { name: 'Stop plan', exact: true }).click(); await expect(page.getByText('Stopping is permanent.', { exact: false })).toBeVisible(); await page.getByRole('button', { name: 'Confirm stop' }).click(); await expect(page.getByRole('button', { name: 'Resume plan' })).toHaveCount(0);
});
test('stale schedule edits keep drafts until explicit reload', async ({ page, context }) => {
  const state = await mock(context); await page.goto(detail); await page.getByRole('button', { name: 'Edit future schedule' }).click(); await page.getByLabel('Expected amount (INR)').fill('150.00'); state.stale = true; state.rule = { ...state.rule, version: 2, template: { ...state.rule.template, amount: '125.00' } };
  await page.getByRole('button', { name: 'Save future schedule' }).click(); await expect(page.getByRole('button', { name: 'Discard draft and reload saved item' })).toBeVisible(); await expect(page.getByLabel('Expected amount (INR)')).toHaveValue('150.00'); await page.getByRole('button', { name: 'Discard draft and reload saved item' }).click(); await page.getByRole('button', { name: 'Edit future schedule' }).click(); await expect(page.getByLabel('Expected amount (INR)')).toHaveValue('125.00'); expect(state.writes[0].etag).toBe('"1"');
});
test('read-only members cannot mutate and revoked reads hide cached expected amounts', async ({ page, context }) => {
  const state = await mock(context); state.role = 'MEMBER'; await page.goto(open); await expect(page.getByRole('heading', { name: /Rent plan ·/ })).toBeVisible(); await expect(page.getByRole('button', { name: /Record payment|Skip this date|Add recurring plan/ })).toHaveCount(0);
  state.denied = true; await page.getByRole('button', { name: 'Reload expected dates' }).click(); await expect(page.getByRole('alert')).toBeVisible(); await expect(page.getByRole('heading', { name: /Rent plan ·/ })).toHaveCount(0);
});
