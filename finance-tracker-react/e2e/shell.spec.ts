import { test, expect } from '@playwright/test';
import type { Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const info = { apiVersion: 'v1', backendVersion: 'test-fixture', environment: 'local', supportedFrontendVersions: ['0.18.0'], registrationOpen: false, capabilities: ['SERVICE_INFO'], limits: { pageDefault: 50, pageMaximum: 100, jsonBytes: 524288 }, notice: 'In preparation', privacyVersion: 'unpublished', termsVersion: 'unpublished' };
const cors = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': 'X-Request-ID,Content-Type', 'Access-Control-Expose-Headers': 'X-Request-ID,Retry-After', 'Cache-Control': 'no-store' };
test.beforeEach(async ({ context }) => {
  await context.route('**/*', route => new URL(route.request().url()).origin === 'http://127.0.0.1:4173' ? route.continue() : route.abort());
});
async function mockService(page: Page, status = 200, body: unknown = info) {
  await page.route('http://localhost:8080/**', route => route.fulfill({ status: route.request().method() === 'OPTIONS' ? 204 : status, contentType: 'application/json', headers: cors, body: route.request().method() === 'OPTIONS' ? undefined : JSON.stringify(body) }));
  await page.route('**/api/v1/auth/session', route => route.fulfill({ status: 401, contentType: 'application/json', headers: cors, body: JSON.stringify({ code: 'AUTHENTICATION_REQUIRED' }) }));
}
test('overview is accessible and loads only the initial route', async ({ page }, testInfo) => {
  const requests: string[] = []; page.on('request', request => requests.push(request.url()));
  await mockService(page);
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('A little clarity goes a long way.');
  await expect(page.getByText(/test environment.*sample files only/)).toBeVisible();
  await expect(page.getByRole('complementary', { name: 'Available features' })).toContainText('Bank sync is unavailable');
  await expect(page.getByRole('link', { name: 'Check service status' })).toBeVisible();
  expect(requests.filter(url => url.includes('/api/v1/') && !url.endsWith('/auth/session'))).toEqual([]);
  expect(requests.some(url => /ServicePage-|HelpPage-/.test(url))).toBe(false);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.screenshot({ path: testInfo.outputPath('overview.png'), fullPage: true });
  await page.getByRole('link', { name: 'Check service status' }).click();
  await expect(page.getByText('Service connected', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { level: 1 })).toBeFocused();
  expect(requests.some(url => /ServicePage-/.test(url))).toBe(true);
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze()).violations).toEqual([]);
  await page.screenshot({ path: testInfo.outputPath('service.png'), fullPage: true });
});
test('keyboard navigation, menu focus, theme and private-storage policy', async ({ page, isMobile }) => {
  await mockService(page);
  await page.addInitScript(() => localStorage.setItem('token', 'retired-credential-fixture'));
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  if (isMobile) {
    const menu = page.getByRole('button', { name: 'Menu', exact: true });
    await menu.click();
    const dialog = page.getByRole('dialog', { name: 'Navigation' }); await expect(dialog).toBeVisible();
    expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations).toEqual([]);
    await page.keyboard.press('Shift+Tab');
    expect(await page.evaluate(() => Boolean(document.activeElement?.closest('dialog')))).toBe(true);
    await expect(dialog.getByRole('link', { name: 'Sign in', exact: true })).toBeFocused();
    await page.keyboard.press('Tab');
    await expect(dialog.getByRole('button', { name: 'Close menu' })).toBeFocused();
    await page.keyboard.press('Escape'); await expect(dialog).not.toBeVisible(); await expect(menu).toBeFocused();
    await menu.click(); await dialog.getByRole('link', { name: 'Help' }).click();
  } else {
    await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Help' }).focus();
    await page.keyboard.press('Enter');
  }
  await expect(page.getByRole('heading', { level: 1, name: 'Help' })).toBeFocused();
  await page.getByRole('button', { name: 'Switch to dark theme' }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations).toEqual([]);
  expect(await page.evaluate(() => Object.keys(localStorage))).toEqual(['finance-theme']);
  expect(await page.evaluate(() => sessionStorage.length)).toBe(0);
});
test('bad config fails usefully before contacting any API', async ({ page }) => {
  const calls: string[] = []; page.on('request', request => { if (request.url().includes('/api/v1/')) calls.push(request.url()); });
  await page.route('**/runtime-config.json', route => route.fulfill({ contentType: 'application/json', body: JSON.stringify({ apiBaseUrl: 'https://unexpected.example/api/v1', frontendVersion: '0.18.0', environmentLabel: 'production' }) }));
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'We couldn’t open the site' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Reload page' })).toBeVisible();
  expect(calls).toEqual([]);
});
test('API errors are safe and rate limits delay the retry', async ({ page }) => {
  await page.route('http://localhost:8080/**', route => route.fulfill({ status: route.request().method() === 'OPTIONS' ? 204 : 429, contentType: 'application/json', headers: { ...cors, 'Retry-After': '60' }, body: route.request().method() === 'OPTIONS' ? undefined : JSON.stringify({ code: 'RATE_LIMITED', detail: 'password=do-not-display', requestId: '12345678-1234-1234-1234-123456789abc' }) }));
  await page.goto('/service');
  await expect(page.getByRole('alert')).toContainText('Too many requests');
  await expect(page.getByRole('button', { name: 'Try again' })).toBeDisabled();
  await expect(page.locator('body')).not.toContainText('do-not-display');
});
test('deep links, unavailable routes and incompatible service versions', async ({ page }) => {
  await mockService(page, 200, { ...info, supportedFrontendVersions: [] });
  await page.goto('/service'); await expect(page.getByText('Update required', { exact: true })).toBeVisible();
  await page.goto('/transactions'); await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
  await page.getByRole('link', { name: 'Go to overview' }).click(); await expect(page).toHaveURL('/');
});
test('repeated unauthorized responses do not create a reset/refetch loop', async ({ page }) => {
  let calls = 0;
  page.on('request', request => { if (request.url().endsWith('/service-info') && request.method() === 'GET') calls++; });
  await mockService(page, 401, { code: 'AUTHENTICATION_REQUIRED' });
  await page.goto('/service');
  await expect(page.getByRole('alert')).toContainText('Please sign in');
  await expect(page.getByRole('status')).toContainText('Your session changed');
  expect(calls).toBeLessThanOrEqual(2);
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('alert')).toContainText('Please sign in');
  expect(calls).toBeLessThanOrEqual(3);
});
test('route chunk failure has a usable recovery path', async ({ page }) => {
  await mockService(page);
  await page.route('**/HelpPage-*.js', route => route.abort());
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.locator('footer').getByRole('link', { name: 'Help', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'This page could not be opened' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Reload page' })).toBeVisible();
});
test('offline status and cross-tab session changes are announced', async ({ page, context }) => {
  await mockService(page); await page.goto('/'); await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await context.setOffline(true); await expect(page.getByRole('status').filter({ hasText: 'You are offline' })).toBeVisible();
  await context.setOffline(false); await expect(page.getByText('You are offline.', { exact: false })).toHaveCount(0);
  const other = await context.newPage(); await mockService(other); await other.goto('/'); await expect(other.getByRole('heading', { level: 1 })).toBeVisible();
  await other.evaluate(() => { const channel = new BroadcastChannel('finance-session'); channel.postMessage('session-cleared'); channel.close(); });
  await expect(page.getByRole('status').filter({ hasText: 'Your session changed' })).toBeVisible();
});
