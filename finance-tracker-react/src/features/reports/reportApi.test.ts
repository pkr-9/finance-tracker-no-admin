import { afterEach, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { baseApi } from '../../api/baseApi';
import { createAppStore } from '../../app/store';
import { reportApi } from './reportApi';
import { ledgerApi } from '../accounts/ledgerApi';
import { workspaceApi } from '../workspaces/workspaceApi';
import { createCommand } from '../../api/commands';
import { workspaceChanged } from '../workspaces/state';
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.14.0', environmentLabel: 'local' as const };
const actorId = '00000000-0000-4000-8000-000000000001', first = '00000000-0000-4000-8000-000000000002', second = '00000000-0000-4000-8000-000000000003';
const apps: ReturnType<typeof createAppStore>[] = [];
afterEach(() => apps.splice(0).forEach(app => app.store.dispatch(baseApi.util.resetApiState())));
it('owned transfer invalidates both area reports and the overview; area edits invalidate metadata', async () => {
  const counts: Record<string, number> = {};
  server.use(http.get(config.apiBaseUrl + '/auth/csrf', () => HttpResponse.json({ token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' })),
    http.get(config.apiBaseUrl + '/reports/overview', () => { counts.overview = (counts.overview ?? 0) + 1; return HttpResponse.json({ areas: [first, second].map(workspaceId => ({ scope: { workspaceId } })) }); }),
    http.get(config.apiBaseUrl + '/workspaces/:id/reports/summary', ({ params }) => { const id = String(params.id); counts[id] = (counts[id] ?? 0) + 1; return HttpResponse.json({ scope: { workspaceId: id } }); }),
    http.post(config.apiBaseUrl + '/owned-area-transfers', () => HttpResponse.json({ id: first })),
    http.patch(config.apiBaseUrl + '/workspaces/:id', () => HttpResponse.json({})));
  const app = createAppStore(config); apps.push(app); const { store } = app;
  await store.dispatch(reportApi.endpoints.reportOverview.initiate({ actorId, filters: {} }));
  for (const workspaceId of [first, second]) await store.dispatch(reportApi.endpoints.reportSummary.initiate({ actorId, workspaceId, filters: {} }));
  const intent = createCommand('/owned-area-transfers', { amount: '1.00' });
  await store.dispatch(ledgerApi.endpoints.ledgerWrite.initiate({ actorId, workspaceId: first, affectedWorkspaces: [second], path: '/owned-area-transfers', body: {}, intent }));
  await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(counts).toEqual({ overview: 2, [first]: 2, [second]: 2 });
  await store.dispatch(workspaceApi.endpoints.workspaceWrite.initiate({ actorId, workspaceId: first, path: `/workspaces/${first}`, method: 'PATCH', version: 1, body: { name: 'Renamed' } }));
  await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(counts).toEqual({ overview: 3, [first]: 3, [second]: 2 });
  store.dispatch(workspaceChanged(second)); expect(Object.keys(store.getState().financeApi.queries)).toHaveLength(0);
});
