import { useEffect, useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import { useDispatch, useSelector } from 'react-redux';
import { SessionBootstrap } from '../features/identity/SessionBootstrap';
import { useIdentityActionMutation } from '../features/identity/identityApi';
import { sessionCleared } from '../api/session';
import type { ApiError } from '../api/errors';
import type { RootState } from './store';
import { Button } from '../shared/ui/Button';
import { Dialog } from '../shared/ui/Dialog';
import { readTheme, saveTheme } from './theme';
import { WorkspaceBanner } from '../features/workspaces/WorkspaceBanner';
function Navigation({ onNavigate }: { onNavigate?: () => void }) {
  const session = useSelector((state: RootState) => state.identity.session);
  return <nav aria-label="Main navigation"><NavLink end to={session?.user.emailVerified ? '/overview' : '/'} onClick={onNavigate}>Overview</NavLink><NavLink to="/service" onClick={onNavigate}>Service status</NavLink><NavLink to="/help" onClick={onNavigate}>Help</NavLink>{session?.user.emailVerified && <><NavLink to="/areas" onClick={onNavigate}>Your areas</NavLink><NavLink to="/notifications" onClick={onNavigate}>Notifications</NavLink></>}<NavLink to={session ? '/account' : '/sign-in'} onClick={onNavigate}>{session ? 'Your account' : 'Sign in'}</NavLink></nav>;
}
export function Shell() {
  const dispatch = useDispatch();
  const session = useSelector((state: RootState) => state.identity.session);
  const [signOut, signOutState] = useIdentityActionMutation();
  const [logoutError, setLogoutError] = useState('');
  const [menu, setMenu] = useState(false);
  const [theme, setTheme] = useState(readTheme);
  const [online, setOnline] = useState(navigator.onLine);
  const epoch = useSelector((state: RootState) => state.presentation.epoch);
  const sessionWasCleared = useSelector((state: RootState) => state.presentation.sessionWasCleared);
  useEffect(() => { document.documentElement.dataset.theme = theme; }, [theme]);
  useEffect(() => {
    const update = () => setOnline(navigator.onLine);
    window.addEventListener('online', update); window.addEventListener('offline', update);
    return () => { window.removeEventListener('online', update); window.removeEventListener('offline', update); };
  }, []);
  return <><a className="skip-link" href="#main">Skip to content</a>
    <header className="site-header"><NavLink to="/" className="brand" aria-label="Finance Tracker home"><span className="brand-mark" aria-hidden="true">₹</span> Finance Tracker</NavLink>
      <div className="desktop-nav"><Navigation /></div><div className="header-actions">
        {session && <Button pending={signOutState.isLoading} onClick={() => { setLogoutError(''); void signOut({ action: 'logout', actorId: session.user.id }).unwrap().then(() => dispatch(sessionCleared({ reason: 'logout' }))).catch((error: ApiError) => setLogoutError(error.message)); }}>Sign out</Button>}
        <Button aria-label={theme === 'light' ? 'Switch to dark theme' : 'Switch to light theme'} onClick={() => { const next = theme === 'light' ? 'dark' : 'light'; setTheme(next); saveTheme(next); }}>{theme === 'light' ? 'Dark theme' : 'Light theme'}</Button>
        <Button className="menu-button" aria-haspopup="dialog" aria-expanded={menu} onClick={() => setMenu(true)}>Menu</Button>
      </div>
    </header>
    <SessionBootstrap />
    <WorkspaceBanner />
    {logoutError && <div className="offline" role="alert">Sign-out could not be confirmed. {logoutError}</div>}
    {!online && <div className="offline" role="status">You are offline. Reconnect to check the service.</div>}
    {sessionWasCleared && <div className="offline" role="status">Your session changed. Any unsaved work has been cleared.</div>}
    {menu && <Dialog title="Navigation" onClose={() => setMenu(false)}><Navigation onNavigate={() => setMenu(false)} /></Dialog>}
    <main id="main" tabIndex={-1} key={epoch}><Outlet /></main>
    <footer><span>Finance Tracker</span><span>First release in preparation · INR only</span><NavLink to="/help">Help</NavLink><NavLink to="/support">Support</NavLink><NavLink to="/privacy">Privacy</NavLink><NavLink to="/terms">Terms</NavLink></footer>
  </>;
}
