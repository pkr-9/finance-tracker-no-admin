import { useServiceInfoQuery } from './serviceApi';
import { useRuntimeConfig } from '../../app/RuntimeContext';
import { PageHeading } from '../../shared/ui/PageHeading';
import { ErrorNotice } from '../../shared/ui/ErrorNotice';
import { Button } from '../../shared/ui/Button';
import { clientError } from '../../api/errors';
export function Component() {
  const config = useRuntimeConfig();
  const { data, error, isFetching, refetch, fulfilledTimeStamp } = useServiceInfoQuery();
  const compatible = data?.supportedFrontendVersions?.includes(config.frontendVersion);
  return <div className="page narrow"><p className="eyebrow">Availability</p><PageHeading>Service status</PageHeading><p className="lead">Check the connection and see what is available in this release.</p>
    {isFetching && <p role="status">Checking the service…</p>}
    {error && <ErrorNotice error={'code' in error && 'fieldErrors' in error ? error : clientError('REQUEST_FAILED', 'The request could not be completed. Please try again.')} retry={() => void refetch()} />}
    {data && !error && <section className="status-card" aria-label="Current service status"><span className="badge">{compatible ? 'Service connected' : 'Update required'}</span>
      <h2>{compatible ? 'The service is available.' : 'The site and service versions do not match.'}</h2>
      <p>{compatible ? data.notice : 'Reload the page to check for a site update. If this continues, please try again later.'}</p>
      <dl><div><dt>Registration</dt><dd>{data.registrationOpen ? 'Open' : 'Currently closed'}</dd></div><div><dt>Environment</dt><dd>{config.environmentLabel}</dd></div><div><dt>Site version</dt><dd>{config.frontendVersion}</dd></div></dl>
      <h2>Available features</h2><ul>{data.capabilities?.map(item => <li key={item}>{item.toLowerCase().replace(/_/g, ' ')}</li>)}</ul>
      <h2>Current limits</h2><dl>{Object.entries(data.limits ?? {}).map(([name, value]) => <div key={name}><dt>{name.replace(/([A-Z])/g, ' $1').toLowerCase()}</dt><dd>{value?.toLocaleString('en-IN')}</dd></div>)}</dl>
      {fulfilledTimeStamp && <p className="fine-print">Last checked at {new Intl.DateTimeFormat('en-IN', { hour: '2-digit', minute: '2-digit', second: '2-digit' }).format(fulfilledTimeStamp)}</p>}
      <Button pending={isFetching} onClick={() => void refetch()}>Check again</Button>
    </section>}
  </div>;
}
