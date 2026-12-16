import { baseApi } from '../../api/baseApi';
import { actorTag, workspaceTag } from '../../api/tags';
import { commandRequest } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { components } from '../../api/generated/schema';

export type Account = Required<components['schemas']['FinancialAccount']>;
export type Category = Required<components['schemas']['Category']>;
export type Scope = { actorId: string; workspaceId: string };
export const ledgerApi = baseApi.injectEndpoints({ endpoints: builder => ({
  accounts: builder.query<Account[], Scope & { includeArchived: boolean }>({ query: arg => ({ url: `/workspaces/${arg.workspaceId}/accounts`, params: { includeArchived: arg.includeArchived }, userInitiated: true }), providesTags: (_d, _e, arg) => [workspaceTag(arg.actorId, arg.workspaceId, 'Accounts')] }),
  financialAccount: builder.query<Account, Scope & { id: string }>({ query: arg => ({ url: `/workspaces/${arg.workspaceId}/accounts/${arg.id}`, userInitiated: true }), providesTags: (_d, _e, arg) => [workspaceTag(arg.actorId, arg.workspaceId, 'Accounts')] }),
  categories: builder.query<Category[], Scope & { includeArchived: boolean }>({ query: arg => ({ url: `/workspaces/${arg.workspaceId}/categories`, params: { includeArchived: arg.includeArchived }, userInitiated: true }), providesTags: (_d, _e, arg) => [workspaceTag(arg.actorId, arg.workspaceId, 'Categories')] }),
  ledgerWrite: builder.mutation<unknown, Scope & { path: string; body: unknown; version?: number; method?: 'PUT' | 'DELETE'; intent?: CommandIntent; affectedWorkspaces?: string[] }>({
    query: arg => arg.intent ? commandRequest(arg.intent) : { url: arg.path, method: arg.method ?? 'PATCH', body: arg.body,
        headers: arg.method === 'PUT' && arg.version === undefined ? {'If-None-Match':'*'} : undefined,
        write: arg.method === 'PUT' && arg.version === undefined ? {kind:'unkeyed'} : { kind: 'versioned', etag: `"${arg.version}"` } },
    invalidatesTags: (_d, error, arg) => error ? [] : [actorTag(arg.actorId, 'Reports'), ...[arg.workspaceId, ...(arg.affectedWorkspaces ?? [])].flatMap(w => [workspaceTag(arg.actorId, w, 'Accounts'), workspaceTag(arg.actorId, w, 'Categories'), workspaceTag(arg.actorId, w, 'Transactions'), workspaceTag(arg.actorId, w, 'Reports'), workspaceTag(arg.actorId, w, 'Budgets'), workspaceTag(arg.actorId, w, 'Rules'), workspaceTag(arg.actorId, w, 'Household'), workspaceTag(arg.actorId, w, 'Invoices'), workspaceTag(arg.actorId, w, 'Imports')])],
  }),
}) });
export const { useAccountsQuery, useFinancialAccountQuery, useCategoriesQuery, useLedgerWriteMutation } = ledgerApi;
