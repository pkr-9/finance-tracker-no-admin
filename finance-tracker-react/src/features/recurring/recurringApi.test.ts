import { afterEach, expect, it } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { baseApi } from '../../api/baseApi';
import { createAppStore } from '../../app/store';
import { recurringApi } from './recurringApi';
import { ledgerApi } from '../accounts/ledgerApi';
import { reportApi } from '../reports/reportApi';
import { workspaceChanged } from '../workspaces/state';
import { createCommand } from '../../api/commands';
const config = { apiBaseUrl: 'http://localhost:8080/api/v1', frontendVersion: '0.14.0', environmentLabel: 'local' as const };
const apps: ReturnType<typeof createAppStore>[] = [];
afterEach(() => apps.splice(0).forEach(a => a.store.dispatch(baseApi.util.resetApiState())));
it('scopes plan caches and refreshes expected totals and ledger views after keyed outcomes', async () => {
  const reads: Record<string, number> = {}; const writes: { key: string | null; etag: string | null; body: string }[] = [];
  server.use(http.get(config.apiBaseUrl + '/auth/csrf', () => HttpResponse.json({ token: 'c'.repeat(32), headerName: 'X-CSRF-TOKEN' })),
    http.get(config.apiBaseUrl + '/workspaces/:w/:resource', ({ params }) => { const k = `${params.w}:${params.resource}`; reads[k] = (reads[k] ?? 0) + 1; return HttpResponse.json({ items: [] }); }),
    http.get(config.apiBaseUrl + '/workspaces/:w/reports/summary', () => { reads.report = (reads.report ?? 0) + 1; return HttpResponse.json({}); }),
    http.post(config.apiBaseUrl + '/workspaces/:w/occurrences/:id/posting', async ({ request }) => { writes.push({ key: request.headers.get('Idempotency-Key'), etag: request.headers.get('If-Match'), body: await request.text() }); return HttpResponse.json({}); }));
  const app = createAppStore(config); apps.push(app); const { store } = app; const scope = { actorId: 'actor', workspaceId: 'one' };
  await store.dispatch(recurringApi.endpoints.recurringRules.initiate(scope)); await store.dispatch(recurringApi.endpoints.recurringRules.initiate({ ...scope, workspaceId: 'two' }));
  await store.dispatch(recurringApi.endpoints.occurrences.initiate({ ...scope, filters: { from: '2024-02-01', to: '2024-02-29' } }));
  await store.dispatch(ledgerApi.endpoints.accounts.initiate({ ...scope, includeArchived: false })); await store.dispatch(reportApi.endpoints.reportSummary.initiate({ ...scope, filters: {} }));
  const intent = createCommand('/workspaces/one/occurrences/o/posting', { existingEventId: 'payment' }, 3);
  await store.dispatch(recurringApi.endpoints.recurringWrite.initiate({ ...scope, path: intent.path, intent })); await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(writes).toEqual([{ key: intent.key, etag: '"3"', body: intent.body }]); expect(reads).toMatchObject({ 'one:recurring-rules': 2, 'two:recurring-rules': 1, 'one:occurrences': 2, 'one:accounts': 2, report: 2 });
  store.dispatch(workspaceChanged('two')); expect(Object.keys(store.getState().financeApi.queries)).toHaveLength(0);
});
