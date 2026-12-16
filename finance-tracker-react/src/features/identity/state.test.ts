import { describe, expect, it } from 'vitest';
import { identity, identityResolved } from './state';
import { sessionCleared } from '../../api/session';
describe('identity lifecycle', () => {
  it('discards private identity on logout and rechecks a foreign-tab transition', () => {
    const session = { user: { id: 'actor', displayName: 'Synthetic Adult', emailVerified: true }, authenticatedAt: '2026-11-02T00:00:00Z', idleExpiresAt: '2026-11-02T00:30:00Z', absoluteExpiresAt: '2026-11-09T00:00:00Z' };
    const signedIn = identity(undefined, identityResolved(session));
    expect(identity(signedIn, sessionCleared({ reason: 'logout' }))).toEqual({ status: 'anonymous', session: null });
    expect(identity(signedIn, sessionCleared({ reason: 'external' }))).toEqual({ status: 'checking', session: null });
    expect(identity(undefined, identityResolved(null))).toEqual({ status: 'anonymous', session: null });
  });
});
