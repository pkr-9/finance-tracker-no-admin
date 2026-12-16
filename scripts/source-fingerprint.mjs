import { createHash } from 'node:crypto';
import { readFile, readdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

// A working-tree identity for handoffs before a reviewed commit exists.
// Never read local secrets, dependency caches or generated build/test artifacts.
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const excluded = new Set(['.git', 'node_modules', 'target', 'dist', 'coverage', 'playwright-report', 'test-results', '.idea', '.settings', '.vscode', '__pycache__']);
async function files(directory) {
  const result = [];
  for (const item of await readdir(path.join(root, directory), { withFileTypes: true })) {
    if (excluded.has(item.name) || item.name.endsWith('.tsbuildinfo') || item.name.endsWith('.log')) continue;
    if (item.name.startsWith('.env') && item.name !== '.env.example') continue;
    const name = `${directory}/${item.name}`;
    if (item.isDirectory()) result.push(...await files(name));
    else if (item.isFile()) result.push(name);
  }
  return result;
}
const paths = ['.gitignore', '.gitattributes', 'toolchain.json'];
for (const directory of ['finance-tracker-react', 'finance-tracker-springboot', '.github', 'contracts', 'scripts', 'infra']) paths.push(...await files(directory));
const fingerprint = createHash('sha256');
for (const name of paths.sort()) {
  const bytes = await readFile(path.join(root, name));
  const content = bytes.includes(0) ? bytes : Buffer.from(bytes.toString('utf8').replaceAll('\r\n', '\n'));
  fingerprint.update(name + '\0').update(createHash('sha256').update(content).digest());
}
console.log(`SHA256 ${fingerprint.digest('hex')} (${paths.length} source/configuration files; text line endings normalized)`);
