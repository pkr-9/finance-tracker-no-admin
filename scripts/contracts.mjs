import assert from 'node:assert/strict';
import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = (name) => readFile(path.join(root, name), 'utf8');
export function canonicalize(value) {
  if (Array.isArray(value)) return value.map(canonicalize);
  if (value && typeof value === 'object') return Object.fromEntries(Object.keys(value).sort().map(key => [key, canonicalize(value[key])]));
  return value;
}
// JSON Schema type unions have set semantics. Some Springdoc exports enumerate them in JVM-dependent order.
export function normalizeSchemaTypes(schema) {
  if (!schema || typeof schema !== 'object') return;
  if (Array.isArray(schema.type)) schema.type.sort();
  for (const child of Object.values(schema.properties ?? {})) normalizeSchemaTypes(child);
  for (const key of ['items', 'additionalProperties', 'not']) normalizeSchemaTypes(schema[key]);
  for (const key of ['allOf', 'anyOf', 'oneOf', 'prefixItems']) {
    for (const child of schema[key] ?? []) normalizeSchemaTypes(child);
  }
}
export function plannedOperations(apiDoc, plan) {
  const owners = [...plan.matchAll(/^\| (M\d{2}) \| ([A-Z][A-Z0-9*, -]+) \|$/gm)];
  const operations = [...apiDoc.matchAll(/^\| ([A-Z][A-Z0-9-]+) \| (GET|POST|PUT|PATCH|DELETE) `([^`]+)` \|/gm)].map(([, id, method, route]) => {
    const matches = owners.filter(([, , patterns]) => patterns.split(', ').some(pattern => pattern.endsWith('*') ? id.startsWith(pattern.slice(0, -1)) : pattern === id));
    assert.equal(matches.length, 1, `Exactly one module must own ${id}`);
    return { id, method, path: '/api/v1' + route, owner: matches[0][1], status: 'planned' };
  });
  assert.equal(operations.length, 144, 'Review inventory count when the approved catalog changes');
  assert.equal(new Set(operations.map(op => op.id)).size, operations.length, 'Duplicate operation ID');
  return { description: 'Design inventory only; not implemented capabilities. See openapi.json for the running API.', operations };
}
async function saveOrCheck(name, value, write) {
  const content = JSON.stringify(canonicalize(value), null, 2) + '\n';
  if (write) await writeFile(path.join(root, name), content);
  else assert.equal(await read(name), content, `${name} drifted. Regenerate and review the diff.`);
}
export async function run(args) {
  const write = args.includes('--write');
  await mkdir(path.join(root, 'contracts'), { recursive: true });
  const planned = plannedOperations(await read('docs/03-api-contract.md'), await read('docs/implementation-plan.md'));
  await saveOrCheck('contracts/planned-operations.json', planned, write);
  if (!args.includes('--inventory-only')) {
    const actual = JSON.parse(await read('finance-tracker-springboot/target/generated-openapi.json'));
    assert.match(actual.openapi, /^3\./);
    assert.ok(actual.paths['/api/v1/auth/session'], 'M04 session API must be present');
    assert.ok(actual.paths['/api/v1/workspaces'], 'M05 workspace API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/accounts'], 'M06 financial account API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/transactions'], 'M07 transactions API must be present');
    assert.ok(actual.paths['/api/v1/owned-area-transfers'], 'M07 atomic transfer API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/reports/summary'], 'M08 summary API must be present');
    assert.ok(actual.paths['/api/v1/reports/overview'], 'M08 overview API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/budgets'], 'M09 monthly budgets API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/recurring-rules'], 'M10 recurring rules API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/occurrences'], 'M10 occurrences API must be present');
    assert.ok(Object.keys(actual.paths).every(route => route.startsWith('/api/v1/')), 'Retired legacy APIs must not be advertised');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/household/balances'], 'M11 shared balances API must be present');
    assert.ok(actual.paths['/api/v1/workspaces/{w}/household/events/{id}/my-funding'], 'M11 owner-only private funding API must be present');
    for (const route of ['/household/settlements', '/household/settlement-reversals/{id}/decision', '/my-departure-statement', '/history', '/departure', '/members/{userId}/removal']) {
      assert.ok(actual.paths['/api/v1/workspaces/{w}' + route], 'Missing M12 operation: ' + route);
    }
    for (const route of ['/clients', '/invoices/{id}/adjustments', '/invoices/{id}/void', '/receipts/{eventId}/allocations']) {
      assert.ok(actual.paths['/api/v1/workspaces/{w}' + route], 'Missing M13 operation: ' + route);
    }
    // Environment-dependent generated hostnames do not belong in a reusable contract.
    for (const route of ['/transactions/{id}/business-classification', '/reimbursement-claims', '/equipment', '/tax-plans/{year}', '/tax-plans/{year}/payments', '/tax-plans/{year}/planned-payments/{id}', '/reports/freelance', '/business-history/{id}']) {
      assert.ok(actual.paths['/api/v1/workspaces/{w}' + route], 'Missing M14 operation: ' + route);
    }
    for (const route of ['/imports', '/imports/{id}/mapping', '/imports/{id}/rows', '/imports/{id}/decisions', '/imports/{id}/commit', '/imports/{id}/cancellation', '/imports/{id}/undo-preview', '/imports/{id}/undo']) {
      assert.ok(actual.paths['/api/v1/workspaces/{w}' + route], 'Missing M15 operation: ' + route);
    }
    delete actual.servers;
    for (const route of ['/workspaces/{w}/exports', '/account-exports', '/exports/{id}', '/exports/{id}/download']) {
      assert.ok(actual.paths['/api/v1' + route], 'Missing M16 operation: ' + route);
    }
    for (const method of ['get', 'patch']) {
      assert.ok(actual.paths['/api/v1/notification-preferences']?.[method], 'Missing M17 preference operation: ' + method);
    }
    for (const schema of Object.values(actual.components.schemas)) normalizeSchemaTypes(schema);
    await saveOrCheck('contracts/openapi.json', actual, write);
    console.log(`Implemented OpenAPI snapshot verified: ${Object.values(actual.paths).reduce((n, item) => n + Object.keys(item).filter(k => /^(get|post|put|patch|delete|head|options|trace)$/.test(k)).length, 0)} operations.`);
  }
  console.log('144 planned operations have exactly one implementation owner.');
}
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) await run(process.argv.slice(2));
