import { baseApi } from '../../api/baseApi';
import { actorTag, workspaceTag } from '../../api/tags';
import { commandRequest, etag } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { Scope } from '../accounts/ledgerApi';
import type { components } from '../../api/generated/schema';
type Complete<T> = T extends (infer U)[] ? Complete<U>[] : T extends object ? { [K in keyof T]-?: Complete<T[K]> } : T;
type Template = { templateKind: 'BASIC'; template: Complete<components['schemas']['BasicTemplate']> } | { templateKind: 'HOUSEHOLD'; template: Complete<components['schemas']['HouseholdTemplate']> };
export type Rule = Omit<Complete<components['schemas']['RecurringRule']>, 'templateKind' | 'template'> & Template;
export type Occurrence = Omit<Complete<components['schemas']['RecurringOccurrence']>, 'templateKind' | 'template'> & Template;
export const recurringApi = baseApi.injectEndpoints({ endpoints: builder => ({
  recurringRules: builder.query<{ items: Rule[]; nextCursor: string | null }, Scope & { cursor?: string; state?: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/recurring-rules`, params: { cursor: a.cursor, state: a.state, limit: 20 }, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Rules')] }),
  recurringRule: builder.query<Rule, Scope & { id: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/recurring-rules/${a.id}`, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Rules')] }),
  occurrences: builder.query<Omit<Complete<components['schemas']['OccurrencePage']>, 'items'> & { items: Occurrence[] }, Scope & { filters: Record<string, string> }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/occurrences`, params: { ...a.filters, limit: 20 }, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Rules')] }),
  recurringWrite: builder.mutation<unknown, Scope & { path: string; body?: unknown; version?: number; intent?: CommandIntent }>({
    query: a => a.intent ? commandRequest(a.intent) : { url: a.path, method: 'PATCH', body: a.body, write: { kind: 'versioned', etag: etag(a.version!) } },
    invalidatesTags: (_d, error, a) => error ? [] : [actorTag(a.actorId, 'Reports'), ...(['Household', 'Rules', 'Reports', 'Accounts', 'Transactions', 'Budgets'] as const).map(r => workspaceTag(a.actorId, a.workspaceId, r))],
  }),
}) });
export const { useRecurringRulesQuery, useRecurringRuleQuery, useOccurrencesQuery, useRecurringWriteMutation } = recurringApi;
