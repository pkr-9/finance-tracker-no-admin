import { fetchBaseQuery } from '@reduxjs/toolkit/query/react';
import type { BaseQueryFn, FetchArgs, FetchBaseQueryMeta } from '@reduxjs/toolkit/query';
import { clientError, isUuid, normalizeError, record } from './errors';
import type { ApiError } from './errors';
import type { WritePolicy } from './commands';
import { validEtag } from './commands';
import type { ApiRuntime } from './runtime';
import { sessionCleared } from './session';

export interface FinanceRequest extends Omit<FetchArgs, 'headers'> { headers?: HeadersInit; write?: WritePolicy; anonymousFailure?: boolean; userInitiated?: boolean }
export const financeBaseQuery: BaseQueryFn<FinanceRequest, unknown, ApiError, object, FetchBaseQueryMeta> = async (args, api) => {
  const runtime = api.extra as ApiRuntime;
  const generation = runtime.generation;
  const unauthorized = () => {
    if (args.anonymousFailure) return;
    if (!runtime.unauthorizedNotified) {
      runtime.unauthorizedNotified = true;
      api.dispatch(sessionCleared({ reason: 'unauthorized' }));
    }
  };
  const method = (args.method ?? 'GET').toUpperCase();
  const write = !['GET', 'HEAD'].includes(method);
  if (!/^\/[A-Za-z0-9][A-Za-z0-9/_.-]*$/.test(args.url) || args.url.split('/').some(part => part === '.' || part === '..')) {
    return { error: clientError('INVALID_API_PATH', 'This request could not be prepared.') };
  }
  if (write && !args.write) return { error: clientError('WRITE_POLICY_REQUIRED', 'This action could not be prepared.') };
  if (args.write?.kind === 'versioned' && !validEtag(args.write.etag)) return { error: clientError('INVALID_ETAG', 'Refresh the record before editing.') };
  const headers = new Headers(args.headers);
  headers.delete('Authorization');
  headers.delete('X-User-Activity');
  if ((write || args.userInitiated) && runtime.userActivityAt && Date.now() - runtime.userActivityAt < 5000) {
    headers.set('X-User-Activity', '1'); runtime.userActivityAt = undefined;
  }
  headers.set('X-Request-ID', crypto.randomUUID());
  headers.set('Accept', 'application/json');
  if (args.write?.kind === 'command') {
    if (!isUuid(args.write.key)) return { error: clientError('INVALID_COMMAND_KEY', 'This action could not be prepared.') };
    headers.set('Idempotency-Key', args.write.key);
  }
  if (args.write && 'etag' in args.write && args.write.etag !== undefined) {
    if (!validEtag(args.write.etag)) return { error: clientError('INVALID_ETAG', 'Refresh the record before editing.') };
    headers.set('If-Match', args.write.etag);
  }
  const raw = fetchBaseQuery({ baseUrl: runtime.config.apiBaseUrl, credentials: 'include', cache: 'no-store', redirect: 'error', timeout: runtime.timeoutMs });
  const deadline = Date.now() + (args.timeout === undefined ? runtime.timeoutMs : Math.max(1,Math.min(args.timeout,60000)));
  const loadCsrf = async () => {
    if (deadline <= Date.now()) throw clientError('CSRF_UNAVAILABLE', 'The security token could not be loaded.');
    const result = await raw({ url: '/auth/csrf', timeout: deadline - Date.now(), headers: { 'X-Request-ID': crypto.randomUUID() } }, api, {});
    if (result.error?.status === 401 || result.meta?.response?.status === 401) unauthorized();
    if (result.error) throw normalizeError(result.error, result.meta);
    return result.data;
  };
  let csrfToken: string | undefined;
  if (write) {
    try { csrfToken = await runtime.csrf.get(loadCsrf); headers.set('X-CSRF-TOKEN', csrfToken); }
    catch (error) { return { error: record(error).code ? error as ApiError : clientError('CSRF_UNAVAILABLE', 'The security token could not be loaded.') }; }
  }
  let refreshed = false;
  for (let attempt = 0; ; attempt++) {
    if (generation !== runtime.generation) return { error: clientError('SESSION_CHANGED', 'Your session changed. Open the page again.') };
    const remaining = deadline - Date.now();
    if (remaining <= 0) return { error: normalizeError({ status: 'TIMEOUT_ERROR', error: 'timeout' }, undefined, write) };
    const result = await raw({ ...args, method, headers, credentials: 'include', cache: 'no-store', redirect: 'error', timeout: remaining }, api, {});
    if (generation !== runtime.generation) return { error: clientError('SESSION_CHANGED', 'Your session changed. Open the page again.') };
    if (!result.error) return result;
    if (result.error.status === 401 || result.meta?.response?.status === 401) unauthorized();
    if (write && !refreshed && result.error.status === 403 && record(result.error.data).code === 'CSRF_INVALID') {
      refreshed = true;
      runtime.csrf.clear(csrfToken);
      try { csrfToken = await runtime.csrf.get(loadCsrf); headers.set('X-CSRF-TOKEN', csrfToken); continue; }
      catch (error) { return { error: record(error).code ? error as ApiError : clientError('CSRF_UNAVAILABLE', 'The security token could not be loaded.') }; }
    }
    const transient = ['FETCH_ERROR', 'TIMEOUT_ERROR', 502, 503, 504].includes(result.error.status);
    if (!write && transient && !result.meta?.response?.headers.has('Retry-After') && attempt < 2 && !api.signal.aborted && Date.now() < deadline) {
      try { await runtime.wait(Math.min(300 * 2 ** attempt + Math.random() * 100, Math.max(0, deadline - Date.now())), api.signal); continue; }
      catch { /* Aborted requests must not schedule another attempt. */ }
    }
    return { error: normalizeError(result.error, result.meta, write), meta: result.meta };
  }
};
