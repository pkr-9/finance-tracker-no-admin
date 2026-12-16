import { useEffect, useState } from 'react';
import { useDispatch, useSelector, useStore } from 'react-redux';
import type { AppStore, RootState } from '../../app/store';
import { identityApi } from './identityApi';
import { identityResolved } from './state';
import { sessionCleared, sessionEstablished } from '../../api/session';
import { Button } from '../../shared/ui/Button';
export function SessionBootstrap() {
  const dispatch = useDispatch<AppStore['dispatch']>();
  const store = useStore<RootState>();
  const { status, session } = useSelector((state: RootState) => state.identity);
  const epoch = useSelector((state: RootState) => state.presentation.epoch);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (status !== 'checking') return;
    let active = true;
    const query = dispatch(identityApi.endpoints.currentSession.initiate('bootstrap', { forceRefetch: true }));
    void query.then(result => {
      if (!active) return;
      // First bootstrap has no previous private view. Keep a fragment link in its component memory.
      if (result.data) { dispatch(sessionEstablished(false, epoch === 0)); dispatch(identityResolved(result.data)); }
      else if (result.error && 'status' in result.error && result.error.status === 401) dispatch(identityResolved(null));
      else setFailed(true);
    });
    return () => { active = false; query.unsubscribe(); };
  }, [status, dispatch, retry, epoch]);
  useEffect(() => {
    if (!session) return;
    // Confirm server deadlines without sending activity. This read cannot extend user idle time.
    const deadline = Math.min(Date.parse(session.idleExpiresAt), Date.parse(session.absoluteExpiresAt));
    const timer = setTimeout(() => {
      const startedEpoch = store.getState().presentation.epoch;
      const query = dispatch(identityApi.endpoints.currentSession.initiate(session.user.id, { forceRefetch: true }));
      void query.then(result => {
        if (store.getState().presentation.epoch !== startedEpoch) { query.unsubscribe(); return; }
        if (result.data) dispatch(identityResolved(result.data));
        else dispatch(sessionCleared({ reason: 'unauthorized' }));
        query.unsubscribe();
      });
    }, Math.max(0, deadline - Date.now()) + 100);
    return () => clearTimeout(timer);
  }, [session, dispatch, store, epoch]);
  if (status !== 'checking') return null;
  return <div className="offline" role="status">{failed ? <>We couldn’t check your session. <Button onClick={() => { setFailed(false); setRetry(value => value + 1); }}>Check again</Button></> : 'Checking your session…'}</div>;
}
