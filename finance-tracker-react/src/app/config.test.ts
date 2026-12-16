import { describe, expect, it, vi } from 'vitest';
import { loadRuntimeConfig, validateConfig } from './config';
const valid = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.14.0', environmentLabel: 'local' };
describe('runtime deployment configuration', () => {
  it('accepts only the approved API origin and public fields', () => {
    expect(validateConfig(valid, 'http://localhost:8080', '0.14.0')).toEqual(valid);
    expect(validateConfig({ ...valid, apiBaseUrl: 'https://api.example.com/api/v1', environmentLabel: 'production' }, 'https://api.example.com', '0.14.0').environmentLabel).toBe('production');
  });
  it.each([
    null, {}, { ...valid, secret: 'bad' }, { ...valid, frontendVersion: 'older' },
    { ...valid, environmentLabel: 'production' }, { ...valid, apiBaseUrl: 'http://localhost:8080/api/v1?secret=x' },
    { ...valid, apiBaseUrl: 'https://attacker.example/api/v1' }, { ...valid, apiBaseUrl: 'http://user:pass@localhost:8080/api/v1' },
    { ...valid, apiBaseUrl: 'http://localhost:8080/api' }, { ...valid, environmentLabel: 'unknown' },
  ])('rejects invalid or untrusted configuration', value => expect(() => validateConfig(value, 'http://localhost:8080', '0.14.0')).toThrow());
  it('fails usefully on missing config or SPA fallback HTML', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('<html>fallback</html>', { headers: { 'content-type': 'text/html' } }));
    await expect(loadRuntimeConfig('http://localhost:8080', '0.14.0')).rejects.toMatchObject({ code: 'MISSING_CONFIG' });
  });
  it('loads with no credentials, no cache and no redirects', async () => {
    const fetch = vi.spyOn(globalThis, 'fetch').mockResolvedValue(Response.json(valid));
    await expect(loadRuntimeConfig('http://localhost:8080', '0.14.0')).resolves.toEqual(valid);
    expect(fetch).toHaveBeenCalledWith('/runtime-config.json', expect.objectContaining({ credentials: 'omit', cache: 'no-store', redirect: 'error' }));
  });
  it('handles invalid JSON and oversized configuration', async () => {
    const fetch = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{bad', { headers: { 'content-type': 'application/json' } }));
    await expect(loadRuntimeConfig('http://localhost:8080', '0.14.0')).rejects.toThrow('site configuration');
    fetch.mockResolvedValue(Response.json({ ...valid, oversized: 'x'.repeat(5000) }));
    await expect(loadRuntimeConfig('http://localhost:8080', '0.14.0')).rejects.toMatchObject({ code: 'INVALID_CONFIG' });
  });
});
