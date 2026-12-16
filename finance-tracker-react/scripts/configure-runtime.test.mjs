import assert from 'node:assert/strict';
import { mkdtemp, readFile, writeFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
const script = fileURLToPath(new URL('./configure-runtime.mjs', import.meta.url));
const version = JSON.parse(await readFile(new URL('../package.json', import.meta.url), 'utf8')).version;
test('configures a built artifact for a separate HTTPS API without changing JavaScript', async () => {
  const directory = await mkdtemp(path.join(tmpdir(), 'finance-runtime-'));
  try {
    await writeFile(path.join(directory, 'index.html'), '<meta name="finance-api-origin" content="http://localhost:8080"><script src="/assets/app.js"></script>');
    await writeFile(path.join(directory, 'app.js'), 'unchanged-bundle');
    const result = spawnSync(process.execPath, [script, '--api-url', 'https://api.example.com/api/v1', '--environment', 'production', '--out', directory], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr);
    assert.deepEqual(JSON.parse(await readFile(path.join(directory, 'runtime-config.json'), 'utf8')), { apiBaseUrl: 'https://api.example.com/api/v1', frontendVersion: version, environmentLabel: 'production' });
    assert.match(await readFile(path.join(directory, 'index.html'), 'utf8'), /content="https:\/\/api.example.com"/);
    assert.match(await readFile(path.join(directory, '_headers'), 'utf8'), /connect-src 'self' https:\/\/api.example.com/);
    assert.equal(await readFile(path.join(directory, 'app.js'), 'utf8'), 'unchanged-bundle');
    for (const api of ['http://api.example.com/api/v1', 'https://localhost/api/v1', 'https://user:pass@api.example.com/api/v1', 'https://api.example.com/wrong']) {
      const invalid = spawnSync(process.execPath, [script, '--api-url', api, '--environment', 'production', '--out', directory], { encoding: 'utf8' });
      assert.notEqual(invalid.status, 0);
    }
    assert.equal(JSON.parse(await readFile(path.join(directory, 'runtime-config.json'), 'utf8')).apiBaseUrl, 'https://api.example.com/api/v1');
  } finally {
    const target = path.resolve(directory);
    assert.equal(path.dirname(target), path.resolve(tmpdir()));
    assert.ok(path.basename(target).startsWith('finance-runtime-'));
    await rm(target, { recursive: true, force: true });
  }
});
