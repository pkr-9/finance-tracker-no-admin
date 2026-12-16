import { useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { useSelector } from 'react-redux';
import type { RootState } from '../../app/store';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { useWorkspaceWriteMutation } from './workspaceApi';

export function ActionForm({ label, path, method = 'POST', version, workspaceId, body, children, onSuccess }: {
  label: string; path: string; method?: 'POST' | 'PATCH' | 'DELETE'; version?: number; workspaceId?: string;
  body?: (data: FormData) => unknown; children?: ReactNode; onSuccess?: (data: unknown) => void;
}) {
  const actorId = useSelector((state: RootState) => state.identity.session!.user.id);
  const [save, result] = useWorkspaceWriteMutation();
  const [intent, setIntent] = useState<CommandIntent>();
  const [saved, setSaved] = useState(false);
  const error = result.error as ApiError | undefined;
  const frozen = Boolean(intent && error?.saveStatus === 'unknown');
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault(); if (result.isLoading) return;
    const form = event.currentTarget;
    const payload = body?.(new FormData(form)) ?? {};
    const command = method === 'POST' ? intent ?? createCommand(path, payload, version) : undefined;
    setIntent(command); setSaved(false);
    try {
      const response = await save({ actorId, workspaceId, path, method, body: method === 'DELETE' ? undefined : payload, version, intent: command }).unwrap();
      setIntent(undefined); setSaved(true); form.reset(); onSuccess?.(response);
    } catch (failure) { if ((failure as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  };
  return <form className="area-form" onSubmit={event => { void submit(event); }}>
    <fieldset disabled={result.isLoading || frozen}>{children}</fieldset>
    {error && <ErrorNotice error={error} />}
    {frozen && <p>The result is uncertain. Retry the saved request to check it safely; the original details and command key will be reused.</p>}
    {saved && <p role="status">Saved.</p>}
    <Button type="submit" pending={result.isLoading}>{frozen ? 'Retry saved request' : label}</Button>
  </form>;
}
