import { createRoot } from 'react-dom/client';
import { Provider } from 'react-redux';
import { RouterProvider } from 'react-router-dom';
import { loadRuntimeConfig, ConfigurationError } from './config';
import { createAppStore } from './store';
import { createAppRouter } from './router';
import { RuntimeContext } from './RuntimeContext';
export async function bootstrap(element: HTMLElement) {
  const root = createRoot(element);
  root.render(<main className="page narrow"><h1>Finance Tracker</h1><p role="status">Opening your site…</p></main>);
  try {
    const origin = document.querySelector<HTMLMetaElement>('meta[name="finance-api-origin"]')?.content ?? '';
    const config = await loadRuntimeConfig(origin, __APP_VERSION__);
    const app = createAppStore(config);
    const disconnect = app.connectBrowser();
    const router = createAppRouter();
    root.render(<Provider store={app.store}><RuntimeContext value={config}><RouterProvider router={router} /></RuntimeContext></Provider>);
    if (import.meta.hot) import.meta.hot.dispose(() => { disconnect(); router.dispose(); root.unmount(); });
  } catch {
    root.render(<main className="page narrow"><h1>We couldn’t open the site</h1><p role="alert">{new ConfigurationError('MISSING_CONFIG').message}</p><button type="button" onClick={() => location.reload()}>Reload page</button></main>);
  }
}
