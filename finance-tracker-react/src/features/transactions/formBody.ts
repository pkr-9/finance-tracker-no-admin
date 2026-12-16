import { dateOnly } from '../../shared/dates';
import { moneyInput } from '../../shared/money';
export function commonBody(d: FormData) { return { amount: moneyInput(String(d.get('amount'))), date: dateOnly(String(d.get('date'))), notes: String(d.get('notes') ?? '').trim() || null }; }
export function transactionBody(d: FormData) { return { ...commonBody(d), type: d.get('type'), accountId: d.get('accountId'), categoryId: d.get('categoryId'), title: d.get('title'), ...(d.has('reason') ? { reason: d.get('reason') } : {}) }; }
