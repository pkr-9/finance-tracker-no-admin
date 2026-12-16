import { policy } from '../src/features/identity/policy';
import { expect, test } from '@playwright/test';
import type { BrowserContext } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const id = '00000000-0000-4000-8000-000000000001';
const actor = '00000000-0000-4000-8000-000000000002';
async function fixture(context: BrowserContext, signedIn = true) {
  const preferences = { inAppOptional: true, emailDigest: false, digestLocalTime: '09:00', timezone: 'Asia/Kolkata', essentialSecurityMessages: true, version: 1 };
  const state = { preferences, uncertain: false, stale: false, denied: false, read: false, signedIn, supportFailure: false, writes: [] as { path: string; body: Record<string, unknown>; key?: string; etag?: string }[], lists: [] as string[] };
  await context.route('http://localhost:8080/api/v1/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname.replace('/api/v1', '');
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type,X-CSRF-TOKEN,Idempotency-Key,If-Match,X-User-Activity', 'Access-Control-Allow-Methods': 'GET,POST,PATCH,OPTIONS', 'Access-Control-Expose-Headers': 'X-Request-ID', 'X-Request-ID': id };
    if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers });
    let data: unknown, status = 200;
    if (['POST', 'PATCH'].includes(request.method())) {
      state.writes.push({ path, body: request.postDataJSON() as Record<string, unknown>, key: request.headers()['idempotency-key'], etag: request.headers()['if-match'] });
      if (state.uncertain) return route.abort('failed');
      if (path === '/notification-preferences') {
        if (state.stale) { status = 412; data = { code: 'VERSION_CONFLICT' }; }
        else { Object.assign(preferences, request.postDataJSON()); preferences.version++; data = preferences; }
      } else if (path === '/support-requests') {
        if (state.supportFailure) { status = 429; data = { code: 'RATE_LIMITED', requestId: id }; }
        else { status = 202; data = { id, message: 'Your request was recorded. We aim to acknowledge it within two business days.' }; }
      } else if (path === '/auth/logout') { state.signedIn = false; status = 204; }
      else { state.read = true; data = { id, readAt: new Date().toISOString() }; }
    } else if (path === '/auth/session') {
      if (!state.signedIn) { status = 401; data = { code: 'AUTHENTICATION_REQUIRED' }; }
      else data = { user: { id: actor, displayName: 'Taylor', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 86400000).toISOString() };
    } else if (path === '/auth/csrf') data = { token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' };
    else if (path === '/service-info') data = { apiVersion: 'v1', supportedFrontendVersions: ['0.18.0'], registrationOpen: false, capabilities: ['NOTIFICATIONS', 'SUPPORT'], notice: 'Synthetic test service is available.', limits: { digestItems: 20 }, privacyVersion: policy.version, termsVersion: policy.version };
    else if (path === '/workspaces') data = { items: [] };
    else if (path === '/notification-preferences') data = preferences;
    else if (path === '/notifications') {
      state.lists.push(url.search);
      if (state.denied) { status = 403; data = { code: 'ACTION_FORBIDDEN' }; }
      else data = { items: state.read && url.searchParams.get('unreadOnly') === 'true' ? [] : [{ id, title: 'A budget threshold has been reached', type: 'BUDGET_THRESHOLD_CROSSED', path: '/notifications', createdAt: new Date().toISOString(), readAt: state.read ? new Date().toISOString() : null }], nextCursor: null };
    } else { status = 404; data = { code: 'RESOURCE_NOT_FOUND' }; }
    return route.fulfill({ headers, status, ...(status === 204 ? {} : { json: data }) });
  });
  return state;
}

test('notification preferences keep optional channels independent and expose essential mail clearly', async ({ page, context }) => {
  const state = await fixture(context); await page.goto('/settings/notifications');
  await expect(page.getByLabel('Show in-app notifications')).toBeChecked(); await expect(page.getByLabel('Send a daily email digest')).not.toBeChecked();
  await page.getByLabel('Show in-app notifications').uncheck(); await page.getByLabel('Send a daily email digest').check(); await page.getByLabel('Digest time', { exact: true }).fill('18:30');
  await page.getByRole('button', { name: 'Save preferences' }).click(); await expect(page.getByRole('status')).toHaveText('Preferences saved.');
  expect(state.writes[0]).toMatchObject({ etag: '"1"', body: { inAppOptional: false, emailDigest: true, digestLocalTime: '18:30', timezone: 'Asia/Kolkata' } });
  await expect(page.getByText('Security, verification and recovery messages remain enabled.', { exact: false })).toBeVisible();
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});

