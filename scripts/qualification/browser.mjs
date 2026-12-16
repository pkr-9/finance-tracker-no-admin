// Run against the synthetic fixtures created by scripts/qualify-local.py.
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFile, realpath, writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import path from 'node:path';
import tls from 'node:tls';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../', import.meta.url));
const require = createRequire(path.join(root, 'finance-tracker-react', 'package.json'));
const { chromium, devices, expect } = require('@playwright/test');
const AxeBuilder = require('@axe-core/playwright').default;
const project = process.argv[2];
const repetitions = Number(process.argv[3] ?? 1);
const loseResponse = process.argv[4] === '--lost-response';
assert.ok(process.argv.length <= 4 || (process.argv.length === 5 && loseResponse));
assert.ok(Number.isInteger(repetitions) && repetitions >= 1 && repetitions <= 5, 'Choose 1–5 route samples');
assert.match(project ?? '', /^finance-m19-[a-f0-9]{8}$/, 'Pass only the generated local project name');
const directory = await realpath(path.join(root, '.local', project));
assert.equal(directory, path.join(await realpath(path.join(root, '.local')), project));
const read = async file => JSON.parse(await readFile(path.join(directory, file), 'utf8'));
const info = await read('context.json');
const fixture = await read('m21-fixture.json');
assert.equal(info.kind, 'synthetic-rehearsal');
assert.equal(info.project, project);
assert.equal(fixture.project, project);
assert.equal(fixture.candidate.contractSha256,
  createHash('sha256').update(await readFile(path.join(root, 'contracts/openapi.json'))).digest('hex'));
assert.deepEqual(fixture.candidate.activeRelease, info.activeRelease);
for (const journey of ['personal', 'household', 'freelance']) {
  const { candidate } = await read('m21-' + journey + '.json');
  assert.deepEqual(candidate, fixture.candidate);
  assert.equal(candidate.apiImage, info.apiImage);
  assert.equal(candidate.frontendImage, info.frontendImage);
}

// Verify both hostnames with this project's CA, then restrict Chromium to those
// verified public keys. Do not change system trust or accept arbitrary certificates.
const ca = await readFile(path.join(directory, 'browser-ca.crt'));
function localKey(servername) {
  return new Promise((resolve, reject) => {
    const socket = tls.connect({ host: '127.0.0.1', port: 8443, servername, ca, rejectUnauthorized: true }, () => {
      const spki = socket.getPeerX509Certificate().publicKey.export({ type: 'spki', format: 'der' });
      resolve(createHash('sha256').update(spki).digest('base64'));
      socket.end();
    });
    socket.setTimeout(15000, () => socket.destroy(new Error('TLS timeout')));
    socket.on('error', reject);
  });
}
const keys = await Promise.all(['app.finance.test', 'api.finance.test'].map(localKey));
const browser = await chromium.launch({ args: [
  '--host-resolver-rules=MAP app.finance.test 127.0.0.1, MAP api.finance.test 127.0.0.1, MAP * ~NOTFOUND',
  '--ignore-certificate-errors-spki-list=' + keys.join(','), '--no-proxy-server',
] });
const base = 'https://app.finance.test:8443';
const network = { offline: false, latency: 150, downloadThroughput: 1250000, uploadThroughput: 250000 };
const report = { project, browser: browser.version(), candidate: fixture.candidate,
  network, observations: [], failures: [] };

