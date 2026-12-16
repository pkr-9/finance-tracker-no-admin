import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

// A one-transition pre-launch exception, never a general v1 compatibility waiver.
export function reviewChanges(base, current, changes, transition, release) {
  assert.ok(Array.isArray(changes), 'Missing structured oasdiff output');
  const household = '/api/v1/workspaces/{w}/household/balances';
  const eligible = release === '0.11.0' && transition.release === release && !base.paths[household] && Boolean(current.paths[household]);
  const fields = ['id', 'operation', 'operationId', 'path', 'text', 'fingerprint'];
  const approved = [], unexpected = [];
  for (const change of changes) {
    assert.ok(Number.isInteger(change.level) && typeof change.id === 'string', 'Malformed oasdiff finding');
    if (change.level < 3) continue;
    if (eligible && transition.findings.some(known => fields.every(key => known[key] === change[key]))) approved.push(change);
    else unexpected.push(change);
  }
  return { approved, unexpected };
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const read = async file => JSON.parse(await readFile(file, 'utf8'));
  const [base, current, changes, transition, frontend] = await Promise.all([
    read(process.argv[2]), read(process.argv[3]), read(process.argv[4]),
    read(new URL('../contracts/prelaunch-m11-changes.json', import.meta.url)),
    read(new URL('../finance-tracker-react/package.json', import.meta.url)),
  ]);
  const result = reviewChanges(base, current, changes, transition, frontend.version);
  console.log(`Explicit M11 pre-launch transition findings: ${result.approved.length}; unexpected breaking changes: ${result.unexpected.length}.`);
  assert.deepEqual(result.unexpected, [], 'Unexpected API break: use a versioned contract or resolve compatibility');
}
