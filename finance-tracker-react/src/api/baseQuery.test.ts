import { afterEach, describe, expect, it, vi } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../test/server';
import { baseApi } from './baseApi';
import type { FinanceRequest } from './baseQuery';
import { createAppStore } from '../app/store';
import { createCommand, commandRequest } from './commands';
import { sessionCleared, sessionEstablished } from './session';
// Explicit future-contract test doubles. These are not implemented identity/ledger APIs.
const testApi = baseApi.injectEndpoints({ endpoints: build => ({
  fixtureRead: build.query<unknown, string | FinanceRequest>({ query: request => typeof request === 'string' ? { url: request } : request }),
  fixtureWrite: build.mutation<unknown, FinanceRequest>({ query: request => request }),
}) });
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.14.0', environmentLabel: 'local' as const };
const apps: ReturnType<typeof createAppStore>[] = [];
const makeApp = () => { const app = createAppStore(config); app.runtime.wait = vi.fn(async () => {}); apps.push(app); return app; };
const url = config.apiBaseUrl;
afterEach(() => { for (const app of apps.splice(0)) app.store.dispatch(baseApi.util.resetApiState()); });
describe('shared API transport', () => {
  it('sends cookie credentials, strips JWT and retries reads at most twice', async () => {
    let count = 0;
    const fetch = vi.spyOn(globalThis, 'fetch');
    server.use(http.get(url + '/fixture', ({ request }) => {
      count++; expect(request.headers.get('Authorization')).toBeNull();
      expect(request.headers.get('X-Request-ID')).toMatch(/^[0-9a-f-]{36}$/);
      return HttpResponse.json({ code: 'UNAVAILABLE' }, { status: 503 });
    }));
    const { store, runtime } = makeApp();
    const result = await store.dispatch(testApi.endpoints.fixtureRead.initiate({ url: '/fixture', headers: { Authorization: 'Bearer synthetic-retired-token' } }));
    expect(result.error).toMatchObject({ status: 503 }); expect(count).toBe(3); expect(runtime.wait).toHaveBeenCalledTimes(2);
    // MSW reconstructs its handler Request; inspect credentials at the actual fetch boundary.
    for (const [request] of fetch.mock.calls) expect((request as Request).credentials).toBe('include');
  });
  it('honors Retry-After and never retries authorization failures', async () => {
    let count = 0;
    server.use(http.get(url + '/fixture', () => { count++; return HttpResponse.json({}, { status: 503, headers: { 'Retry-After': '30' } }); }));
    const { store } = makeApp();
    const result = await store.dispatch(testApi.endpoints.fixtureRead.initiate('/fixture'));
    expect(result.error).toMatchObject({ status: 503 }); expect(count).toBe(1);
  });
  it('replays CSRF rejection once with the same command key and exact body', async () => {
    let tokens = 0; const requests: { key: string | null; body: string; token: string | null }[] = [];
    server.use(http.get(url + '/auth/csrf', () => { tokens++; return HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: String(tokens).repeat(32) }); }),
      http.post(url + '/fixture', async ({ request }) => {
        requests.push({ key: request.headers.get('Idempotency-Key'), body: await request.text(), token: request.headers.get('X-CSRF-TOKEN') });
        return requests.length === 1 ? HttpResponse.json({ code: 'CSRF_INVALID' }, { status: 403 }) : HttpResponse.json({ id: 'saved' });
      }));
    const { store } = makeApp(); const intent = createCommand('/fixture', { amount: '0.10' });
    const result = await store.dispatch(testApi.endpoints.fixtureWrite.initiate(commandRequest(intent)));
    expect(result.data).toEqual({ id: 'saved' }); expect(tokens).toBe(2);
    expect(requests.map(item => item.key)).toEqual([intent.key, intent.key]);
    expect(requests.map(item => item.body)).toEqual([intent.body, intent.body]);
    expect(requests[0].token).not.toEqual(requests[1].token);
    expect(JSON.stringify(store.getState())).not.toContain('2222222222222222');
  });
  it.each([500, 412, 403])('does not retry a mutation after %s', async status => {
    let calls = 0;
    server.use(http.get(url + '/auth/csrf', () => HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'a'.repeat(32) })),
      http.post(url + '/fixture', () => { calls++; return HttpResponse.json({ detail: 'secret' }, { status }); }));
    const { store } = makeApp();
    const result = await store.dispatch(testApi.endpoints.fixtureWrite.initiate(commandRequest(createCommand('/fixture', { amount: '1.00' }))));
    expect(result.error).toMatchObject({ status, saveStatus: status === 500 ? 'unknown' : 'rejected' }); expect(calls).toBe(1);
  });
  it('rejects external URLs and writes without a policy before any request', async () => {
    const { store } = makeApp();
    expect((await store.dispatch(testApi.endpoints.fixtureRead.initiate('https://evil.example/x'))).error).toMatchObject({ code: 'INVALID_API_PATH' });
    expect((await store.dispatch(testApi.endpoints.fixtureWrite.initiate({ url: '/fixture', method: 'POST' }))).error).toMatchObject({ code: 'WRITE_POLICY_REQUIRED' });
    expect((await store.dispatch(testApi.endpoints.fixtureWrite.initiate({ url: '/fixture', method: 'PATCH', write: { kind: 'versioned', etag: 'W/"1"' } }))).error).toMatchObject({ code: 'INVALID_ETAG' });
    expect((await store.dispatch(testApi.endpoints.fixtureWrite.initiate({ url: '/fixture', method: 'POST', write: { kind: 'command', key: 'invalid' } }))).error).toMatchObject({ code: 'INVALID_COMMAND_KEY' });
  });
  it('sends the resource version and stops after one CSRF refresh', async () => {
    let calls = 0;
    server.use(http.get(url + '/auth/csrf', () => HttpResponse.json({ headerName: 'X-CSRF-TOKEN', token: 'a'.repeat(32) })),
      http.patch(url + '/fixture', ({ request }) => {
        calls++; expect(request.headers.get('If-Match')).toBe('"9"');
        return HttpResponse.json({ code: 'CSRF_INVALID' }, { status: 403 });
      }));
    const { store } = makeApp();
    const result = await store.dispatch(testApi.endpoints.fixtureWrite.initiate({ url: '/fixture', method: 'PATCH', body: { name: 'fixture' }, write: { kind: 'versioned', etag: '"9"' } }));
    expect(result.error).toMatchObject({ status: 403 }); expect(calls).toBe(2);
  });
  it('does not send a write if the security token cannot be obtained', async () => {
    server.use(http.get(url + '/auth/csrf', () => HttpResponse.json({ token: 'invalid' })));
    const { store } = makeApp();
    const result = await store.dispatch(testApi.endpoints.fixtureWrite.initiate({ url: '/fixture', method: 'POST', write: { kind: 'unkeyed' } }));
    expect(result.error).toMatchObject({ code: 'INVALID_CSRF_RESPONSE' });
  });
  it('does not repopulate private cache from a response after session clearing', async () => {
    let finish!: () => void;
    server.use(http.get(url + '/delayed', async () => {
      await new Promise<void>(resolve => { finish = resolve; });
      return HttpResponse.json({ memo: 'old-session-private' });
    }));
    const { store } = makeApp();
    const pending = store.dispatch(testApi.endpoints.fixtureRead.initiate('/delayed'));
    await vi.waitFor(() => expect(finish).toBeTypeOf('function'));
    store.dispatch(sessionCleared({ reason: 'logout' })); finish(); await pending;
    expect(JSON.stringify(store.getState())).not.toContain('old-session-private');
    expect(Object.keys(store.getState().financeApi.queries)).toHaveLength(0);
  });
  it('clears cached private data on 401 and across tabs without persisting it', async () => {
    const post = vi.fn(), close = vi.fn();
    const channel = { onmessage: null as ((event: { data: unknown }) => void) | null, postMessage: post, close };
    vi.stubGlobal('BroadcastChannel', vi.fn(function () { return channel; }));
    localStorage.setItem('token', 'retired-jwt');
    const app = makeApp(); const disconnect = app.connectBrowser();
    server.use(http.get(url + '/private', () => HttpResponse.json({ privateMemo: 'private-finance' })),
      http.get(url + '/expired', () => HttpResponse.json({ code: 'SESSION_EXPIRED' }, { status: 401 })));
    await app.store.dispatch(testApi.endpoints.fixtureRead.initiate('/private'));
    expect(JSON.stringify(app.store.getState())).toContain('private-finance');
    await app.store.dispatch(testApi.endpoints.fixtureRead.initiate('/expired'));
    expect(JSON.stringify(app.store.getState())).not.toContain('private-finance');
    expect(app.store.getState().presentation.epoch).toBe(1);
    expect(localStorage.length).toBe(0); expect(sessionStorage.length).toBe(0);
    expect(post).toHaveBeenCalledWith('session-cleared');
    channel.onmessage!({ data: 'session-cleared' });
    expect(app.store.getState().presentation.epoch).toBe(2); expect(post).toHaveBeenCalledTimes(1);
    app.store.dispatch(sessionCleared({ reason: 'logout' })); expect(app.runtime.generation).toBe(3);
    disconnect(); expect(close).toHaveBeenCalled(); vi.unstubAllGlobals();
  });
  it('clears even on a malformed 401, and bounds reset/refetch cycles until a new session', async () => {
    server.use(http.get(url + '/malformed', () => new HttpResponse('<html>private failure</html>', { status: 401 })));
    const { store, runtime } = makeApp();
    await store.dispatch(testApi.endpoints.fixtureRead.initiate('/malformed'));
    expect(store.getState().presentation.epoch).toBe(1);
    const next = await store.dispatch(testApi.endpoints.fixtureRead.initiate('/malformed', { forceRefetch: true }));
    expect(next.error).toMatchObject({ status: 401 });
    expect(JSON.stringify(next.error)).not.toContain('private failure');
    expect(store.getState().presentation.epoch).toBe(1);
    store.dispatch(sessionEstablished());
    expect(runtime.unauthorizedNotified).toBe(false);
    expect(store.getState().presentation.sessionWasCleared).toBe(false);
    await store.dispatch(testApi.endpoints.fixtureRead.initiate('/malformed'));
    expect(store.getState().presentation.epoch).toBe(3);
  });
  it('does not echo another tab’s session change during passive bootstrap', () => {
    const post = vi.fn();
    const channel = { onmessage: null as ((event: { data: unknown }) => void) | null, postMessage: post, close: vi.fn() };
    vi.stubGlobal('BroadcastChannel', vi.fn(function () { return channel; }));
    const app = makeApp(); const disconnect = app.connectBrowser();
    app.store.dispatch(sessionEstablished());
    expect(post).not.toHaveBeenCalled();
    app.store.dispatch(sessionEstablished(true));
    expect(post).toHaveBeenCalledExactlyOnceWith('session-cleared');
    channel.onmessage!({ data: 'session-cleared' });
    app.store.dispatch(sessionEstablished());
    expect(post).toHaveBeenCalledTimes(1);
    expect(app.store.getState().presentation.sessionWasCleared).toBe(false);
    disconnect(); vi.unstubAllGlobals();
  });
});