test('stale and uncertain preference writes require reloading saved choices', async ({ page, context }) => {
  const state = await fixture(context); await page.goto('/settings/notifications'); state.stale = true;
  await page.getByLabel('Send a daily email digest').check(); await page.getByRole('button', { name: 'Save preferences' }).click(); await expect(page.getByLabel('Digest time', { exact: true })).toBeDisabled();
  await expect(page.getByRole('button', { name: 'Discard draft and reload' })).toBeVisible();
  state.stale = false; state.preferences.version = 2; await page.getByRole('button', { name: 'Discard draft and reload' }).click(); await expect(page.getByLabel('Send a daily email digest')).not.toBeChecked();
  state.uncertain = true; await page.getByRole('button', { name: 'Save preferences' }).click(); await expect(page.getByRole('button', { name: 'Discard draft and reload' })).toBeVisible(); expect(state.writes.at(-1)?.etag).toBe('"2"');
  state.uncertain = false; await page.getByRole('button', { name: 'Discard draft and reload' }).click(); await expect(page.getByLabel('Digest time', { exact: true })).toBeEnabled();
});

test('read retry retains its command key and unread filtering uses the API contract', async ({ page, context }) => {
  const state = await fixture(context); await page.goto('/notifications'); await page.getByLabel('Unread only').check();
  state.uncertain = true; await page.getByRole('button', { name: 'Mark as read', exact: true }).click(); await expect(page.getByRole('button', { name: 'Retry marking as read' })).toBeVisible();
  state.uncertain = false; await page.getByRole('button', { name: 'Retry marking as read' }).click(); await expect(page.getByText('No notifications on this page.')).toBeVisible();
  expect(state.writes[0].key).toBeTruthy(); expect(state.writes[0].key).toBe(state.writes[1].key); expect(state.lists.some(q => q.includes('unreadOnly=true'))).toBe(true);
});

test('revoked notice responses remove stale details and sign-out clears the screen', async ({ page, context }, testInfo) => {
  const state = await fixture(context); await page.goto('/notifications'); await expect(page.getByRole('heading', { name: 'A budget threshold has been reached' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.screenshot({ path: testInfo.outputPath('notifications.png'), fullPage: true });
  state.denied = true; await page.getByRole('button', { name: 'Refresh notifications' }).click(); await expect(page.getByRole('heading', { name: 'A budget threshold has been reached' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Sign out' }).click(); await expect(page).toHaveURL(/sign-in/); await expect(page.getByRole('heading', { name: 'Notifications', exact: true })).toHaveCount(0);
});

test('public support validates text, accepts no attachments and returns a usable receipt', async ({ page, context }) => {
  const state = await fixture(context, false); await page.goto('/support'); await page.getByLabel('Topic').selectOption('BUG');
  await page.getByLabel('Reply email (optional)').fill('reply@example.invalid'); await page.getByLabel('Request ID from the error (optional)').fill(id); await page.getByLabel('Message', { exact: true }).fill('The save button did not finish. Synthetic steps only.');
  expect(await page.locator('input[type=file]').count()).toBe(0); expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  await page.getByRole('button', { name: 'Send request' }).click(); await expect(page.getByRole('heading', { name: 'Request recorded' })).toBeVisible(); await expect(page.getByText(`Support request ID: ${id}`)).toBeVisible();
  expect(state.writes[0].body).toMatchObject({ category: 'BUG', contactEmail: 'reply@example.invalid', requestId: id }); expect(state.writes[0].key).toBeUndefined();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});

test('support errors retain the request ID and uncertain submissions are not automatically retried', async ({ page, context }) => {
  const state = await fixture(context, false); await page.goto('/support'); state.supportFailure = true; await page.getByLabel('Message', { exact: true }).fill('Synthetic issue'); await page.getByRole('button', { name: 'Send request' }).click();
  await expect(page.getByRole('alert')).toContainText(id); state.supportFailure = false; state.uncertain = true; await page.getByRole('button', { name: 'Send request' }).click();
  await expect(page.getByText('The response was interrupted', { exact: false })).toBeVisible(); await expect(page.getByLabel('Message', { exact: true })).toBeDisabled(); expect(state.writes).toHaveLength(2);
});

test('help, policies and service guidance reflect the available implementation', async ({ page, context }) => {
  await fixture(context, false); await page.goto('/help'); await expect(page.getByRole('heading', { name: 'Download your records' })).toBeVisible();
  await expect(page.getByText('Protected exports and additional operational features are still being developed.')).toHaveCount(0);
  await page.goto('/privacy');

await expect(
  page.getByRole('heading', { name: 'Notifications and support' })
).toBeVisible();

await expect(
  page.getByText(
    'The service policy version could not yet be confirmed.',
    { exact: false }
  )
).toHaveCount(0);

await expect(page.getByRole('alert')).toHaveCount(0);
  await page.goto('/service'); await expect(page.getByText('Synthetic test service is available.')).toBeVisible(); await expect(page.getByText('digest items', { exact: true })).toBeVisible();
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
});
