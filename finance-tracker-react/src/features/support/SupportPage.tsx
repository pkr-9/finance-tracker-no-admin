import type { FormEvent } from 'react';
import { useSelector } from 'react-redux';
import { Link } from 'react-router-dom';
import type { RootState } from '../../app/store';
import type { ApiError } from '../../api/errors';
import { PageHeading } from '../../shared/ui/PageHeading';
import { TextField } from '../../shared/ui/TextField';
import { Button } from '../../shared/ui/Button';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { useSupportRequestMutation } from './supportApi';
import type { SupportRequest } from './supportApi';

export function Component() {
  const actorId = useSelector((state: RootState) => state.identity.session?.user.id); const [send, result] = useSupportRequestMutation(); const error = result.error as ApiError | undefined;
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (result.isLoading) return; const form = event.currentTarget; const values = new FormData(form);
    try { await send({ actorId, body: { category: String(values.get('category')) as SupportRequest['category'], message: String(values.get('message')).trim(), contactEmail: String(values.get('email')).trim() || undefined, requestId: String(values.get('requestId')).trim() || undefined } }).unwrap(); form.reset(); }
    catch { /* No automatic retry of an unkeyed support submission. */ }
  }
  return <div className="page narrow"><PageHeading>Contact support</PageHeading><p>Describe what you were trying to do and what happened. You can report a problem without signing in.</p>
    <p id="support-privacy">Do not include passwords, one-time codes, bank or card numbers, balances, transaction details or identity documents. Attachments are not accepted. A request ID from an error helps us investigate without your financial records.</p>
    {result.data ? <section role="status"><h2>Request recorded</h2><p>{result.data.message}</p>{result.data.requestId && <p>Support request ID: <code>{result.data.requestId}</code></p>}<Button onClick={() => result.reset()}>Write another request</Button></section> : <form className="area-form" onSubmit={event => void submit(event)}><fieldset disabled={result.isLoading || error?.saveStatus === 'unknown'}>
      <label htmlFor="support-category">Topic</label><select id="support-category" name="category" required>{['ACCOUNT', 'IMPORT', 'EXPORT', 'BUG', 'PRIVACY', 'FEEDBACK', 'OTHER'].map(v => <option key={v} value={v}>{v.charAt(0) + v.slice(1).toLowerCase()}</option>)}</select>
      <TextField label="Reply email (optional)" name="email" type="email" autoComplete="email" maxLength={254} hint={actorId ? 'Leave blank to use your account email.' : 'We can reply only if you provide an email address.'} />
      <TextField label="Request ID from the error (optional)" name="requestId" maxLength={36} pattern="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}" />
      <label htmlFor="support-message">Message</label><textarea id="support-message" name="message" rows={7} required minLength={1} maxLength={2000} aria-describedby="support-privacy" />
    </fieldset>{error && <ErrorNotice error={error} />}{error?.saveStatus === 'unknown' ? <p>The response was interrupted and your request may already be recorded. Keep the request ID above and wait before submitting again.</p> : <Button type="submit" pending={result.isLoading}>Send request</Button>}</form>}
    <p>Routine acknowledgment target: two business days, Monday to Friday in Asia/Kolkata. This is a response target, not a guarantee of resolution or an emergency service.</p><p><Link to="/privacy">How we handle your information</Link> · <Link to="/help">Help</Link></p></div>;
}
