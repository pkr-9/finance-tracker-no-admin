import Decimal from 'decimal.js';
const Exact = Decimal.clone({ precision: 40 });
const parse = (value: string) => {
  if (!/^-?(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(value)) throw new Error('Expected a decimal string with at most two fractional digits');
  return new Exact(value);
};
export function moneyInput(value: string, options: { allowZero?: boolean; signed?: boolean } = {}): string {
  const amount = parse(value.trim());
  if ((!options.signed && amount.isNegative() && !amount.isZero()) || (!options.allowZero && amount.isZero()) || amount.abs().gt('999999999.99')) throw new Error('Amount is out of range');
  return amount.isZero() ? '0.00' : amount.toFixed(2);
}
export function sumMoney(values: readonly string[]): string {
  const total = values.reduce((sum, value) => sum.plus(parse(value)), new Exact(0));
  if (total.abs().gt('99999999999999999.99')) throw new Error('Total is out of range');
  return total.toFixed(2);
}
export function formatMoney(value: string): string {
  const amount = parse(value);
  const [integer, fraction] = amount.abs().toFixed(2).split('.');
  return (amount.isNegative() && !amount.isZero() ? '−' : '') + '₹' + new Intl.NumberFormat('en-IN').format(BigInt(integer)) + '.' + fraction;
}
