import { clientError, record } from './errors';

/** One token per store, in memory only. The response never enters Redux or persistent storage. */
export class CsrfTokens {
  private token?: string;
  private pending?: Promise<string>;
  private generation = 0;

  clear(expectedToken?: string) {
    if (expectedToken !== undefined && this.token !== expectedToken) return;
    this.token = undefined;
    this.pending = undefined;
    this.generation++;
  }

  async get(load: () => Promise<unknown>): Promise<string> {
    if (this.token) return this.token;
    if (this.pending) return this.pending;
    const generation = this.generation;
    const pending = load().then(value => {
      const data = record(value);
      if (generation !== this.generation) throw clientError('SESSION_CHANGED', 'Your session changed. Please try again.');
      if (data.headerName !== 'X-CSRF-TOKEN' || typeof data.token !== 'string' || !/^[A-Za-z0-9_+/=-]{16,512}$/.test(data.token)) {
        throw clientError('INVALID_CSRF_RESPONSE', 'The security token could not be loaded.');
      }
      this.token = data.token;
      return data.token;
    }).finally(() => { if (this.pending === pending) this.pending = undefined; });
    this.pending = pending;
    return pending;
  }
}
