import { describe, expect, it, vi } from 'vitest';
import { CsrfTokens } from './csrf';
import { normalizeError, formErrors } from './errors';
import { commandRequest, createCommand, etag, validEtag } from './commands';
import { workspaceTag, actorTag } from './tags';
describe('API primitives', () => {
  it('normalizes errors without exposing server text or arbitrary field names', () => {
    const error = normalizeError({ status: 422, data: { code: 'INVALID_AMOUNT', detail: 'password=private', requestId: 'unsafe', errors: [
      { field: 'amount', code: 'INVALID_AMOUNT', message: 'private' }, { field: '<script>', code: 'INVALID' }, { field: 'hidden', code: 'INVALID' },
    ] } });
    expect(JSON.stringify(error)).not.toContain('private');
    expect(error.requestId).toBeUndefined();
    const setError = vi.fn(); formErrors(error, ['amount'], setError);
    expect(setError).toHaveBeenCalledTimes(1);
    expect(setError).toHaveBeenCalledWith('amount', 'Enter an amount with at most two decimal places.');
  });
  it('preserves safe support references and enforces retry delay', () => {
    const requestId = crypto.randomUUID();
    const error = normalizeError({ status: 429, data: 'private' }, { request: new Request('http://localhost'), response: new Response('', { headers: { 'X-Request-ID': requestId, 'Retry-After': '20' } }) });
    expect(error.requestId).toBe(requestId);
    expect(error.retryAt! - Date.now()).toBeGreaterThan(19_000);
    expect(normalizeError({ status: 'FETCH_ERROR', error: 'secret' }, undefined, true).saveStatus).toBe('unknown');
    expect(normalizeError({ status: 412, data: {} }, undefined, true).saveStatus).toBe('rejected');
    expect(normalizeError({ status: 'PARSING_ERROR', originalStatus: 201, data: 'bad response', error: 'parse' }, undefined, true).saveStatus).toBe('unknown');
  });
  it('captures an immutable command body and strong versions', () => {
    const data = { amount: '1.23' }; const command = createCommand('/transactions', data, '12');
    data.amount = '9.99';
    expect(commandRequest(command).body).toBe('{"amount":"1.23"}');
    expect(commandRequest(command).write.key).toBe(command.key);
    expect(command.etag).toBe('"12"'); expect(Object.isFrozen(command)).toBe(true);
    expect(etag(5)).toBe('"5"'); expect(validEtag('W/"5"')).toBe(false);
    expect(() => etag(Number.MAX_SAFE_INTEGER + 1)).toThrow();
    expect(() => createCommand('/x', { amount: NaN })).toThrow();
  });
  it('scopes invalidation to actor and workspace', () => {
    expect(workspaceTag('a', 'w1', 'Transactions')).not.toEqual(workspaceTag('b', 'w1', 'Transactions'));
    expect(workspaceTag('a', 'w1', 'Transactions')).not.toEqual(workspaceTag('a', 'w2', 'Transactions'));
    expect(actorTag('a', 'Profile')).not.toEqual(workspaceTag('a', 'w1', 'Profile'));
  });
  it('deduplicates CSRF loads and rejects an old session result', async () => {
    const tokens = new CsrfTokens();
    const loader = vi.fn(async () => ({ headerName: 'X-CSRF-TOKEN', token: 'a'.repeat(32) }));
    expect(await Promise.all([tokens.get(loader), tokens.get(loader)])).toEqual(['a'.repeat(32), 'a'.repeat(32)]);
    expect(loader).toHaveBeenCalledTimes(1);
    tokens.clear();
    let resolve!: (value: unknown) => void;
    const pending = tokens.get(() => new Promise(done => { resolve = done; }));
    tokens.clear(); resolve({ headerName: 'X-CSRF-TOKEN', token: 'b'.repeat(32) });
    await expect(pending).rejects.toMatchObject({ code: 'SESSION_CHANGED' });
    await expect(tokens.get(async () => ({ token: 'bad' }))).rejects.toMatchObject({ code: 'INVALID_CSRF_RESPONSE' });
  });
});