async function check(profile, options, label, routes) {
  const context = await browser.newContext({ ...options, serviceWorkers: 'block' });
  const errors = [];
  context.on('weberror', () => errors.push('script'));
  await context.exposeBinding('recordCsp', () => errors.push('CSP'));
  await context.addInitScript(() => addEventListener('securitypolicyviolation', () => window.recordCsp()));
  try {
    const page = await context.newPage();
    const session = await context.newCDPSession(page);
    await session.send('Network.enable');
    await session.send('Network.emulateNetworkConditions', network);
    await session.send('Network.setCacheDisabled', { cacheDisabled: true });
    const person = fixture.people[label];
    assert.match(person.email, /^qa_[a-f0-9]+_[a-z]+@example\.invalid$/);
    await page.goto(base + '/sign-in');
    await page.getByLabel('Email or username').fill(person.email);
    await page.keyboard.press('Tab');
    await expect(page.getByLabel('Password', { exact: true })).toBeFocused();
    await page.keyboard.type(person.password);
    await page.keyboard.press('Enter');
    await page.waitForURL('**/account');
    await page.waitForLoadState('networkidle');
    // Cross-origin resource timing hides API sizes. Use protocol transfer
    // counts for both origins, including preflight and response headers.
    const requests = new Map();
    session.on('Network.requestWillBeSent', ({ requestId, request }) => {
      if (['https://api.finance.test:8443', base].includes(new URL(request.url).origin)) {
        requests.set(requestId, { bytes: null });
      }
    });
    session.on('Network.responseReceived', ({ requestId, response }) => {
      const entry = requests.get(requestId);
      if (!entry) return;
      if (response.status >= 400) errors.push('HTTP ' + response.status);
      // CDP joins repeated header fields with newlines, which Fetch Headers rejects.
      const header = name => Object.entries(response.headers).find(([k]) => k.toLowerCase() === name)?.[1];
      if (response.url === base + '/runtime-config.json' && !header('cache-control')?.includes('no-store')) {
        errors.push('runtime cache policy');
      }
      if (response.url.startsWith(base + '/assets/')) {
        entry.gzip = header('content-encoding') === 'gzip';
        if (!header('cache-control')?.includes('immutable')) errors.push('asset cache policy');
        if (entry.gzip && !/accept-encoding/i.test(header('vary') ?? '')) errors.push('asset Vary');
        if (!header('content-security-policy')) errors.push('missing CSP');
      }
    });
    session.on('Network.loadingFinished', ({ requestId, encodedDataLength }) => {
      if (requests.has(requestId)) requests.get(requestId).bytes = encodedDataLength;
    });
    session.on('Network.loadingFailed', ({ requestId }) => {
      if (requests.has(requestId)) errors.push('network failure');
    });
    for (const { name, route, verify } of Array.from({ length: repetitions }, () => routes).flat()) {
      requests.clear();
      const start = performance.now();
      await page.goto(base + route, { waitUntil: 'domcontentloaded' });
      await verify(page);
      const readyMs = Math.round(performance.now() - start);
      await page.waitForLoadState('networkidle');
      // Lifecycle notifications can arrive before the separate CDP session
      // has delivered its last byte counts. Keep the original UI ready time.
      const limit = performance.now() + 5000;
      while ([...requests.values()].some(r => r.bytes === null) && performance.now() < limit) {
        await new Promise(resolve => setTimeout(resolve, 50));
      }
      const entries = [...requests.values()];
      const transferredBytes = entries.reduce((total, r) => total + r.bytes, 0);
      const gzipAssets = entries.filter(r => r.gzip).length;
      if (!gzipAssets || entries.some(r => r.bytes === null) || transferredBytes > 500 * 1024) {
        report.failures.push({ profile, name, transferredBytes, gzipAssets,
          incomplete: entries.filter(r => r.bytes === null).length });
      }
      const sizing = await page.evaluate(() => ({
        viewport: innerWidth, content: document.documentElement.scrollWidth,
        sameOriginBytes: [...performance.getEntriesByType('navigation'), ...performance.getEntriesByType('resource')]
          .filter(item => new URL(item.name).origin === location.origin)
          .reduce((total, item) => total + item.transferSize, 0),
      }));
      const result = await new AxeBuilder({ page }).withTags(['wcag2a','wcag2aa','wcag21aa','wcag22aa']).analyze();
      const violations = result.violations.map(v => ({ rule: v.id, count: v.nodes.length }));
      report.observations.push({ profile, name, readyMs, overThreeSeconds: readyMs > 3000, ...sizing,
        transferredBytes, gzipAssets, violations });
      if (sizing.content > sizing.viewport || violations.length) report.failures.push({ profile, name, violations });
    }
    await session.detach();
    const missing = await page.evaluate(async () => {
      const response = await fetch('/assets/absent-m21.js');
      return { status: response.status, cached: response.headers.get('cache-control')?.includes('immutable') ?? false };
    });
    assert.deepEqual(missing, { status: 404, cached: false });
    const other = await context.newPage();
    await other.goto(base + '/account');
    await expect(other.getByLabel('Display name')).toBeVisible();
    await page.getByRole('button', { name: 'Sign out', exact: true }).click();
    await expect(page).toHaveURL(/sign-in/);
    await expect(other).toHaveURL(/sign-in/);
    await expect(other.getByLabel('Display name')).toHaveCount(0);
    if (errors.length) report.failures.push({ profile, label, errors });
  } finally {
    await context.close();
  }
}

const personal = { name: 'accounts', route: '/w/' + fixture.personal.workspace + '/accounts',
  verify: async page => {
    const bank = page.getByRole('article').filter({ hasText: 'Salary bank' });
    await expect(bank).toContainText('21,249.75', { timeout: 15000 });
    await expect(page.getByRole('article').filter({ hasText: 'Wallet' })).toContainText('2,000.00');
  } };
const freelance = { name: 'invoice', route: '/w/' + fixture.freelance.workspace + '/invoices/' + fixture.freelance.invoice,
  verify: async page => {
    await expect(page.getByRole('heading', { name: 'QA-001' })).toBeVisible({ timeout: 15000 });
    for (const [label, amount] of [['Allocated cash', '9,000.00'],['Recorded withholding', '1,000.00'],['Outstanding', '0.00']]) {
      await expect(page.getByText(label, { exact: true }).locator('..').locator('dd')).toContainText('₹' + amount);
    }
  } };
