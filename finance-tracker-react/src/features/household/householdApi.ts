import { baseApi } from '../../api/baseApi';
import { actorTag, workspaceTag } from '../../api/tags';
import { commandRequest, etag } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { Scope } from '../accounts/ledgerApi';
import type { components } from '../../api/generated/schema';
export type Complete<T> = T extends (infer U)[] ? Complete<U>[] : T extends object ? { [K in keyof T]-?: Complete<T[K]> } : T;
export type Allocation = Complete<components['schemas']['Allocation']>;
export type SplitPreview = Complete<components['schemas']['Preview']>;
export type SharedInput = components['schemas']['SharedExpenseInput'];
export type SharedTemplate = Complete<components['schemas']['HouseholdTemplate']>;
export type FundingLink = Complete<components['schemas']['FundingLink']>;
export const householdApi = baseApi.injectEndpoints({ endpoints: builder => ({
  householdBalances: builder.query<Complete<components['schemas']['Balances']>, Scope>({ query: a => ({ url: `/workspaces/${a.workspaceId}/household/balances`, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Household'), workspaceTag(a.actorId, a.workspaceId, 'Members')] }),
  myFunding: builder.query<Complete<components['schemas']['MyFunding']>, Scope & { id: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/household/events/${a.id}/my-funding`, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Household')] }),
  splitPreview: builder.mutation<SplitPreview, Scope & { body: SharedInput; eventId?: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/household/split-preview`, params: { eventId: a.eventId }, method: 'POST', body: a.body, write: { kind: 'unkeyed' } }) }),
  householdWrite: builder.mutation<unknown, Scope & { path: string; method?: 'POST' | 'PATCH' | 'DELETE'; body?: unknown; version?: number; intent?: CommandIntent; affectedWorkspaces?: string[] }>({
    query: a => a.intent ? commandRequest(a.intent) : { url: a.path, method: a.method ?? 'PATCH', body: a.body, write: { kind: 'versioned', etag: etag(a.version!) } },
    invalidatesTags: (_d, error, a) => error ? [] : [actorTag(a.actorId, 'Reports'), ...(/\/(removal|departure)$/.test(a.path) ? [actorTag(a.actorId, 'Workspaces'), workspaceTag(a.actorId, a.workspaceId, 'Members')] : []), ...[a.workspaceId, ...(a.affectedWorkspaces ?? [])].flatMap(w => (['Household', 'Transactions', 'Accounts', 'Reports', 'Budgets', 'Rules', 'Imports'] as const).map(r => workspaceTag(a.actorId, w, r)))],
  }),
}) });
export const { useHouseholdBalancesQuery, useMyFundingQuery, useSplitPreviewMutation, useHouseholdWriteMutation } = householdApi;
