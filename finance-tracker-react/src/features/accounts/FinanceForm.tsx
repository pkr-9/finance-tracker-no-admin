import { useEffect, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import { useLedgerWriteMutation } from './ledgerApi';
import type { Scope } from './ledgerApi';

export function FinanceForm({ scope, path, label, version, patch = false, method, body, children, onSuccess, affectedWorkspaces = [], onPendingChange, onReload, explainValidation }: {
  scope: Scope; path: string; label: string; version?: number; patch?: boolean; method?: 'PUT' | 'DELETE';
  body: (data: FormData) => unknown; children: ReactNode; onSuccess?: (result: unknown) => void;
  affectedWorkspaces?: string[];
  onReload?: () => void;
  explainValidation?: boolean;
  onPendingChange?: (pending: boolean) => void;
}) {
  const [save, result] = useLedgerWriteMutation(); const [intent, setIntent] = useState<CommandIntent>();
  const [localError, setLocalError] = useState(''); const [saved, setSaved] = useState(false);
  const error = result.error as ApiError | undefined; const frozen = Boolean(intent && error?.saveStatus === 'unknown');
  useEffect(() => { onPendingChange?.(result.isLoading || frozen); return () => onPendingChange?.(false); }, [result.isLoading, frozen, onPendingChange]);
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault(); if (result.isLoading) return;
    const form = event.currentTarget; let payload: unknown;
    setLocalError(''); setSaved(false);
    try { payload = frozen ? undefined : body(new FormData(form)); } catch (problem) { setLocalError(explainValidation && problem instanceof Error ? problem.message : 'Check the amount and date. Use up to two decimal places and a valid calendar date.'); return; }
    const command = patch || method ? undefined : intent ?? createCommand(path, payload, version); setIntent(command);
    try {
      const response = await save({ ...scope, path, body: payload, version, method, intent: command, affectedWorkspaces }).unwrap();
      setIntent(undefined); setSaved(true); form.reset(); onSuccess?.(response);
    } catch (failure) { if ((failure as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  };
  return <form className="area-form" onSubmit={event => { void submit(event); }}>
    <fieldset disabled={result.isLoading || frozen}>{children}</fieldset>
    {localError && <p role="alert">{localError}</p>}{error && <ErrorNotice error={error} />}
    {frozen && <p>Retry to check the result safely. The original details and command key will be reused.</p>}
    {saved && <p role="status">Saved.</p>}{error?.status === 412 && onReload && <Button type="button" onClick={onReload}>Discard draft and reload</Button>}<Button type="submit" disabled={Boolean(onReload && error?.status === 412)} pending={result.isLoading}>{frozen ? 'Retry saved request' : label}</Button>
  </form>;
}
