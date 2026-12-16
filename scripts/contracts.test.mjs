import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { canonicalize, normalizeSchemaTypes, plannedOperations } from './contracts.mjs';
import { retireLegacy } from './contract-base.mjs';

test('M04 retirement allowance cannot hide v1 or unlisted breaking changes', () => {
  const base = { paths: { '/': {}, '/api/auth/login': {}, '/api/v1/service-info': {}, '/api/unlisted': {} } };
  assert.deepEqual(Object.keys(retireLegacy(base, ['/', '/api/auth/login']).paths), ['/api/v1/service-info', '/api/unlisted']);
  assert.ok(base.paths['/api/auth/login']);
  assert.throws(() => retireLegacy(base, ['/api/v1/service-info']), /Cannot waive/);
  assert.throws(() => retireLegacy(base, ['/unrelated']), /Cannot waive/);
});

test('canonical output preserves ordered arrays and exact scalar values', () => {
  assert.equal(JSON.stringify(canonicalize({ z: ['2.00', '1.00'], a: { y: null, b: true } })), '{"a":{"b":true,"y":null},"z":["2.00","1.00"]}');
});
test('schema type unions are stable across exports while examples keep their order', () => {
  const schema = { properties: { notes: { type: ['string', 'null'], examples: [{ type: ['string', 'null'] }] } } };
  normalizeSchemaTypes(schema);
  assert.deepEqual(schema.properties.notes.type, ['null', 'string']);
  assert.deepEqual(schema.properties.notes.examples[0].type, ['string', 'null']);
});
test('catalog validation rejects missing and duplicate module ownership', async () => {
  const api = await readFile(new URL('../docs/03-api-contract.md', import.meta.url), 'utf8');
  const plan = await readFile(new URL('../docs/implementation-plan.md', import.meta.url), 'utf8');
  assert.equal(plannedOperations(api, plan).operations.length, 144);
  assert.throws(() => plannedOperations(api, plan.replace('| M02 | SERVICE-INFO |', '| M02 | MISSING-OP |')), /Exactly one module/);
  assert.throws(() => plannedOperations(api, plan + '\n| M03 | SERVICE-INFO |'), /Exactly one module/);
});
