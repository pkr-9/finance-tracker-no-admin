import { isUuid } from './errors';

export type WritePolicy = { kind: 'command'; key: string; etag?: string } | { kind: 'versioned'; etag: string } | { kind: 'unkeyed' };
export interface CommandIntent { readonly path: string; readonly key: string; readonly body: string; readonly etag?: string }

export function etag(version: number | string): string {
  const value = String(version);
  if (!/^[1-9]\d{0,18}$/.test(value) || (typeof version === 'number' && !Number.isSafeInteger(version))) throw new Error('Invalid resource version');
  return `"${value}"`;
}
export function validEtag(value: string) { return /^"[1-9]\d{0,18}"$/.test(value); }

/** Capture once on confirmation; retain this immutable snapshot for an uncertain-outcome retry. */
export function createCommand(path: string, body: unknown, version?: number | string): CommandIntent {
  const serialized = JSON.stringify(body, (_key, value: unknown) => {
    if (typeof value === 'number' && !Number.isFinite(value)) throw new Error('Invalid numeric field');
    return value;
  });
  if (serialized === undefined) throw new Error('Command body is required');
  return Object.freeze({ path, key: crypto.randomUUID(), body: serialized, etag: version === undefined ? undefined : etag(version) });
}
export function commandRequest(intent: CommandIntent) {
  if (!isUuid(intent.key)) throw new Error('Invalid command key');
  return { url: intent.path, method: 'POST', body: intent.body, headers: { 'Content-Type': 'application/json' },
    write: { kind: 'command' as const, key: intent.key, etag: intent.etag } };
}
