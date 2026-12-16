import { baseApi } from '../../api/baseApi';
import { workspaceTag } from '../../api/tags';
import type { components } from '../../api/generated/schema';
import type { Scope } from '../accounts/ledgerApi';
import type { Complete } from './householdApi';

export type SettlementDetail = Complete<components['schemas']['HouseholdDetail']>;
type SettlementPage = Complete<components['schemas']['HouseholdSettlementPage']>;
type HistoryPage = Complete<components['schemas']['HouseholdHistoryPage']>;
type Statement = Complete<components['schemas']['HouseholdStatement']>;
type PageArgs = Scope & { cursor?: string };
const tags = (a: Scope) => (['Household', 'Transactions', 'Members'] as const).map(resource => workspaceTag(a.actorId, a.workspaceId, resource));
export const settlementApi = baseApi.injectEndpoints({
  endpoints: builder => ({
    settlements: builder.query<SettlementPage, PageArgs & { status?: string }>({
      query: ({ workspaceId, status, cursor }) => ({ url: `/workspaces/${workspaceId}/household/settlements`, params: { status, cursor, limit: 20 }, userInitiated: true }),
      providesTags: (_d, _e, a) => tags(a),
    }),
    settlement: builder.query<SettlementDetail, Scope & { id: string }>({
      query: a => ({ url: `/workspaces/${a.workspaceId}/household/settlements/${a.id}`, userInitiated: true }),
      providesTags: (_d, _e, a) => tags(a),
    }),
    areaHistory: builder.query<HistoryPage, PageArgs>({
      query: a => ({ url: `/workspaces/${a.workspaceId}/history`, params: { cursor: a.cursor, limit: 20 }, userInitiated: true }),
      providesTags: (_d, _e, a) => tags(a),
    }),
    departureStatement: builder.query<Statement, PageArgs>({
      query: a => ({ url: `/workspaces/${a.workspaceId}/my-departure-statement`, params: { cursor: a.cursor, limit: 100 }, userInitiated: true }),
      providesTags: (_d, _e, a) => tags(a),
    }),
  }),
});
export const { useSettlementsQuery, useSettlementQuery, useAreaHistoryQuery, useDepartureStatementQuery, useLazyDepartureStatementQuery } = settlementApi;
