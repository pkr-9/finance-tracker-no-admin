import { describe, expect, it } from 'vitest';
import { formatMoney, moneyInput, sumMoney } from './money';
import { dateOnly, formatDate, workspaceToday } from './dates';
describe('exact financial presentation', () => {
  it('retains cents beyond the safe integer limit and Indian grouping', () => {
    expect(sumMoney(['9007199254740993.01', '0.09'])).toBe('9007199254740993.10');
    expect(sumMoney(['0.1', '0.2', '-0.30'])).toBe('0.00');
    expect(formatMoney('12345678.90')).toBe('₹1,23,45,678.90');
    expect(formatMoney('-0.01')).toBe('−₹0.01');
    expect(formatMoney('-0.00')).toBe('₹0.00');
  });
  it.each(['1e3', 'NaN', 'Infinity', '1.234', '01', '1,000', '1000000000', '-1', '0'])('rejects invalid positive input %s', value => expect(() => moneyInput(value)).toThrow());
  it('allows explicitly signed/zero fields and rejects aggregate overflow', () => {
    expect(moneyInput(' 12.3 ')).toBe('12.30');
    expect(moneyInput('-12', { signed: true })).toBe('-12.00');
    expect(moneyInput('-0', { allowZero: true })).toBe('0.00');
    expect(() => sumMoney(['99999999999999999.99', '0.01'])).toThrow();
  });
  it('validates calendar dates without timezone shifting', () => {
    expect(dateOnly('2024-02-29')).toBe('2024-02-29');
    expect(formatDate('2026-01-01')).toBe('1 Jan 2026');
    for (const value of ['2023-02-29', '2026-04-31', '2026-13-01', '0000-01-01', '2026-1-1', '2026-01-01T00:00:00Z']) expect(() => dateOnly(value)).toThrow();
    const instant = new Date('2026-10-31T20:00:00Z');
    expect(workspaceToday('Asia/Kolkata', instant)).toBe('2026-11-01');
    expect(workspaceToday('America/Los_Angeles', instant)).toBe('2026-10-31');
  });
});
