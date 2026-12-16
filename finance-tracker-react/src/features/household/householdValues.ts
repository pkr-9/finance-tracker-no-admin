import { moneyInput, sumMoney } from '../../shared/money';
import { dateOnly } from '../../shared/dates';
import { isUuid } from '../../api/errors';
import type { SharedInput } from './householdApi';
export function sharedFields(data: FormData, planning = false): SharedInput {
  const text = (key: string) => String(data.get(key) ?? '').trim();
  const amount = moneyInput(text('amount')); const method = text('splitMethod');
  if (!['EQUAL', 'EXACT', 'PERCENTAGE'].includes(method)) throw new Error('Choose a split');
  const payers = data.getAll('payerSource').map((source, i) => {
    const [kind, id] = String(source).split(':'); if (!isUuid(id) || !['person', 'account'].includes(kind)) throw new Error('Choose a payer');
    return { ...(kind === 'person' ? { participantId: id } : { sharedAccountId: id }), amount: moneyInput(String(data.getAll('payerAmount')[i])) };
  });
  if (!payers.length || new Set(data.getAll('payerSource')).size !== payers.length || sumMoney(payers.map(p => p.amount)) !== amount) throw new Error('Payers must equal the total');
  const shares: SharedInput['split']['shares'] = data.getAll('beneficiary').map((id, i) => {
    if (!isUuid(String(id))) throw new Error('Choose a beneficiary');
    const value = String(data.getAll('shareValue')[i] ?? '').trim();
    if (method === 'PERCENTAGE' && (!/^(?:0|[1-9]\d{0,2})(?:\.\d{1,2})?$/.test(value) || Number(value) <= 0 || Number(value) > 100)) throw new Error('Use percentages up to two decimal places');
    return { participantId: String(id), ...(method === 'EXACT' ? { amount: moneyInput(value, { allowZero: true }) } : method === 'PERCENTAGE' ? { percent: value } : {}) };
  });
  if (!shares.length || new Set(shares.map(s => s.participantId)).size !== shares.length) throw new Error('Choose distinct beneficiaries');
  if (method === 'EXACT' && sumMoney(shares.map(s => s.amount!)) !== amount || method === 'PERCENTAGE' && sumMoney(shares.map(s => s.percent!)) !== '100.00') throw new Error('Split total does not match');
  return { date: planning ? '' : dateOnly(text('date')), amount, title: text('title'), notes: text('notes') || undefined, categoryId: text('categoryId'), payers,
    split: { method: method as 'EQUAL' | 'EXACT' | 'PERCENTAGE', shares }, ...(text('reason') ? { reason: text('reason') } : {}) };
}
