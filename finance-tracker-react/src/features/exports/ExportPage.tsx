import { useEffect, useState } from 'react';
import { useSelector } from 'react-redux';
import { Link, useParams } from 'react-router-dom';
import type { RootState } from '../../app/store';
import { ProtectedPage } from '../identity/ProtectedPage';
import { isUuid } from '../../api/errors';
import type { ApiError } from '../../api/errors';
import { PageHeading } from '../../shared/ui/PageHeading';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { useExportStatusQuery, useDownloadExportMutation } from './exportApi';
import { ExportGuide } from './ExportGuide';

export function Component() { const { id = '' } = useParams(); return <ProtectedPage verified>{isUuid(id) ? <Export key={id} id={id} /> : <div className="page"><PageHeading>Export unavailable</PageHeading></div>}</ProtectedPage>; }
function Export({ id }: { id: string }) {
  const actorId = useSelector((state: RootState) => state.identity.session!.user.id); const status = useExportStatusQuery({ actorId, id });
  const [download, result] = useDownloadExportMutation(); const [expired, setExpired] = useState(false);
  const downloadError = result.error as ApiError | undefined;
  const job = status.currentData; const error = (status.error as ApiError | undefined) ?? ([401, 403, 404, 410].includes(downloadError?.status ?? 0) ? downloadError : undefined); const blocked = [401, 403, 404, 410].includes(error?.status ?? 0);
  const running = !!job && ['QUEUED', 'RUNNING'].includes(job.status) && !blocked && !expired; const refetch = status.refetch;
  useEffect(() => {
    if (!running) return; let stopped = false; let timer: ReturnType<typeof setTimeout>;
    const schedule = () => { if (!stopped && !document.hidden) timer = setTimeout(() => { void poll(); }, Math.max(3000, (error?.retryAt ?? 0) - Date.now())); };
    const poll = async () => { if (stopped || document.hidden) return; await refetch(); schedule(); };
    const visible = () => { clearTimeout(timer); if (!document.hidden) void poll(); }; schedule(); document.addEventListener('visibilitychange', visible);
    return () => { stopped = true; clearTimeout(timer); document.removeEventListener('visibilitychange', visible); };
  }, [running, refetch, error?.retryAt]);
  useEffect(() => {
    if (!job || blocked || expired || job.status === 'EXPIRED') return; const timer = setTimeout(() => { setExpired(true); void refetch(); }, Math.max(0, Date.parse(job.expiresAt) - Date.now()));
    return () => clearTimeout(timer);
  }, [job, blocked, expired, refetch]);
  if (error) return <div className="page narrow"><PageHeading>Export unavailable</PageHeading><ErrorNotice error={error} retry={blocked ? undefined : () => { void refetch(); }} /><Link to="/settings/data">Request a fresh export</Link></div>;
  if (!job) return <p className="page" role="status">Loading export…</p>;
  const ready = job.status === 'READY' && !expired; const ended = expired || job.status === 'EXPIRED';
  return <div className="page narrow"><PageHeading>{job.kind === 'ACCOUNT' ? 'Your account archive' : 'Your CSV export'}</PageHeading>
    <p role="status">{ended ? 'This export has expired.' : ready ? 'Your file is ready.' : job.status === 'FAILED' ? 'The export could not be completed.' : 'Preparing your file. You can leave and return to this page.'}</p>
    <p>Your financial records are unchanged. Only you can download this file.</p><ul>{job.scopes.map(scope => <li key={scope.workspaceId}>{scope.name} — {scope.kind.toLowerCase()}</li>)}</ul>
    {job.snapshotAt && <p>Data snapshot: {new Date(job.snapshotAt).toLocaleString()}.</p>}<p>Download expires: {new Date(job.expiresAt).toLocaleString()}.</p>
    {job.errorCode && <p className="notice">{job.errorCode === 'EXPORT_TOO_LARGE' ? 'This file exceeded the generation limit. Try a smaller period; a full archive may require support.' : 'Request a fresh export after checking your area access. If it fails again, keep this page address for support.'}</p>}
    {ready && <Button pending={result.isLoading} onClick={() => { void download({ actorId, id }); }}>Download {job.kind === 'ACCOUNT' ? 'ZIP archive' : 'CSV'}</Button>}
    {result.error && <ErrorNotice error={result.error as ApiError} />}{result.isSuccess && <p role="status">The download has started. Store your copy privately.</p>}
    <p><Link to="/settings/data">Request a fresh export</Link></p><ExportGuide /></div>;
}
