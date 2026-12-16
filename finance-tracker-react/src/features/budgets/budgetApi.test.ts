import { afterEach, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { baseApi } from '../../api/baseApi';
import { createAppStore } from '../../app/store';
import { budgetApi } from './budgetApi';
import { ledgerApi } from '../accounts/ledgerApi';
import { workspaceChanged } from '../workspaces/state';
import { createCommand } from '../../api/commands';
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.14.0', environmentLabel: 'local' as const };
const actorId = 'actor', workspaceId = 'first', month = '2024-02';
const apps: ReturnType<typeof createAppStore>[] = [];
afterEach(() => apps.splice(0).forEach(app => app.store.dispatch(baseApi.util.resetApiState())));
it('refreshes budgets after ledger/category changes only in affected areas, and isolates months and actors', async () => {
  const counts: Record<string, number> = {}; const writes: { method: string; etag: string | null; key: string | null }[] = [];
  server.use(http.get(config.apiBaseUrl + '/auth/csrf', () => HttpResponse.json({ token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' })),
    http.get(config.apiBaseUrl + '/workspaces/:id/budgets', ({ params, request }) => { const key = `${params.id}:${new URL(request.url).searchParams.get('month')}`; counts[key] = (counts[key] ?? 0) + 1; return HttpResponse.json([]); }),
    http.patch(config.apiBaseUrl + '/workspaces/:id/categories/:category', () => HttpResponse.json({})),
    http.all(config.apiBaseUrl + '/workspaces/:id/budgets/:budget', ({ request }) => { writes.push({ method: request.method, etag: request.headers.get('If-Match'), key: request.headers.get('Idempotency-Key') }); return new HttpResponse(null, { status: 204 }); }),
    http.post(config.apiBaseUrl + '/workspaces/:id/budgets', ({ request }) => { writes.push({ method: request.method, etag: request.headers.get('If-Match'), key: request.headers.get('Idempotency-Key') }); return HttpResponse.json({}); }));
  const app = createAppStore(config); apps.push(app); const { store } = app;
  for (const [workspaceId, month] of [['first', '2024-02'], ['first', '2024-03'], ['second', '2024-02']]) await store.dispatch(budgetApi.endpoints.budgets.initiate({ actorId, workspaceId, month }));
  await store.dispatch(ledgerApi.endpoints.ledgerWrite.initiate({ actorId, workspaceId, path: '/workspaces/first/categories/c', body: { name: 'Food' }, version: 1 }));
  await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(counts).toEqual({ 'first:2024-02': 2, 'first:2024-03': 2, 'second:2024-02': 1 });
  const intent = createCommand('/workspaces/first/budgets', { categoryId: 'c', month, limit: '10.00' });
  await store.dispatch(budgetApi.endpoints.budgetWrite.initiate({ actorId, workspaceId, method: 'POST', intent }));
  await store.dispatch(budgetApi.endpoints.budgetWrite.initiate({ actorId, workspaceId, method: 'PATCH', id: 'b', version: 3, body: { limit: '11.00' } }));
  await store.dispatch(budgetApi.endpoints.budgetWrite.initiate({ actorId, workspaceId, method: 'DELETE', id: 'b', version: 4 }));
  await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(writes.map(w => [w.method, w.etag])).toEqual([['POST', null], ['PATCH', '"3"'], ['DELETE', '"4"']]); expect(writes[0].key).toBeTruthy();
  await store.dispatch(budgetApi.endpoints.budgets.initiate({ actorId: 'different', workspaceId, month }));
  expect(Object.keys(store.getState().financeApi.queries)).toHaveLength(4);
  store.dispatch(workspaceChanged('second')); expect(Object.keys(store.getState().financeApi.queries)).toHaveLength(0);
});
