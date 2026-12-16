import { afterEach, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { baseApi } from '../../api/baseApi';
import { createAppStore } from '../../app/store';
import { householdApi } from './householdApi';
import { reportApi } from '../reports/reportApi';
import { createCommand } from '../../api/commands';
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.14.0', environmentLabel: 'local' as const };
const apps: ReturnType<typeof createAppStore>[] = [];
afterEach(() => apps.splice(0).forEach(a => a.store.dispatch(baseApi.util.resetApiState())));
it('refreshes own household shares across private reports without invalidating another actor', async () => {
  const reads: Record<string, number> = {};
  server.use(http.get(config.apiBaseUrl + '/auth/csrf', () => HttpResponse.json({ token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' })),
    http.get(config.apiBaseUrl + '/workspaces/:w/reports/summary', ({ params }) => { reads[String(params.w)] = (reads[String(params.w)] ?? 0) + 1; return HttpResponse.json({}); }),
    http.get(config.apiBaseUrl + '/workspaces/:w/household/balances', () => { reads.balances = (reads.balances ?? 0) + 1; return HttpResponse.json({ participants: [] }); }),
    http.post(config.apiBaseUrl + '/workspaces/house/household/expenses', () => HttpResponse.json({})));
  const app = createAppStore(config); apps.push(app); const { store } = app;
  for (const [actorId, workspaceId] of [['me', 'personal'], ['me', 'house'], ['other', 'other-private']]) await store.dispatch(reportApi.endpoints.reportSummary.initiate({ actorId, workspaceId, filters: {} }));
  await store.dispatch(householdApi.endpoints.householdBalances.initiate({ actorId: 'me', workspaceId: 'house' }));
  const intent = createCommand('/workspaces/house/household/expenses', { amount: '100.00' });
  await store.dispatch(householdApi.endpoints.householdWrite.initiate({ actorId: 'me', workspaceId: 'house', path: intent.path, intent })); await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(reads).toEqual({ personal: 2, house: 2, 'other-private': 1, balances: 2 });
});
