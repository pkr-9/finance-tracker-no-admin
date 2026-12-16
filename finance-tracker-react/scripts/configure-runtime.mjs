import { readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { parseArgs } from 'node:util';
import { deliveryRoutes } from './delivery-routes.mjs';
const { values } = parseArgs({ options: { 'api-url': { type: 'string' }, environment: { type: 'string' }, out: { type: 'string', default: 'dist' } } });
const api = new URL(values['api-url'] ?? '');
const environment = values.environment;
const loopback = ['localhost', '127.0.0.1', '[::1]'].includes(api.hostname);
if (!['local', 'staging', 'production'].includes(environment) || api.username || api.password || api.hash || api.search || api.pathname !== '/api/v1' ||
    (environment === 'local' ? !loopback || !['http:', 'https:'].includes(api.protocol) : api.protocol !== 'https:' || loopback)) throw new Error('Expected an approved API URL ending /api/v1; staging/production require HTTPS');
const out = path.resolve(values.out);
const version = JSON.parse(await readFile(new URL('../package.json', import.meta.url), 'utf8')).version;
const indexFile = path.join(out, 'index.html');
const index = await readFile(indexFile, 'utf8');
if (!index.includes('name="finance-api-origin"')) throw new Error('Missing independent approved-origin metadata');
await writeFile(indexFile, index.replace(/(<meta name="finance-api-origin" content=")[^"]*(")/, '$1' + api.origin + '$2'));
await writeFile(path.join(out, 'runtime-config.json'), JSON.stringify({ apiBaseUrl: api.href, frontendVersion: version, environmentLabel: environment }, null, 2) + '\n');
const csp = "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; connect-src 'self' " + api.origin + "; base-uri 'none'; form-action 'self'; frame-ancestors 'none'; object-src 'none'";
await writeFile(path.join(out, '_headers'), '/*\n  Content-Security-Policy: ' + csp + '\n  X-Content-Type-Options: nosniff\n  Referrer-Policy: no-referrer\n  X-Frame-Options: DENY\n  Permissions-Policy: camera=(), microphone=(), geolocation=()\n' +
  [...deliveryRoutes, '/index.html'].map(route => route + '\n  Cache-Control: no-cache\n').join('') +
  '/runtime-config.json\n  Cache-Control: no-store\n/assets/*\n  Cache-Control: public, max-age=31536000, immutable\n');
await writeFile(path.join(out, '_redirects'), deliveryRoutes.filter(route => route !== '/').map(route => route + ' /index.html 200').join('\n') + '\n');
await writeFile(path.join(out, '404.html'), '<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Page not found</title><main><h1>Page not found</h1><a href="/">Go to Finance Tracker</a></main></html>\n');
// Used by the optional non-root static container; Pages consumes _headers instead.
await writeFile(path.join(out, 'security-headers.conf'), 'add_header Content-Security-Policy "' + csp + '" always;\n' +
  'add_header X-Content-Type-Options nosniff always;\nadd_header Referrer-Policy no-referrer always;\nadd_header X-Frame-Options DENY always;\nadd_header Permissions-Policy "camera=(), microphone=(), geolocation=()" always;\n');
console.log('Configured public runtime files for ' + environment + '. Apply matching API CORS and hosting headers before promotion.');
