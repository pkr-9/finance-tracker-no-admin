import { describe, expect, it } from 'vitest';
import { transactionFilters, reportFilters, drillLink } from './filters';
import { chartRatios } from './chartGeometry';
import type { Metric } from './reportApi';
describe('report navigation and chart precision', () => {
  it('preserves scoped drill filters and discards unexpected URL fields', () => {
    expect(transactionFilters(new URLSearchParams('from=2024-02-01&reportMeasure=CONSUMPTION&categoryId=cat&actorId=other&cursor=next'))).toEqual({ from: '2024-02-01', reportMeasure: 'CONSUMPTION', categoryId: 'cat', cursor: 'next' });
    expect(reportFilters(new URLSearchParams('bucket=DAY&accountId=a'))).toEqual({ bucket: 'DAY', accountId: 'a', from: undefined, to: undefined });
    expect(reportFilters(new URLSearchParams('bucket=invalid')).bucket).toBe('MONTH');
  });
  it('builds links from server scope without leaking omitted filters', () => {
    const metric = { available: true, amount: '-0.10', definition: '', drillDown: { workspaceId: 'w', from: '2024-02-01', to: '2024-02-29', reportMeasure: 'CONSUMPTION' } } as Metric;
    expect(drillLink(metric)).toBe('/w/w/transactions?from=2024-02-01&to=2024-02-29&reportMeasure=CONSUMPTION');
    expect(drillLink({ ...metric, available: false })).toBeUndefined();
  });
  it('scales signed amounts without losing financial precision or dividing by zero', () => {
    expect(chartRatios(['0.00', '0.00'])).toEqual([0, 0]);
    expect(chartRatios(['0.10', '-0.20', '0.30'])).toEqual([1 / 3, -2 / 3, 1]);
    expect(chartRatios(['99999999999999999.99', '-99999999999999999.99'])).toEqual([1, -1]);
  });
});
