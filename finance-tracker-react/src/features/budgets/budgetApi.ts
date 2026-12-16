import { baseApi } from '../../api/baseApi';
import { workspaceTag } from '../../api/tags';
import { commandRequest, etag } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { Scope } from '../accounts/ledgerApi';
import type { components } from '../../api/generated/schema';
export type Budget = Required<components['schemas']['BudgetProgress']>;
export const budgetApi = baseApi.injectEndpoints({ endpoints: builder => ({
  budgets: builder.query<Budget[], Scope & { month: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/budgets`, params: { month: a.month }, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Budgets'), workspaceTag(a.actorId, a.workspaceId, 'Categories')] }),
  budgetWrite: builder.mutation<Budget | undefined, Scope & { id?: string; method: 'POST' | 'PATCH' | 'DELETE'; body?: unknown; version?: number; intent?: CommandIntent }>({
    query: a => a.intent ? commandRequest(a.intent) : { url: `/workspaces/${a.workspaceId}/budgets/${a.id}`, method: a.method, body: a.body, write: { kind: 'versioned', etag: etag(a.version!) } },
    invalidatesTags: (_d, error, a) => error ? [] : [workspaceTag(a.actorId, a.workspaceId, 'Budgets')],
  }),
}) });
export const { useBudgetsQuery, useBudgetWriteMutation } = budgetApi;
