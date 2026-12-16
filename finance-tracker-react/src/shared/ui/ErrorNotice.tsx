import { useEffect, useState } from 'react';
import type { ApiError } from '../../api/errors';
import { Button } from './Button';
export function ErrorNotice({ error, retry }: { error: ApiError; retry?: () => void }) {
  const [now, setNow] = useState(Date.now);
  useEffect(() => { if (!error.retryAt) return; const timer = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(timer); }, [error.retryAt]);
  const seconds = Math.max(0, Math.ceil(((error.retryAt ?? 0) - now) / 1000));
  return <section className="notice error" role="alert"><h2>Something needs attention</h2><p>{error.message}</p>
    {error.requestId && <p className="request-id">Support reference: {error.requestId}</p>}
    {seconds > 0 && <p>Try again in {seconds} seconds.</p>}
    {retry && <Button disabled={seconds > 0} onClick={retry}>Try again</Button>}
  </section>;
}
