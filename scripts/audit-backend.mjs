import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

export function mavenQueries(bom) {
  assert.equal(bom.bomFormat, 'CycloneDX', 'Expected a generated CycloneDX inventory');
  assert.ok(Array.isArray(bom.components) && bom.components.length > 0, 'Empty dependency inventory');
  const queries = new Map();
  for (const component of bom.components) {
    assert.ok(component.purl?.startsWith('pkg:maven/'), 'Unrecognized dependency ecosystem; extend the audit before accepting it');
    assert.ok(component.group && component.name && component.version, 'Unversioned Maven dependency');
    const query = { package: { ecosystem: 'Maven', name: `${component.group}:${component.name}` }, version: component.version };
    queries.set(`${query.package.name}@${query.version}`, query);
  }
  return [...queries.values()];
}

export function findingsFrom(queries, response) {
  assert.ok(Array.isArray(response.results), 'OSV did not return a result array');
  assert.equal(response.results.length, queries.length, 'Incomplete OSV response');
  return response.results.flatMap((result, index) => {
    assert.ok(result && typeof result === 'object' && !Array.isArray(result) && !result.error, 'Invalid OSV result');
    // Any findings fail this initial gate, so a truncated result must never become a pass.
    assert.ok(!result.next_page_token, 'Paginated vulnerability findings require investigation');
    assert.ok(result.vulns === undefined || Array.isArray(result.vulns), 'Malformed vulnerability list');
    return (result.vulns ?? []).map(vulnerability => {
      assert.equal(typeof vulnerability.id, 'string', 'Missing vulnerability identifier');
      return { package: queries[index].package.name, version: queries[index].version, id: vulnerability.id };
    });
  });
}

export async function audit(bom, fetcher = fetch) {
  const queries = mavenQueries(bom);
  const findings = [];
  for (let start = 0; start < queries.length; start += 100) {
    const batch = queries.slice(start, start + 100);
    const response = await fetcher('https://api.osv.dev/v1/querybatch', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ queries: batch }), signal: AbortSignal.timeout(60000),
    });
    assert.ok(response.ok, `OSV lookup failed: HTTP ${response.status}`);
    findings.push(...findingsFrom(batch, await response.json()));
  }
  return { checkedAt: new Date().toISOString(), source: 'https://api.osv.dev/v1/querybatch', packages: queries.length, findings };
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const bomPath = process.argv[2] ?? 'finance-tracker-springboot/target/bom.json';
  const result = await audit(JSON.parse(await readFile(bomPath, 'utf8')));
  if (process.argv[3]) await writeFile(process.argv[3], JSON.stringify(result, null, 2) + '\n');
  console.log(JSON.stringify(result, null, 2));
  assert.equal(result.findings.length, 0, 'Known dependency vulnerabilities require investigation before merging');
}
