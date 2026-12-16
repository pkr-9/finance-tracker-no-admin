import { useState } from 'react';
import { Link } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import { useAreaHistoryQuery } from './settlementApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';

export function Component() {
  return <FinanceArea>{(scope, area) => <History scope={scope} timezone={area.timezone} />}</FinanceArea>;
}
function History({ scope, timezone }: { scope: Scope; timezone: string }) {
  const [cursor, setCursor] = useState<string>();
  const history = useAreaHistoryQuery({ ...scope, cursor });
  const nextCursor = history.currentData?.nextCursor;
  const date = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short', timeZone: timezone });
  return <><PageHeading>Area history</PageHeading>{history.error ? <ErrorNotice error={history.error as ApiError} /> : !history.currentData ? <p role="status">Loading history…</p> : <>
    {!history.currentData.items.length && <p>No changes recorded yet.</p>}
    <ol>{history.currentData.items.map(h => {
      const label = h.description || h.action.toLowerCase().replace(/_/g, ' ');
      let to: string | undefined;
      if (h.action.startsWith('ENTRY_')) to = `/w/${scope.workspaceId}/transactions/${h.subjectId}`;
      if (/^(SETTLEMENT|REVERSAL)_/.test(h.action)) to = `/w/${scope.workspaceId}/household/settlements/${h.subjectId}`;
      return <li key={h.id}><p>{to ? <Link to={to}>{label}</Link> : label}
        {h.description && <> · {h.action.toLowerCase().replace(/_/g, ' ')}</>} · {h.actor} · <time dateTime={h.recordedAt}>{date.format(new Date(h.recordedAt))}</time></p>
        {h.reason && <p>{h.reason}</p>}</li>;
    })}</ol>
    {nextCursor && <Button onClick={() => setCursor(nextCursor)}>Older changes</Button>}
    {cursor && <Button onClick={() => setCursor(undefined)}>Latest changes</Button>}
  </>}</>;
}
