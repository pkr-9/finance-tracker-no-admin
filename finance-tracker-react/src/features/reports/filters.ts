import type { Metric, Filters } from './reportApi';
export const transactionFilterKeys = ['participantId', 'clientId', 'from', 'to', 'accountId', 'categoryId', 'type', 'q', 'source', 'reportMeasure', 'limit', 'cursor'];
export function transactionFilters(params: URLSearchParams): Record<string, string> {
  return Object.fromEntries(transactionFilterKeys.filter(k => params.get(k)).map(k => [k, params.get(k)!]));
}
export function reportFilters(params: URLSearchParams): Filters {
  return { from: params.get('from') || undefined, to: params.get('to') || undefined, accountId: params.get('accountId') || undefined, bucket: params.get('bucket') === 'DAY' ? 'DAY' : 'MONTH' };
}
export function drillLink(metric: Metric): string | undefined {
  const d = metric.drillDown;
  if (!metric.available || !d) return undefined;
  const query = new URLSearchParams();
  for (const key of ['from', 'to', 'accountId', 'categoryId', 'reportMeasure'] as const) if (d[key]) query.set(key, d[key]);
  return `/w/${d.workspaceId}/transactions?${query}`;
}
