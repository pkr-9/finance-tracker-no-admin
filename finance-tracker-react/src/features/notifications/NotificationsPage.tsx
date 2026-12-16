import { useState } from 'react';
import { useSelector } from 'react-redux';
import { Link } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { ProtectedPage } from '../identity/ProtectedPage';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { ApiError } from '../../api/errors';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import { useNoticesQuery, useReadNoticeMutation } from './notificationApi';
import type { Notice } from './notificationApi';

export function Component() { return <ProtectedPage verified><Notifications /></ProtectedPage>; }
function ReadButton({ notice, actorId }: { notice: Notice; actorId: string }) {
  const [read, result] = useReadNoticeMutation(); const [intent, setIntent] = useState<CommandIntent>();
  const error = result.error as ApiError | undefined;
  async function mark() {
    const request = intent ?? createCommand(`/notifications/${notice.id}/read`, {}); setIntent(request);
    try { await read({ actorId, intent: request }).unwrap(); setIntent(undefined); }
    catch (failure) { if ((failure as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  }
  return <>{error && <ErrorNotice error={error} />}<Button pending={result.isLoading} onClick={() => void mark()}>{intent && error?.saveStatus === 'unknown' ? 'Retry marking as read' : 'Mark as read'}</Button></>;
}
function Notifications() {
  const actorId = useSelector((state: RootState) => state.identity.session!.user.id);
  const [unread, setUnread] = useState(false); const [cursor, setCursor] = useState<string>();
  const query = useNoticesQuery({ actorId, unread, cursor }); const data = query.currentData;
  return <div className="page narrow"><PageHeading>Notifications</PageHeading><p>Review budget alerts, due items and updates to your shared areas. Completed or inaccessible items may disappear. Notifications never record a payment for you.</p>
    <p><Link to="/settings/notifications">Notification preferences</Link></p>
    <label className="checkbox"><input type="checkbox" checked={unread} onChange={e => { setUnread(e.target.checked); setCursor(undefined); }} /> Unread only</label>
    <Button pending={query.isFetching} onClick={() => { if (cursor) setCursor(undefined); else void query.refetch(); }}>Refresh notifications</Button>
    {query.error ? <ErrorNotice error={query.error as ApiError} /> : !data ? <p role="status">Loading notifications…</p> : <>
      {data.items.length === 0 && <p role="status">No notifications on this page.</p>}
      <ul className="notice-list">{data.items.map(n => <li key={n.id}><h2>{n.title}</h2><p><time dateTime={n.createdAt}>{new Date(n.createdAt).toLocaleString()}</time> · {n.readAt ? 'Read' : 'Unread'}</p><p><Link to={n.path}>Review update</Link></p>{!n.readAt && <ReadButton actorId={actorId} notice={n} />}</li>)}</ul>
      {cursor && <Button onClick={() => setCursor(undefined)}>Newest notifications</Button>}{data.nextCursor && <Button onClick={() => setCursor(data.nextCursor!)}>Older notifications</Button>}
    </>}<p className="fine-print">Retained for up to 90 days. Optional email is off until you enable it.</p></div>;
}