const household = { name: 'household', route: '/w/' + fixture.household.workspace + '/household',
  verify: async page => {
    await expect(page.getByText(/Fixture owner: ₹200\.00/)).toBeVisible({ timeout: 15000 });
    await expect(page.getByText(/Fixture member: ₹0\.00/)).toBeVisible();
    await expect(page.getByText(/Fixture third: −₹200\.00/)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record allowance' })).toHaveCount(0);
  } };

// A real server commit must survive losing the response before the app sees it.
// Run only after the read-only checks. This intentionally changes the fixture.
async function lostResponse() {
  const context = await browser.newContext({ ...devices['Desktop Chrome'], serviceWorkers: 'block' });
  try {
    const page = await context.newPage();
    const owner = fixture.people.owner;
    assert.match(owner.email, /^qa_[a-f0-9]{10}_owner@example\.invalid$/);
    await page.goto(base + '/sign-in');
    await page.getByLabel('Email or username').fill(owner.email);
    await page.getByLabel('Password', { exact: true }).fill(owner.password);
    await page.keyboard.press('Enter');
    await page.waitForURL('**/account');
    await page.goto(base + personal.route);
    await personal.verify(page);
    const { workspace, account } = fixture.personal;
    await page.goto(base + '/w/' + workspace + '/transactions');
    await page.getByRole('combobox', { name: 'Transaction type', exact: true }).selectOption('EXPENSE');
    await page.getByRole('combobox', { name: 'Account', exact: true }).selectOption(account);
    await page.getByRole('combobox', { name: 'Category', exact: true }).selectOption({ index: 1 });
    await page.getByLabel('Title', { exact: true }).fill('Interrupted checkout');
    await page.getByLabel('Amount (INR)', { exact: true }).fill('13.57');
    await page.getByLabel('Date', { exact: true }).fill('2024-03-01');
    const session = await context.newCDPSession(page);
    const endpoint = 'https://api.finance.test:8443/api/v1/workspaces/' + workspace + '/transactions';
    const writes = [];
    page.on('request', req => {
      if (req.url() === endpoint && req.method() === 'POST') {
        writes.push({ key: req.headers()['idempotency-key'], body: req.postData() });
      }
    });
    await session.send('Fetch.enable', { patterns: [{ urlPattern: endpoint, requestStage: 'Response' }] });
    let dropped = false;
    let committed;
    const interception = new Promise((resolve, reject) => {
      session.on('Fetch.requestPaused', async ({ requestId, request, responseStatusCode }) => {
        try {
          if (request.method !== 'POST' || dropped) {
            await session.send('Fetch.continueRequest', { requestId });
            return;
          }
          assert.equal(responseStatusCode, 201);
          const response = await session.send('Fetch.getResponseBody', { requestId });
          committed = JSON.parse(response.base64Encoded ? Buffer.from(response.body, 'base64') : response.body);
          dropped = true;
          await session.send('Fetch.failRequest', { requestId, errorReason: 'ConnectionClosed' });
          resolve();
        } catch (error) {
          await session.send('Fetch.failRequest', { requestId, errorReason: 'Failed' }).catch(() => {});
          reject(error);
        }
      });
    });
    await page.getByRole('button', { name: 'Save transaction' }).click();
    const retry = page.getByRole('button', { name: 'Retry saved request' });
    await Promise.all([interception, expect(retry).toBeVisible({ timeout: 15000 })]);
    await session.detach();
    assert.equal(committed.amount, '13.57');
    assert.match(committed.id, /^[0-9a-f-]{36}$/);
    await retry.click();
    await page.waitForURL('**/transactions/' + committed.id);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Interrupted checkout');
    assert.equal(writes.length, 2);
    assert.ok(writes[0].key && writes[0].body && writes[0].key === writes[1].key && writes[0].body === writes[1].body);
    await page.goto(base + personal.route);
    const bank = page.getByRole('article').filter({ hasText: 'Salary bank' });
    await expect(bank).toContainText('21,236.18', { timeout: 15000 });
    report.lostResponse = { statusBeforeLoss: 201, attempts: writes.length, identicalCommand: true,
      sameEvent: true, originalPosition: '21249.75', amount: '13.57', finalPosition: '21236.18' };
  } finally {
    await context.close();
  }
}

try {
  for (const [profile, options] of [['desktop', devices['Desktop Chrome']], ['emulated Pixel 7', devices['Pixel 7']]]) {
    await check(profile, options, 'owner', [personal, freelance]);
    await check(profile, options, 'third', [household]);
  }
  assert.equal(report.failures.length, 0, 'Browser issues detected. See private report.');
  if (loseResponse) await lostResponse();
  report.completed = true;
} finally {
  await browser.close();
  await writeFile(path.join(directory, 'm21-browser-' + Date.now() + '.json'), JSON.stringify(report, null, 2) + '\n', { flag: 'wx' });
  console.log(JSON.stringify(report));
}
