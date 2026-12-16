import { configureStore, createListenerMiddleware, createReducer, isAnyOf } from '@reduxjs/toolkit';
import { setupListeners } from '@reduxjs/toolkit/query';
import { baseApi } from '../api/baseApi';
import { createApiRuntime } from '../api/runtime';
import type { ApiRuntime } from '../api/runtime';
import type { RuntimeConfig } from './config';
import { sessionCleared, sessionEstablished } from '../api/session';
import { identity } from '../features/identity/state';
import { workspaceChanged, workspaceScope } from '../features/workspaces/state';

const presentation = createReducer({ epoch: 0, sessionWasCleared: false }, builder => builder
  .addCase(sessionCleared, state => { state.epoch++; state.sessionWasCleared = true; })
  .addCase(sessionEstablished, (state, action) => { if (!action.payload.preserveInitialPage || state.epoch !== 0) state.epoch++; state.sessionWasCleared = false; })
  .addCase(workspaceChanged, state => { state.epoch++; }));
export function createAppStore(config: RuntimeConfig, runtime: ApiRuntime = createApiRuntime(config)) {
  const listener = createListenerMiddleware();
  const store = configureStore({
    reducer: { presentation, identity, workspaceScope, [baseApi.reducerPath]: baseApi.reducer },
    middleware: getDefault => getDefault({ thunk: { extraArgument: runtime } }).prepend(listener.middleware).concat(baseApi.middleware),
    devTools: false,
  });
  let channel: BroadcastChannel | undefined;
  listener.startListening({ matcher: isAnyOf(sessionCleared, sessionEstablished, workspaceChanged), effect: action => {
    runtime.generation++;
    if (!workspaceChanged.match(action)) runtime.unauthorizedNotified = !sessionEstablished.match(action);
    runtime.csrf.clear();
    for (const request of [...store.dispatch(baseApi.util.getRunningQueriesThunk()), ...store.dispatch(baseApi.util.getRunningMutationsThunk())]) request.abort();
    store.dispatch(baseApi.util.resetApiState());
    const broadcast = sessionCleared.match(action) ? action.payload.reason !== 'external' : sessionEstablished.match(action) && action.payload.broadcast;
    if (broadcast) channel?.postMessage('session-cleared');
  } });
  const connectBrowser = () => {
    const activity = (event: Event) => { if (event.isTrusted) runtime.userActivityAt = Date.now(); };
    window.addEventListener('pointerdown', activity, true);
    window.addEventListener('keydown', activity, true);
    // Remove the retired credential without reading it. Only theme preferences persist.
    try { localStorage.removeItem('token'); } catch { /* Storage may be disabled. */ }
    if (typeof BroadcastChannel !== 'undefined') {
      channel = new BroadcastChannel('finance-session');
      channel.onmessage = event => { if (event.data === 'session-cleared') store.dispatch(sessionCleared({ reason: 'external' })); };
    }
    const unsubscribe = setupListeners(store.dispatch, (dispatch, actions) => {
      const focus = () => {
        if (document.visibilityState !== 'visible') return;
        if (Object.values(store.getState().financeApi.queries).some(q => !q?.fulfilledTimeStamp || Date.now() - q.fulfilledTimeStamp >= 30_000)) dispatch(actions.onFocus());
      };
      const blur = () => dispatch(actions.onFocusLost());
      const online = () => dispatch(actions.onOnline());
      const offline = () => dispatch(actions.onOffline());
      window.addEventListener('focus', focus); document.addEventListener('visibilitychange', focus);
      window.addEventListener('blur', blur); window.addEventListener('online', online); window.addEventListener('offline', offline);
      return () => {
        window.removeEventListener('focus', focus); document.removeEventListener('visibilitychange', focus);
        window.removeEventListener('blur', blur); window.removeEventListener('online', online); window.removeEventListener('offline', offline);
      };
    });
    return () => { unsubscribe(); channel?.close(); channel = undefined; window.removeEventListener('pointerdown', activity, true); window.removeEventListener('keydown', activity, true); };
  };
  return { store, runtime, connectBrowser };
}
export type AppStore = ReturnType<typeof createAppStore>['store'];
export type RootState = ReturnType<AppStore['getState']>;
