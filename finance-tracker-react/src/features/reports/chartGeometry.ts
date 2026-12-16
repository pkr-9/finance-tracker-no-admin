import Decimal from 'decimal.js';
// Financial values stay decimal. Only the final bounded drawing coordinate becomes a number.
export function chartRatios(values: string[]): number[] {
  const amounts = values.map(v => new Decimal(v));
  const maximum = amounts.reduce((max, v) => Decimal.max(max, v.abs()), new Decimal(0));
  return amounts.map(v => maximum.isZero() ? 0 : v.div(maximum).toNumber());
}
