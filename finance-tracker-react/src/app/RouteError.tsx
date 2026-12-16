import { Link } from 'react-router-dom';
import { PageHeading } from '../shared/ui/PageHeading';
export function RouteError() {
  return <main className="page narrow"><PageHeading>This page could not be opened</PageHeading><p>Reload to check for an update, or return to the overview.</p><button type="button" onClick={() => location.reload()}>Reload page</button> <Link to="/">Go to overview</Link></main>;
}
export function NotFound() {
  return <div className="page narrow"><PageHeading>Page not found</PageHeading><p>This page is unavailable in the current release.</p><Link className="button" to="/">Go to overview</Link></div>;
}
