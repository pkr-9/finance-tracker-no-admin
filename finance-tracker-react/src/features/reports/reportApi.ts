import { baseApi } from '../../api/baseApi';
import { actorTag, workspaceTag } from '../../api/tags';
import type { components } from '../../api/generated/schema';
import type { Scope } from '../accounts/ledgerApi';
type Complete<T> = T extends (infer U)[] ? Complete<U>[] : T extends object ? { [K in keyof T]-?: Complete<T[K]> } : T;
export type SummaryReport = Complete<components['schemas']['SummaryReport']>;
export type Metric = Complete<components['schemas']['Metric']>;
export type Supplement = Complete<components['schemas']['Supplement']>;
export type TrendReport = Complete<components['schemas']['TrendReport']>;
export type Filters = { from?: string; to?: string; accountId?: string; bucket?: 'DAY' | 'MONTH' };
type Args = Scope & { filters: Filters };
const tags = (_d: unknown, _e: unknown, a: Args) => [actorTag(a.actorId, 'Reports'), workspaceTag(a.actorId, a.workspaceId, 'Reports'), workspaceTag(a.actorId, a.workspaceId, 'Workspaces')];
export const reportApi = baseApi.injectEndpoints({ endpoints: builder => ({
  reportSummary: builder.query<SummaryReport, Args>({ query: a => ({ url: `/workspaces/${a.workspaceId}/reports/summary`, params: a.filters, userInitiated: true }), providesTags: tags }),
  reportCategories: builder.query<Complete<components['schemas']['CategoryReport']>, Args>({ query: a => ({ url: `/workspaces/${a.workspaceId}/reports/categories`, params: a.filters, userInitiated: true }), providesTags: tags }),
  reportTrends: builder.query<TrendReport, Args>({ query: a => ({ url: `/workspaces/${a.workspaceId}/reports/trends`, params: a.filters, userInitiated: true }), providesTags: tags }),
  reportOverview: builder.query<Complete<components['schemas']['OverviewReport']>, { actorId: string; filters: Filters }>({ query: a => ({ url: '/reports/overview', params: a.filters, userInitiated: true }), providesTags: (d, _e, a) => [actorTag(a.actorId, 'Reports'), actorTag(a.actorId, 'Workspaces'), ...(d?.areas ?? []).map(area => workspaceTag(a.actorId, area.scope.workspaceId, 'Reports'))] }),
}) });
export const { useReportSummaryQuery, useReportCategoriesQuery, useReportTrendsQuery, useReportOverviewQuery } = reportApi;
