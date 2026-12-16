import { expect, it } from 'vitest';
import { sharedFields } from './householdValues';
const a = '00000000-0000-4000-8000-000000000001', b = '00000000-0000-4000-8000-000000000002';
function form(method = 'EQUAL') {
  const d = new FormData();
  Object.entries({ date: '2024-02-29', amount: '100.01', title: 'Groceries', categoryId: a, splitMethod: method, payerSource: `person:${a}`, payerAmount: '100.01' }).forEach(([k, v]) => d.set(k, v));
  d.append('beneficiary', a); d.append('beneficiary', b); return d;
}
it('preserves exact money and defers equal rounding to the authoritative preview', () => {
  const d = form(); d.set('notes', ' A shared note '); d.set('reason', 'Correction');
  expect(sharedFields(d)).toMatchObject({ amount: '100.01', date: '2024-02-29', notes: 'A shared note', reason: 'Correction', split: { method: 'EQUAL', shares: [{ participantId: a }, { participantId: b }] } });
  expect(sharedFields(form(), true).date).toBe('');
});
it('accepts mixed funding and exact zero shares without floating point sums', () => {
  const d = form('EXACT'); d.set('payerAmount', '0.01'); d.append('payerSource', `account:${b}`); d.append('payerAmount', '100'); d.append('shareValue', '0'); d.append('shareValue', '100.01');
  expect(sharedFields(d)).toMatchObject({ payers: [{ participantId: a, amount: '0.01' }, { sharedAccountId: b, amount: '100.00' }], split: { shares: [{ amount: '0.00' }, { amount: '100.01' }] } });
});
it('accepts percentages that total precisely 100', () => {
  const d = form('PERCENTAGE'); d.append('shareValue', '33.33'); d.append('shareValue', '66.67');
  expect(sharedFields(d).split.shares.map(s => s.percent)).toEqual(['33.33', '66.67']);
});
it('rejects duplicate, absent, invalid and unbalanced payers or beneficiaries', () => {
  for (const change of [(d: FormData) => d.append('payerSource', `person:${a}`), (d: FormData) => d.set('payerAmount', '100'), (d: FormData) => d.set('payerSource', 'person:invalid'), (d: FormData) => d.set('payerSource', `dependent:${a}`), (d: FormData) => d.delete('payerSource'), (d: FormData) => d.append('beneficiary', a), (d: FormData) => d.delete('beneficiary'), (d: FormData) => d.set('beneficiary', 'invalid')]) {
    const d = form(); change(d); expect(() => sharedFields(d)).toThrow();
  }
});
it('rejects invalid or unbalanced split values and invalid dates', () => {
  for (const [method, first, second] of [['PERCENTAGE', '0', '100'], ['PERCENTAGE', '100.01', '1'], ['PERCENTAGE', '33.333', '66.667'], ['PERCENTAGE', '30', '60'], ['EXACT', '100', '0'], ['EXACT', '-1', '101.01'], ['UNKNOWN', '', '']]) {
    const d = form(method); d.append('shareValue', first); d.append('shareValue', second); expect(() => sharedFields(d)).toThrow();
  }
  const d = form(); d.set('date', '2025-02-29'); expect(() => sharedFields(d)).toThrow();
});
