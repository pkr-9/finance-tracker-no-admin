import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { readFile, readdir, stat } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { plannedOperations } from './contracts.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = name => readFile(path.join(root, name), 'utf8');
const docs = path.join(root, 'docs');
const index = await read('docs/README.md');
const indexed = new Set([...index.matchAll(/\]\(([^\s)#]+\.md)(?:#[^)]*)?\)/g)].map(match => match[1]));
// The same check runs on exported source trees, where Git metadata may be absent.
if (existsSync(path.join(root, '.git'))) {
  const tracked = execFileSync('git', ['ls-files', '-z', '--', ':(icase)*.md'], { cwd: root, encoding: 'utf8' });
  for (const name of tracked.split('\0').filter(Boolean)) {
    if (existsSync(path.join(root, name))) assert.equal(path.posix.dirname(name), 'docs', `Move ${name} directly into docs/`);
  }
}
function headingIds(text) {
  const counts = new Map();
  return [...text.matchAll(/^#{1,6} (.+)$/gm)].map(([, heading]) => {
    const slug = heading.toLowerCase().replace(/[^\p{L}\p{N}_\-\s]/gu, '').replace(/\s/g, '-');
    const count = counts.get(slug) || 0;
    counts.set(slug, count + 1);
    return count ? `${slug}-${count}` : slug;
  });
}
let checked = 0;
const files = await readdir(docs, { withFileTypes: true });
for (const entry of files) {
  assert.ok(entry.isFile() && entry.name.endsWith('.md'), `Expected a Markdown file directly in docs/: ${entry.name}`);
  assert.ok(entry.name === 'README.md' || indexed.has(entry.name), `Link ${entry.name} from docs/README.md`);
  const file = path.join(docs, entry.name);
  const content = await readFile(file, 'utf8');
  for (const [, href] of content.matchAll(/\[[^\]]*\]\(([^\s)]+)\)/g)) {
    if (/^[a-z]+:/i.test(href)) continue;
    const [relative, anchor] = decodeURIComponent(href).split('#');
    const target = relative ? path.resolve(path.dirname(file), relative) : file;
    assert.ok((await stat(target)).isFile(), `Missing document link ${href} in ${file}`);
    if (anchor && target.endsWith('.md')) assert.ok(headingIds(await readFile(target, 'utf8')).includes(anchor), `Missing anchor ${href} in ${file}`);
    checked++;
  }
}
const plan = await read('docs/implementation-plan.md');
const status = await read('docs/module-status.md');
for (let i = 0; i <= 22; i++) {
  const id = `M${String(i).padStart(2, '0')}`;
  assert.ok(plan.includes(`### ${id} —`), `Missing ${id} specification`);
  assert.ok(status.includes(`| [${id}](`), `Missing ${id} status row`);
}
plannedOperations(await read('docs/03-api-contract.md'), plan);
const tools = JSON.parse(await read('toolchain.json'));
const frontend = JSON.parse(await read('finance-tracker-react/package.json'));
const lock = JSON.parse(await read('finance-tracker-react/package-lock.json'));
for (const section of ['dependencies', 'devDependencies']) {
  assert.deepEqual(lock.packages[''][section], frontend[section], `Frontend ${section} differ from the lockfile; regenerate it with npm install`);
  for (const [name, version] of Object.entries(frontend[section] ?? {})) {
    assert.equal(lock.packages[`node_modules/${name}`]?.version, version, `Locked ${name} does not match the pinned manifest version`);
  }
}
assert.equal(frontend.engines.node, tools.node);
assert.equal(frontend.engines.npm, tools.npm);
assert.equal((await read('finance-tracker-react/.node-version')).trim(), tools.node);
assert.ok((await read('finance-tracker-springboot/pom.xml')).includes(`<java.version>${tools.java}</java.version>`));
assert.ok((await read('finance-tracker-springboot/.mvn/wrapper/maven-wrapper.properties')).includes(`apache-maven-${tools.maven}-bin.zip`));
for (const app of ['finance-tracker-react', 'finance-tracker-springboot']) {
  for (const [, image] of (await read(`${app}/Dockerfile`)).matchAll(/^FROM (\S+)/gm)) {
    assert.match(image, /@sha256:[0-9a-f]{64}$/, `Unpinned base image in ${app}`);
  }
}
console.log(`Documentation/toolchain checks passed: ${files.length} documents, ${checked} local links, 23 module specifications, 144 API owners.`);
