// Synthetic container deployment only. TLS trust is independently checked by
// scripts/rehearsal-smoke.py; this browser context alone tolerates the local CA.
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { chromium } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const root = path.resolve(import.meta.dirname, '../..');
const directory = path.resolve(process.argv[2] ?? '');
assert.equal(path.dirname(directory), path.join(root, '.local'));
const info = JSON.parse(await readFile(path.join(directory, 'context.json'), 'utf8'));
assert.equal(info.kind, 'synthetic-rehearsal');
assert.equal(path.basename(directory), info.project);
const compose = ['compose', '--env-file', path.join(directory, 'compose.env'), '-f', path.join(root, 'infra/compose.rehearsal.yml')];
const apiId = execFileSync('docker', [...compose, 'ps', '-q', 'api'], { encoding: 'utf8' }).trim();
assert.ok(apiId, 'Local API container exists');
const readinessDeadline = Date.now() + 240_000;
while (execFileSync('docker', ['inspect', '--format', '{{.State.Health.Status}}', apiId], { encoding: 'utf8' }).trim() !== 'healthy') {
  assert.ok(Date.now() < readinessDeadline, 'Local API completed recovery before browser tests');
  await new Promise(resolve => setTimeout(resolve, 3000));
}
function mail(route) {
  return JSON.parse(execFileSync('docker', ['run', '--rm', '--network', `container:${apiId}`, '--entrypoint', 'python3', info.toolsImage, '-c', `import urllib.request; print(urllib.request.urlopen('http://127.0.0.1:8025${route}').read().decode())`], { encoding: 'utf8' }));
}
const browser = await chromium.launch({ args: ['--host-resolver-rules=MAP app.finance.test 127.0.0.1,MAP api.finance.test 127.0.0.1', '--no-proxy-server'] });
const context = await browser.newContext({ ignoreHTTPSErrors: true });
const page = await context.newPage();
const errors = [];
page.on('pageerror', error => errors.push(error.name));
await page.addInitScript(() => { window.deploymentCsp = []; document.addEventListener('securitypolicyviolation', event => window.deploymentCsp.push(event.violatedDirective)); });
const origin = 'https://app.finance.test:8443';
const base = 'https://api.finance.test:8443/api/v1';
const name = `m19browser${Date.now()}`;
const email = name + '@example.invalid';
const password = 'Synthetic browser rehearsal 56!';
try {
  await page.goto(origin + '/register');
  await page.getByLabel('Email address', { exact: true }).fill(email);
  await page.getByLabel('Username', { exact: true }).fill(name);
  await page.getByLabel('Display name').fill('Synthetic deployment');
  await page.getByLabel('New password', { exact: true }).fill(password);
  await page.getByRole('checkbox', { name: 'I am at least 18 years old.' }).check();
  await page.getByRole('checkbox', { name: /I accept/ }).check();
  await page.getByRole('button', { name: 'Create account' }).click();
  await page.getByRole('heading', { name: 'Check your email' }).waitFor();
  let token;
  for (let i = 0; i < 40 && !token; i++) {
    const item = mail('/api/v1/messages').messages?.find(message => message.To.some(to => to.Address === email));
    if (item) token = mail('/api/v1/message/' + item.ID).Text.match(/#token=([A-Za-z0-9_-]{43})/)?.[1];
    if (!token) await new Promise(resolve => setTimeout(resolve, 1000));
  }
  assert.ok(token, 'Synthetic verification email arrived');
  await page.goto(origin + '/verify-email#token=' + token);
  await page.getByRole('button', { name: 'Confirm email' }).click();
  await page.waitForURL(/sign-in/);
  await page.getByLabel('Email or username').fill(email);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await page.getByRole('heading', { name: 'Your account', exact: true }).waitFor();
  const api = (method, route, body) => page.evaluate(async ({ method, route, body, base }) => {
    const headers = {};
    if (body !== undefined) {
      const csrf = await (await fetch(base + '/auth/csrf', { credentials: 'include' })).json();
      headers['X-CSRF-TOKEN'] = csrf.token; headers['Content-Type'] = 'application/json'; headers['Idempotency-Key'] = crypto.randomUUID();
    }
    const response = await fetch(base + route, { method, headers, credentials: 'include', body: body === undefined ? undefined : JSON.stringify(body) });
    if (!response.ok) throw new Error('Synthetic API failed: ' + response.status);
    return response.json();
  }, { method, route, body, base });
  const area = await api('POST', '/workspaces', { kind: 'PERSONAL', name: 'Deployment browser check', timezone: 'Asia/Kolkata' });
  const today = new Date().toISOString().slice(0, 10);
  const prefix = '/workspaces/' + area.id;
  const account = await api('POST', prefix + '/accounts', { name: 'Synthetic bank', type: 'BANK', openingBalance: '100.00', openingDate: today });
  const categories = await api('GET', prefix + '/categories');
  await api('POST', prefix + '/transactions', { type: 'EXPENSE', accountId: account.id, categoryId: categories.find(c => c.applicableTo === 'EXPENSE').id, date: today, amount: '20.00', title: 'Synthetic expense' });
  assert.equal((await api('GET', prefix + '/accounts/' + account.id)).position, '80.00');
  for (const route of ['/w/' + area.id + '/transactions', '/w/' + area.id + '/reports']) {
    await page.goto(origin + route);
    await page.waitForLoadState('networkidle');
    if (route.endsWith('/reports')) {
      await page.getByRole('button', { name: 'Show chart', exact: true }).click();
      await page.locator('figure.trend-chart svg').waitFor();
      await page.waitForLoadState('networkidle');
    }
    assert.deepEqual(await page.evaluate(() => window.deploymentCsp), [], 'No enforced CSP failures');
    const accessibility = await new AxeBuilder({ page }).analyze();
    assert.deepEqual(accessibility.violations.filter(v => ['serious', 'critical'].includes(v.impact)).map(v => v.id), []);
  }
  assert.deepEqual(errors, []);
  await page.screenshot({ path: path.join(root, '.artifacts/m19-browser.png'), fullPage: true });
  await writeFile(path.join(directory, 'browser.json'), JSON.stringify({ passed: true, realBrowserCors: true, registrationVerificationLogin: true, exactFinancialPosition: '80.00', enforcedCsp: true, seriousAccessibilityViolations: 0, localCaExceptionOnly: true }, null, 2) + '\n');
  console.log('Local HTTPS browser registration, financial entry, reports, CSP and accessibility checks passed.');
} finally {
  await browser.close();
}
