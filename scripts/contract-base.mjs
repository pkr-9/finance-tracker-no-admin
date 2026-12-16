import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

// M04 deliberately disables these insecure pre-v1 routes. No v1 compatibility is waived.
export function retireLegacy(base, retired) {
  const result = structuredClone(base);
  for (const route of retired) {
    assert.ok(route === '/' || (route.startsWith('/api/') && !route.startsWith('/api/v1/')), 'Cannot waive a v1 or unrelated contract');
    delete result.paths[route];
  }
  return result;
}
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const retired = JSON.parse(await readFile(new URL('../contracts/retired-legacy-paths.json', import.meta.url), 'utf8'));
  const base = JSON.parse(await readFile(process.argv[2], 'utf8'));
  await writeFile(process.argv[3], JSON.stringify(retireLegacy(base, retired), null, 2) + '\n');
}
