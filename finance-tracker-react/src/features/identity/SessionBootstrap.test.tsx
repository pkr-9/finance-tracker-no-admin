import { render, waitFor } from '@testing-library/react';
import { Provider } from 'react-redux';
import { describe, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { createAppStore } from '../../app/store';
import { SessionBootstrap } from './SessionBootstrap';
import { identityResolved } from './state';
import { baseApi } from '../../api/baseApi';
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.5.0', environmentLabel: 'local' as const };
const expired = { user: { id: '00000000-0000-4000-8000-000000000004', displayName: 'Synthetic', emailVerified: true }, authenticatedAt: new Date().toISOString(), idleExpiresAt: new Date(Date.now() - 1000).toISOString(), absoluteExpiresAt: new Date(Date.now() + 604800000).toISOString() };
describe('session bootstrap and idle checks', () => {
  it('treats an anonymous bootstrap as normal and does not broadcast a reset', async () => {
    server.use(http.get(config.apiBaseUrl + '/auth/session', () => HttpResponse.json({ code: 'AUTHENTICATION_REQUIRED' }, { status: 401 })));
    const { store } = createAppStore(config); const view = render(<Provider store={store}><SessionBootstrap /></Provider>);
    await waitFor(() => expect(store.getState().identity.status).toBe('anonymous'));
    expect(store.getState().presentation.epoch).toBe(0); view.unmount(); store.dispatch(baseApi.util.resetApiState());
  });
  it('clears an expired identity exactly once', async () => {
    server.use(http.get(config.apiBaseUrl + '/auth/session', () => HttpResponse.json({ code: 'AUTHENTICATION_REQUIRED' }, { status: 401 })));
    const { store } = createAppStore(config); store.dispatch(identityResolved(expired));
    const view = render(<Provider store={store}><SessionBootstrap /></Provider>);
    await waitFor(() => expect(store.getState().identity.session).toBeNull());
    expect(store.getState().presentation.epoch).toBe(1); view.unmount(); store.dispatch(baseApi.util.resetApiState());
  });
  it('refreshes a server-extended deadline without resetting forms or claiming activity', async () => {
    const renewed = { ...expired, idleExpiresAt: new Date(Date.now() + 1800000).toISOString() };
    server.use(http.get(config.apiBaseUrl + '/auth/session', ({ request }) => { expect(request.headers.get('X-User-Activity')).toBeNull(); return HttpResponse.json(renewed); }));
    const { store } = createAppStore(config); store.dispatch(identityResolved(expired));
    const view = render(<Provider store={store}><SessionBootstrap /></Provider>);
    await waitFor(() => expect(store.getState().identity.session?.idleExpiresAt).toBe(renewed.idleExpiresAt));
    expect(store.getState().presentation.epoch).toBe(0); view.unmount(); store.dispatch(baseApi.util.resetApiState());
  });
});
