import { test } from 'node:test';
import assert from 'node:assert/strict';
import { audit, findingsFrom, mavenQueries } from './audit-backend.mjs';

const bom = { bomFormat: 'CycloneDX', components: [{ group: 'org.example', name: 'fixture', version: '1.0.0', purl: 'pkg:maven/org.example/fixture@1.0.0' }] };
const queries = mavenQueries(bom);

test('rejects an empty or unrecognized dependency inventory', () => {
  assert.throws(() => mavenQueries({ bomFormat: 'CycloneDX', components: [] }), /Empty/);
  assert.throws(() => mavenQueries({ ...bom, components: [{ ...bom.components[0], purl: 'pkg:unknown/fixture@1' }] }), /Unrecognized/);
});
test('never accepts missing, malformed or paginated vulnerability results', () => {
  for (const response of [{}, { results: [] }, { results: [null] }, { results: [{ error: 'failed' }] }, { results: [{ vulns: null }] }, { results: [{ next_page_token: 'next' }] }]) {
    assert.throws(() => findingsFrom(queries, response));
  }
});
test('reports the affected package instead of losing a vulnerability in batch mapping', () => {
  assert.deepEqual(findingsFrom(queries, { results: [{ vulns: [{ id: 'GHSA-synthetic-fixture' }] }] }),
    [{ package: 'org.example:fixture', version: '1.0.0', id: 'GHSA-synthetic-fixture' }]);
  assert.deepEqual(findingsFrom(queries, { results: [{}] }), []);
});
test('network failures cannot produce successful audit evidence', async () => {
  await assert.rejects(audit(bom, async () => ({ ok: false, status: 503 })), /HTTP 503/);
  await assert.rejects(audit(bom, async () => { throw new Error('Network unavailable'); }), /Network unavailable/);
});
