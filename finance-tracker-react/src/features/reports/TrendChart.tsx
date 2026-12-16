import type { TrendReport } from './reportApi';
import { chartRatios } from './chartGeometry';
export default function TrendChart({ report }: { report: TrendReport }) {
  const ratios = chartRatios(report.items.flatMap(t => [t.income.amount ?? '0', t.consumption.amount ?? '0']));
  const step = 600 / Math.max(report.items.length, 1);
  return <figure className="trend-chart"><figcaption>Income (blue) and spending after refunds (orange). Negative amounts extend below the centre line. Exact dates and amounts are in the table below.</figcaption><svg viewBox="0 0 620 230" aria-hidden="true" focusable="false"><line x1="10" y1="115" x2="610" y2="115" stroke="currentColor" />{ratios.map((ratio, i) => <rect key={i} x={10 + Math.floor(i / 2) * step + (i % 2) * step / 2} y={ratio >= 0 ? 115 - ratio * 100 : 115} width={Math.max(step / 2 - 0.5, 0.2)} height={Math.abs(ratio) * 100} fill={i % 2 ? '#b45309' : '#2563eb'} />)}</svg></figure>;
}
