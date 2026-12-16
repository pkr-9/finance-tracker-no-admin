import { test, expect } from '@playwright/test';
import type { BrowserContext, Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const uuid = (n: number) => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;
const actor = uuid(1), w = uuid(2), privateW = uuid(3), pa = uuid(4), pb = uuid(5), joint = uuid(6), bank = uuid(7), category = uuid(8), eventId = uuid(9), payerId = uuid(10), privateId = uuid(11), linkId = uuid(12), dependent = uuid(13), ruleId = uuid(14), occurrenceId = uuid(15);
const template = { amount: '100.00', title: 'Groceries', notes: null, categoryId: category, payers: [{ participantId: pa, amount: '100.00' }], split: { method: 'EQUAL', shares: [{ participantId: pa }, { participantId: pb }] } };
const allocation = { kind: 'HOUSEHOLD_EXPENSE', method: 'EQUAL', payers: [{ id: payerId, participantId: pa, sharedAccountId: null, displayName: 'Alex', amount: '100.00', originalPayerRowId: null }], shares: [{ participantId: pa, displayName: 'Alex', responsibleAdultId: pa, responsibleAdultName: 'Alex', amount: '50.00', percent: null }, { participantId: pb, displayName: 'Sam', responsibleAdultId: pb, responsibleAdultName: 'Sam', amount: '50.00', percent: null }], obligations: [{ participantId: pa, displayName: 'Alex', amount: '50.00' }, { participantId: pb, displayName: 'Sam', amount: '-50.00' }], originalEventId: null, contributorId: null, dependentId: null, refundedPayers: {}, refundedShares: {} };
async function mock(context: BrowserContext) {
  const state = { lost: false, stale: false, denied: false, role: 'OWNER', event: { id: eventId, workspaceId: w, type: 'HOUSEHOLD_EXPENSE', date: '2024-02-29', amount: '100.00', title: 'Groceries', notes: null, status: 'POSTED', version: 1, createdByDisplay: 'Alex', source: 'MANUAL', postings: [], reportEffects: [{ categoryId: category, categoryName: 'Food', effectType: 'CONSUMPTION', signedAmount: '100.00', reversal: false }], shared: allocation, availableActions: ['MANAGE_SHARED', 'EDIT_SHARED', 'REFUND_SHARED', 'VOID_SHARED'], blockers: [], linkedResources: [], refundableAmount: '100.00' }, links: [] as unknown[], writes: [] as { path: string; body: string | null; key?: string; etag?: string }[], previews: [] as unknown[], posted: false };
  await context.route('http://localhost:8080/api/v1/**', async route => {
    const req = route.request(), path = new URL(req.url()).pathname.replace('/api/v1', ''), method = req.method();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS', 'Cache-Control': 'no-store' };
    if (method === 'OPTIONS') { await route.fulfill({ status: 204, headers }); return; }
    const area = { id: w, name: 'Home', kind: 'HOUSEHOLD', role: state.role, currency: 'INR', timezone: 'Asia/Kolkata', status: 'ACTIVE', version: 1 }, personal = { ...area, id: privateW, name: 'My personal area', kind: 'PERSONAL', role: 'OWNER' }; let result: unknown; let status = 200;
    if (path === '/auth/session') result = { user: { id: actor, displayName: 'Alex', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    else if (path === '/auth/csrf') result = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') result = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], capabilities: ['HOUSEHOLD', 'RECURRING'] };
    else if (path === '/workspaces') result = { items: [area, personal] };
    else if (path === `/workspaces/${w}`) result = area;
    else if (path.endsWith('/members')) result = { adults: [{ participantId: pa, userId: actor, displayName: 'Alex' }, { participantId: pb, userId: uuid(20), displayName: 'Sam' }], dependents: [{ id: dependent, displayName: 'Child', responsibleAdultParticipantId: pa }] };
    else if (path.endsWith('/categories')) result = [{ id: category, name: 'Food', applicableTo: 'EXPENSE', archived: false }];
    else if (path.endsWith('/accounts')) result = [{ id: path.includes(privateW) ? bank : joint, name: path.includes(privateW) ? 'My bank' : 'Joint wallet', archived: false }];
    else if (method === 'POST' && path.endsWith('/split-preview')) { state.previews.push(req.postDataJSON()); result = { ...allocation, amount: '100.00', sharingDisclosure: 'All household members can see these details. Private accounts stay private.', roundingPolicy: 'Exact paise; stable remainder rounding.' }; }
    else if (method !== 'GET') {
      state.writes.push({ path, body: req.postData(), key: req.headers()['idempotency-key'], etag: req.headers()['if-match'] });
      if (state.lost && state.writes.length === 1) { await route.abort(); return; }
      if (state.stale) { status = 412; result = { code: 'STALE_VERSION' }; }
      else if (path.includes('/my-funding')) { const link = { id: linkId, householdEventId: eventId, privateWorkspaceId: privateW, privateEventId: privateId, privateAccountDisplay: 'My bank', amount: '100.00', version: 1 }; state.links = method === 'DELETE' ? [] : [link]; result = link; if (method === 'DELETE') status = 204; }
      else if (path.includes('/occurrences')) { state.posted = true; result = { eventId }; }
      else { if (path.endsWith('/void')) state.event.status = 'VOIDED'; if (method === 'PATCH') { state.event = { ...state.event, ...req.postDataJSON(), version: 2 }; } result = state.event; }
    } else if (path.endsWith('/household/balances')) result = { participants: allocation.obligations.map(p => ({ ...p, active: true })), settlementsAvailable: false };
    else if (path.endsWith('/my-funding')) result = { items: state.links };
    else if (path.endsWith('/transactions')) result = { items: [{ id: privateId, date: '2024-02-29', amount: '100.00', title: 'Recorded grocery payment', type: 'EXPENSE', status: 'POSTED' }], nextCursor: null };
    else if (path.endsWith('/history')) result = { items: [{ ...state.event, id: uuid(30), type: 'CREATE', actorDisplay: 'Alex', reason: null, recordedAt: '2024-02-29T10:00:00Z' }], nextCursor: null };
    else if (path.endsWith(`/transactions/${eventId}`)) result = state.event;
    else if (path.endsWith('/recurring-rules')) result = { items: [], nextCursor: null };
    else if (path.endsWith('/occurrences')) result = { items: [{ id: occurrenceId, ruleId, ruleName: 'Groceries plan', ruleState: 'ACTIVE', date: '2024-02-29', ruleVersion: 1, version: 1, status: state.posted ? 'POSTED' : 'OVERDUE', eventId: state.posted ? eventId : null, reason: null, timezone: 'Asia/Kolkata', templateKind: 'HOUSEHOLD', template, expectedAmount: '100.00', direction: 'EXPENSE' }], from: '2024-02-01', to: '2024-02-29', nextCursor: null, generationPending: false, horizonDays: 90 };
    else { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    if (state.denied && path.includes('/household/')) { status = 404; result = { code: 'RESOURCE_NOT_FOUND' }; }
    await route.fulfill({ status, headers, ...(status === 204 ? {} : { contentType: 'application/json', body: JSON.stringify(result) }) });
  }); return state;
}
const home = `/w/${w}/household`, detail = `${home}/events/${eventId}`;
async function fillPurchase(page: Page) {
  await page.getByLabel('Total amount (INR)', { exact: true }).fill('100'); await page.getByLabel('Shared title', { exact: true }).fill('Groceries'); await page.getByRole('combobox', { name: 'Shared category', exact: true }).selectOption(category);
  await page.getByRole('combobox', { name: 'Payer 1', exact: true }).selectOption(`person:${pa}`); await page.getByLabel('Payer 1 amount (INR)', { exact: true }).fill('100'); await page.getByRole('combobox', { name: 'Beneficiary 1', exact: true }).selectOption(pa);
  await page.getByRole('button', { name: 'Add beneficiary', exact: true }).click(); await page.getByRole('combobox', { name: 'Beneficiary 2', exact: true }).selectOption(pb);
}
async function review(page: Page) { await page.getByRole('button', { name: 'Review split', exact: true }).click(); await page.getByLabel('I have reviewed the shared details and member balances.').check(); }
test('household balances and purchase review are accessible and fit both viewports', async ({ page, context }) => {
  const state = await mock(context); await page.goto(home); await expect(page.getByRole('heading', { name: 'Household finances' })).toBeVisible(); await page.getByRole('button', { name: 'Add shared purchase' }).click(); await fillPurchase(page); await review(page);
  await expect(page.getByRole('heading', { name: 'Member balances from this purchase' })).toBeVisible();
  expect(state.writes).toHaveLength(0); expect(state.previews).toHaveLength(1); expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.getByRole('button', { name: 'Add payer', exact: true }).click(); await expect(page.getByRole('heading', { name: 'Review the shared purchase' })).toHaveCount(0);
});
test('unconfirmed purchase freezes form switches and retries the same reviewed request', async ({ page, context }) => {
  const state = await mock(context); state.lost = true; await page.goto(home); await page.getByRole('button', { name: 'Add shared purchase' }).click(); await fillPurchase(page); await review(page); await page.getByRole('button', { name: 'Confirm shared purchase' }).click();
  await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible(); await expect(page.getByLabel('Shared title', { exact: true })).toBeDisabled(); await expect(page.getByRole('button', { name: 'Record joint contribution' })).toBeDisabled();
  await page.getByRole('button', { name: 'Retry saved request' }).click(); await expect(page).toHaveURL(new RegExp(`${detail}$`)); expect(state.writes).toHaveLength(2); expect(state.writes[0]).toEqual(state.writes[1]);
  await expect(page.getByRole('heading', { name: 'Balance change in this revision' })).toBeVisible();
});
test('stale corrections retain the draft until the saved revision is explicitly reloaded', async ({ page, context }) => {
  const state = await mock(context); await page.goto(detail); await page.getByRole('button', { name: 'Correct shared purchase' }).click(); await page.getByLabel('Shared title', { exact: true }).fill('Draft correction'); await page.getByLabel('Correction reason').fill('Correct receipt'); await review(page); state.stale = true; state.event = { ...state.event, title: 'Saved by another member', version: 2 };
  await page.getByRole('button', { name: 'Confirm shared correction' }).click(); await expect(page.getByLabel('Shared title', { exact: true })).toHaveValue('Draft correction'); await page.getByRole('button', { name: 'Discard draft and reload saved entry' }).click(); await expect(page.getByRole('heading', { name: 'Saved by another member' })).toBeVisible(); expect(state.writes[0].etag).toBe('"1"');
});
test('private linking freezes source selection on an unknown result and unlink keeps cash', async ({ page, context }) => {
  const state = await mock(context); state.lost = true; await page.goto(detail); await page.getByRole('button', { name: 'Link my private payment' }).click(); await page.getByRole('combobox', { name: 'My private finance area', exact: true }).selectOption(privateW); await page.getByRole('combobox', { name: 'My recorded payment', exact: true }).selectOption(privateId); await page.getByLabel('Classify this as my household funding', { exact: false }).check(); await page.getByRole('button', { name: 'Confirm my funding link' }).click();
  await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible(); await expect(page.getByRole('combobox', { name: 'My private finance area', exact: true })).toBeDisabled(); await expect(page.getByRole('combobox', { name: 'Payment source', exact: true })).toBeDisabled(); await page.getByRole('button', { name: 'Retry saved request' }).click(); await expect(page.getByRole('link', { name: 'My recorded movement' })).toBeVisible(); expect(state.writes[0]).toEqual(state.writes[1]); expect(JSON.parse(state.writes[1].body!)).toEqual({ payerRowId: payerId, privateWorkspaceId: privateW, existingEventId: privateId });
  await page.getByRole('button', { name: 'Unlink my payment' }).click(); await page.getByLabel('Keep the recorded cash and unlink this reference.').check(); await page.getByRole('button', { name: 'Confirm unlink' }).click(); await expect(page.getByText('You have no private funding links for this entry.')).toBeVisible(); expect(state.writes[2].etag).toBe('"1"');
});
test('refund inputs distinguish returned money from consumption reductions and void is explicit', async ({ page, context }) => {
  const state = await mock(context); await page.goto(detail); await page.getByRole('button', { name: 'Record shared refund' }).click(); await page.getByLabel('Returned to Alex (INR)').fill('10'); await page.getByLabel('Reduction for Sam (INR)').fill('10'); await page.getByLabel('Refund reason').fill('Item returned'); await page.getByLabel('I have reviewed who received money and whose share changes.').check(); await page.getByRole('button', { name: 'Confirm shared refund' }).click();
  await expect(page.getByRole('button', { name: 'Void shared entry', exact: true })).toBeVisible(); expect(JSON.parse(state.writes[0].body!).householdRefund).toEqual({ payerReturns: [{ originalPayerRowId: payerId, amount: '10.00' }], shareReductions: [{ participantId: pb, amount: '10.00' }] });
  await page.getByRole('button', { name: 'Void shared entry', exact: true }).click(); await page.getByLabel('Void reason').fill('Wrong purchase'); await page.getByLabel('I have reviewed the shared reversal and preserved private cash.').check(); await page.getByRole('button', { name: 'Confirm shared void' }).click(); await expect(page.getByText(/VOIDED · Revision/)).toBeVisible(); expect(state.writes[1].etag).toBe('"1"');
});
test('members can record shared purchases but cannot record allowances or edit someone else’s entry', async ({ page, context }) => {
  const state = await mock(context); state.role = 'MEMBER'; state.event.availableActions = ['MANAGE_SHARED']; await page.goto(home); await expect(page.getByRole('button', { name: 'Add shared purchase' })).toBeVisible(); await expect(page.getByRole('button', { name: 'Record allowance' })).toHaveCount(0); await page.goto(detail); await expect(page.getByRole('button', { name: /Correct shared purchase|Void shared entry|Record shared refund/ })).toHaveCount(0);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});
test('shared recurring posting reviews allocations and preserves occurrence version', async ({ page, context }) => {
  const state = await mock(context); await page.goto(`/w/${w}/recurring`); await page.getByRole('button', { name: 'Record payment', exact: true }).click(); await review(page); await page.getByRole('button', { name: 'Confirm shared payment' }).click(); await expect(page.getByRole('link', { name: 'View recorded payment' })).toBeVisible(); expect(state.writes[0].etag).toBe('"1"'); expect(JSON.parse(state.writes[0].body!).actualInput.split.method).toBe('EQUAL');
});
test('shared revision history includes allocations without private funding details', async ({ page, context }) => {
  await mock(context); await page.goto(`/w/${w}/transactions/${eventId}`); await expect(page.getByRole('heading', { name: 'Revision history' })).toBeVisible(); await expect(page.getByRole('heading', { name: 'Who consumed it' })).toBeVisible(); await expect(page.getByText('My bank')).toHaveCount(0); await expect(page.getByRole('link', { name: 'Shared allocations and my private funding' })).toBeVisible();
});

test('an uncertain unlink keeps its target and blocks another funding action', async ({ page, context }) => {
  const state = await mock(context); state.lost = true;
  state.links = [{ id: linkId, householdEventId: eventId, privateWorkspaceId: privateW, privateEventId: privateId, privateAccountDisplay: 'My bank', amount: '50.00', version: 1 }, { id: uuid(40), householdEventId: eventId, privateWorkspaceId: privateW, privateEventId: uuid(41), privateAccountDisplay: 'My wallet', amount: '50.00', version: 3 }];
  await page.goto(detail); await page.getByRole('button', { name: 'Unlink my payment', exact: true }).first().click(); await page.getByLabel('Keep the recorded cash and unlink this reference.').check(); await page.getByRole('button', { name: 'Confirm unlink' }).click();
  await expect(page.getByRole('button', { name: 'Retry saved request' })).toBeVisible(); await expect(page.getByRole('button', { name: 'Unlink my payment', exact: true }).last()).toBeDisabled(); await expect(page.getByRole('button', { name: 'Link my private payment' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Retry saved request' }).click(); await expect(page.getByText('You have no private funding links for this entry.')).toBeVisible(); expect(state.writes[0]).toEqual(state.writes[1]); expect(state.writes[1].path.endsWith('/' + linkId)).toBe(true);
});
async function settlementFixture(context: BrowserContext, failFirst: boolean, actions = ['CONFIRM', 'DISPUTE']) {
  await mock(context);
  const settlementId = uuid(90);
  const isParty = actions.length > 0;
  const row = { id: settlementId, fromParticipantId: pb, toParticipantId: isParty ? pa : uuid(91), fromName: 'Sam', toName: isParty ? 'Alex' : 'Jo', proposerId: pb,
    date: '2024-02-29', amount: '50.00', note: 'Shared payment', status: 'PROPOSED', eventId: null, version: 3 };
  const writes: { body: string | null; key: string; version: string }[] = [];
  await context.route(`http://localhost:8080/api/v1/workspaces/${w}/household/settlements/**`, async route => {
    const req = route.request();
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true',
      'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,If-Match,Idempotency-Key,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,OPTIONS' };
    if (req.method() === 'OPTIONS') return route.fulfill({ headers, status: 204 });
    if (req.method() === 'POST') {
      writes.push({ body: req.postData(), key: req.headers()['idempotency-key'], version: req.headers()['if-match'] });
      if (failFirst && writes.length === 1) return route.abort();
      row.status = 'CONFIRMED'; row.version++;
    }
    return route.fulfill({ headers, json: { settlement: row, latestReversal: null, availableActions: row.status === 'PROPOSED' ? actions : [] } });
  });
  return { path: `${home}/settlements/${settlementId}`, writes };
}
test('a lost settlement confirmation retries the same counterparty decision and version', async ({ page, context }) => {
  const fixture = await settlementFixture(context, true);
  await page.goto(fixture.path);
  await page.getByRole('button', { name: 'Confirm payment' }).click();
  await page.getByLabel('I have reviewed this decision.').check();
  await page.getByRole('button', { name: 'Save decision' }).click();
  await expect(page.getByRole('button', { name: 'Cancel', exact: true })).toBeDisabled();
  await page.getByRole('button', { name: 'Retry saved request' }).click();
  await expect(page.getByText('CONFIRMED', { exact: true })).toBeVisible();
  expect(fixture.writes).toHaveLength(2);
  expect(fixture.writes[0].version).toBe('"3"');
  expect(fixture.writes[1]).toEqual(fixture.writes[0]);
});
test('an owner outside a settlement sees its status without decision controls', async ({ page, context }) => {
  const fixture = await settlementFixture(context, false, []);
  await page.goto(fixture.path);
  await expect(page.getByText('PROPOSED', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /Confirm payment|Dispute payment|Request reversal/ })).toHaveCount(0);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a','wcag2aa','wcag21aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
