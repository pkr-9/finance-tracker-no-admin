import type { RuntimeConfig } from '../app/config';
import { CsrfTokens } from './csrf';

export interface ApiRuntime {
  config: RuntimeConfig;
  csrf: CsrfTokens;
  generation: number;
  unauthorizedNotified: boolean;
  timeoutMs: number;
  userActivityAt?: number;
  wait: (milliseconds: number, signal: AbortSignal) => Promise<void>;
}
export function createApiRuntime(config: RuntimeConfig): ApiRuntime {
  return { config, csrf: new CsrfTokens(), generation: 0, unauthorizedNotified: false, timeoutMs: 15_000,
    wait: (ms, signal) => new Promise((resolve, reject) => {
      if (signal.aborted) { reject(new Error('aborted')); return; }
      const cancel = () => { clearTimeout(timer); reject(new Error('aborted')); };
      const timer = setTimeout(() => { signal.removeEventListener('abort', cancel); resolve(); }, ms);
      signal.addEventListener('abort', cancel, { once: true });
    }),
  };
}
