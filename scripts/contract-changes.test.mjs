import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { reviewChanges } from './contract-changes.mjs';
const transition = JSON.parse(readFileSync(new URL('../contracts/prelaunch-m11-changes.json', import.meta.url), 'utf8'));
const base = { paths: {} }, current = { paths: { '/api/v1/workspaces/{w}/household/balances': {} } };
const findings = transition.findings.map(f => ({ ...f, level: 3 }));
test('M11 transition recognizes only the exact recorded schema findings', () => {
  assert.equal(reviewChanges(base, current, findings, transition, '0.11.0').approved.length, findings.length);
  for (const key of ['id', 'operation', 'operationId', 'path', 'text', 'fingerprint']) {
    const changed = { ...findings[0], [key]: 'unrelated change' };
    assert.deepEqual(reviewChanges(base, current, [changed], transition, '0.11.0').unexpected, [changed]);
  }
});
test('the exception expires after the household baseline or a different frontend release', () => {
  for (const [old, next, version] of [[current, current, '0.11.0'], [base, base, '0.11.0'], [base, current, '0.12.0']]) {
    assert.equal(reviewChanges(old, next, findings, transition, version).approved.length, 0);
    assert.equal(reviewChanges(old, next, findings, transition, version).unexpected.length, findings.length);
  }
  assert.throws(() => reviewChanges(base, current, {}, transition, '0.11.0'));
  assert.throws(() => reviewChanges(base, current, [{ id: 'bad' }], transition, '0.11.0'));
});
