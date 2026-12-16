import { dateOnly } from '../../shared/dates';
import { moneyInput } from '../../shared/money';
export function recurringFields(data: FormData, shared = false) {
  const text = (key: string) => String(data.get(key) ?? '').trim();
  const integer = (key: string, max: number) => { const value = text(key); if (!/^[1-9]\d?$/.test(value) || Number(value) > max) throw new Error('Invalid interval'); return Number(value); };
  const startDate = dateOnly(text('startDate')); const endDate = text('endDate') ? dateOnly(text('endDate')) : null;
  if (endDate && endDate < startDate) throw new Error('Invalid range');
  const timezone = text('timezone'); new Intl.DateTimeFormat('en', { timeZone: timezone });
  const frequency = text('frequency'); if (!['DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY'].includes(frequency)) throw new Error('Invalid frequency');
  return { name: text('name'), templateKind: 'BASIC', template: { type: shared ? 'EXPENSE' : text('type'), accountId: text('accountId'), categoryId: text('categoryId'), amount: moneyInput(text('amount')), title: text('title'), notes: text('notes') || null },
    frequency, interval: integer('interval', 12), startDate, endDate, dayOfMonth: frequency === 'MONTHLY' && text('dayOfMonth') ? integer('dayOfMonth', 31) : null, timezone };
}
export function occurrenceRange(from: string, to: string) {
  dateOnly(from); dateOnly(to);
  if (from > to || (Date.parse(to) - Date.parse(from)) / 86400000 > 365) throw new Error('Choose up to 366 days');
  return { from, to };
}
