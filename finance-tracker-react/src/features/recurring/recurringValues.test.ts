import { expect, it } from 'vitest';
import { recurringFields, occurrenceRange } from './recurringValues';
function form(values: Record<string, string> = {}) { const data = new FormData(); Object.entries({ name: 'Rent', type: 'EXPENSE', accountId: 'a', categoryId: 'c', amount: '999999999.99', title: 'Rent', frequency: 'MONTHLY', interval: '1', startDate: '2024-02-29', timezone: 'Asia/Kolkata', ...values }).forEach(([k, v]) => data.set(k, v)); return data; }
it('preserves exact amounts, explicit clearing and the chosen monthly day', () => {
  expect(recurringFields(form({ dayOfMonth: '31', endDate: '2025-03-31', notes: 'Note' }))).toMatchObject({ interval: 1, dayOfMonth: 31, endDate: '2025-03-31', template: { amount: '999999999.99', notes: 'Note' } });
  expect(recurringFields(form())).toMatchObject({ endDate: null, dayOfMonth: null, template: { notes: null } });
  expect(recurringFields(form({ frequency: 'YEARLY', dayOfMonth: '31' })).dayOfMonth).toBeNull();
});
it('rejects invalid calendars, intervals, timezones and money before submitting', () => {
  const cases: Record<string, string>[] = [{ interval: '1.1' }, { interval: '13' }, { dayOfMonth: '32' }, { startDate: '2025-02-29' }, { endDate: '2024-02-28' }, { timezone: 'Mars/Olympus' }, { amount: '1.001' }, { frequency: 'HOURLY' }]; for (const values of cases) expect(() => recurringFields(form(values))).toThrow();
});
it('accepts 366 inclusive dates and rejects wider or reversed ranges', () => {
  expect(occurrenceRange('2024-01-01', '2024-12-31')).toEqual({ from: '2024-01-01', to: '2024-12-31' });
  expect(() => occurrenceRange('2024-01-01', '2025-01-01')).toThrow(); expect(() => occurrenceRange('2024-02-02', '2024-02-01')).toThrow();
});
