import { expect, it } from 'vitest';
import { budgetFields, budgetMonth, monthRange, progressBar } from './budgetValues';

it('preserves strict calendar months and computes inclusive leap and century boundaries', () => {
  for (const month of ['0001-01', '2024-02', '9999-12']) expect(budgetMonth(month)).toBe(month);
  for (const month of ['', '0000-01', '2024-2', '2024-13', '2024-02-01']) expect(() => budgetMonth(month)).toThrow();
  for (const [month, end] of [['2024-02', '29'], ['1900-02', '28'], ['2000-02', '29'], ['2024-04', '30'], ['9999-12', '31']]) {
    expect(monthRange(month)).toEqual({ from: month + '-01', to: month + '-' + end });
  }
});
it('validates exact zero and maximum limits and whole thresholds without rounding user input', () => {
  const fields = (limit: string, threshold = '80') => { const form = new FormData(); form.set('limit', limit); form.set('alertThresholdPercent', threshold); return budgetFields(form); };
  expect(fields('0', '1')).toEqual({ limit: '0.00', alertThresholdPercent: 1 });
  expect(fields('999999999.99', '100')).toEqual({ limit: '999999999.99', alertThresholdPercent: 100 });
  for (const limit of ['-0.01', '1.001', '1e2', '1000000000', '']) expect(() => fields(limit)).toThrow();
  for (const threshold of ['0', '101', '80.5', '', '1e2', '080']) expect(() => fields('1', threshold)).toThrow();
});
it('clamps only chart geometry, preserving exact percentage text elsewhere', () => {
  expect(progressBar('-25.00')).toBe(0); expect(progressBar('80.01')).toBe(80.01);
  expect(progressBar('100000000000000000000.00')).toBe(100);
});
