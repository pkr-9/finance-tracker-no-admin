import Decimal from 'decimal.js';
import { dateOnly } from '../../shared/dates';
import { moneyInput } from '../../shared/money';
export function budgetMonth(value: string): string {
  if (!/^\d{4}-\d{2}$/.test(value)) throw new Error('Choose a month using YYYY-MM.');
  dateOnly(value + '-01'); return value;
}
export function monthRange(value: string) {
  const month = budgetMonth(value); const [y, m] = month.split('-').map(Number); const leap = y % 4 === 0 && (y % 100 !== 0 || y % 400 === 0);
  const last = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31][m - 1];
  return { from: month + '-01', to: month + '-' + last };
}
export function budgetFields(data: FormData) {
  const percent = String(data.get('alertThresholdPercent'));
  if (!/^[1-9]\d{0,2}$/.test(percent) || Number(percent) > 100) throw new Error('Use a whole alert percentage from 1 to 100.');
  return { limit: moneyInput(String(data.get('limit')), { allowZero: true }), alertThresholdPercent: Number(percent) };
}
// Only the bounded progress-bar geometry becomes a number; financial values remain decimal strings.
export function progressBar(percent: string): number { return Decimal.min(100, Decimal.max(0, new Decimal(percent))).toNumber(); }
