import { useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { FinanceArea } from '../accounts/FinanceArea';
import type { Scope } from '../accounts/ledgerApi';
import type { Workspace } from '../workspaces/workspaceApi';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { workspaceToday } from '../../shared/dates';
import { createCommand } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { ApiError } from '../../api/errors';
import { useCreateExportMutation } from './exportApi';
import { ExportGuide } from './ExportGuide';

export function Component() { return <FinanceArea>{(scope, area) => <Exports key={scope.actorId + scope.workspaceId} scope={scope} area={area} />}</FinanceArea>; }
function Exports({ scope, area }: { scope: Scope; area: Workspace }) {
  const [create, result] = useCreateExportMutation(); const [intent, setIntent] = useState<CommandIntent>(); const [validation, setValidation] = useState(''); const navigate = useNavigate();
  const error = result.error as ApiError | undefined; const frozen = !!intent && error?.saveStatus === 'unknown';
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (result.isLoading) return;
    const data = new FormData(event.currentTarget); const from = String(data.get('from')), to = String(data.get('to'));
    if (!frozen && from > to) { setValidation('The start date must be on or before the end date.'); return; } setValidation('');
    const command = intent ?? createCommand(`/workspaces/${scope.workspaceId}/exports`, { kind: data.get('kind'), filters: { from, to } }); setIntent(command);
    try { const job = await create({ actorId: scope.actorId, intent: command }).unwrap(); navigate(`/exports/${job.id}`); }
    catch (problem) { if ((problem as ApiError).saveStatus !== 'unknown') setIntent(undefined); }
  }
  const today = workspaceToday(area.timezone);
  return <><PageHeading>{`Export ${area.name}`}</PageHeading><p>Save a CSV for an inclusive date range. For a filtered set, use Export these records on the transaction page. Your financial records are unchanged.</p>
    <p>Only you can download this export. Access is checked again before download. Files expire 24 hours after the request; up to five requests per hour, with one processing at a time.</p>
    <form className="area-form" onSubmit={event => { void submit(event); }}><fieldset disabled={result.isLoading || frozen}>
      <label>CSV contents<select name="kind" defaultValue={area.kind === 'PERSONAL' ? 'TRANSACTIONS' : area.kind}><option value="TRANSACTIONS">Transaction details and report amounts</option>{area.kind === 'HOUSEHOLD' && <option value="HOUSEHOLD">Shared transactions, payer and consumer allocations</option>}{area.kind === 'FREELANCE' && <option value="FREELANCE">Business cash, withholding and current receivables</option>}</select></label>
      <TextField name="from" label="From date" type="date" min="0001-01-01" max="9999-12-31" defaultValue={today.slice(0, 8) + '01'} required />
      <TextField name="to" label="To date" type="date" min="0001-01-01" max="9999-12-31" defaultValue={today} required />
    </fieldset>{validation && <p role="alert">{validation}</p>}{error && <ErrorNotice error={error} />}{frozen && <p>The outcome is uncertain. Retry with the same saved filters and request key.</p>}
      <Button type="submit" pending={result.isLoading}>{frozen ? 'Retry original export request' : 'Prepare CSV'}</Button></form><ExportGuide /></>;
}
