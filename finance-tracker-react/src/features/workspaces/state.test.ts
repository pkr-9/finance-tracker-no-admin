import { describe, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { createAppStore } from '../../app/store';
import { baseApi } from '../../api/baseApi';
import { identityResolved } from '../identity/state';
import { sessionCleared } from '../../api/session';
import { workspaceChanged } from './state';

const api = baseApi.injectEndpoints({ endpoints: builder => ({ scopeFixture: builder.query<unknown, string>({ query: path => ({ url: path }) }) }) });
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.5.0', environmentLabel: 'local' as const };
describe('workspace isolation', () => {
  it('discards private queries and CSRF without clearing identity or writing browser storage', async () => {
    const { store, runtime } = createAppStore(config);
    const session = { user: { id: '00000000-0000-4000-8000-000000000001', displayName: 'Adult', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() + 1800000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
    store.dispatch(identityResolved(session));
    server.use(http.get(config.apiBaseUrl + '/scope-fixture', () => HttpResponse.json({ privateMemo: 'area-one-private' })));
    await store.dispatch(api.endpoints.scopeFixture.initiate('/scope-fixture'));
    expect(JSON.stringify(store.getState())).toContain('area-one-private');
    store.dispatch(workspaceChanged('00000000-0000-4000-8000-000000000002'));
    expect(JSON.stringify(store.getState())).not.toContain('area-one-private');
    expect(store.getState().identity.session).toEqual(session); expect(runtime.unauthorizedNotified).toBe(false);
    expect(store.getState().presentation.epoch).toBe(1); expect(runtime.generation).toBe(1);
    expect(localStorage.length).toBe(0); expect(sessionStorage.length).toBe(0);
    store.dispatch(sessionCleared({ reason: 'logout' })); expect(store.getState().workspaceScope.id).toBeNull();
  });
  it('aborts a previous area request so a late response cannot restore private data', async () => {
    const { store } = createAppStore(config); let release!: () => void;
    const gate = new Promise<void>(resolve => { release = resolve; });
    let started!: () => void; const ready = new Promise<void>(resolve => { started = resolve; });
    server.use(http.get(config.apiBaseUrl + '/slow-scope', async () => { started(); await gate; return HttpResponse.json({ privateMemo: 'late-private-data' }); }));
    const pending = store.dispatch(api.endpoints.scopeFixture.initiate('/slow-scope')); await ready;
    store.dispatch(workspaceChanged('00000000-0000-4000-8000-000000000002')); release(); await pending;
    expect(JSON.stringify(store.getState())).not.toContain('late-private-data'); store.dispatch(baseApi.util.resetApiState());
  });
});
