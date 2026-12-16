import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import type { Scope } from '../accounts/ledgerApi';
import { useCreateExportMutation } from './exportApi';
import type { ExportFilters } from './exportApi';

export function ExportButton({ scope, filters }: { scope: Scope; filters: ExportFilters }) {
  const [create, result] = useCreateExportMutation(); const [intent, setIntent] = useState<CommandIntent>(); const navigate = useNavigate();
  async function request() {
    const command = intent ?? createCommand(`/workspaces/${scope.workspaceId}/exports`, { kind: 'TRANSACTIONS', filters });
    setIntent(command);
    try { const job = await create({ actorId: scope.actorId, intent: command }).unwrap(); navigate(`/exports/${job.id}`); }
    catch (error) { if ((error as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  }
  return <><Button pending={result.isLoading} onClick={() => { void request(); }}>{intent && result.error ? 'Retry original export request' : 'Export these records'}</Button>
    {result.error && <ErrorNotice error={result.error as ApiError} />}</>;
}
