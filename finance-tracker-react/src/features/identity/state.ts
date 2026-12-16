import { createAction, createReducer } from '@reduxjs/toolkit';
import { sessionCleared } from '../../api/session';
import type { components } from '../../api/generated/schema';
export type SessionView = Required<Pick<components['schemas']['SessionView'], 'authenticatedAt' | 'idleExpiresAt' | 'absoluteExpiresAt'>> & {
  user: Required<components['schemas']['UserView']>;
  reauthenticatedUntil?: components['schemas']['SessionView']['reauthenticatedUntil'] | null;
};
export interface IdentityState { status: 'checking' | 'anonymous' | 'authenticated'; session: SessionView | null }
export const identityResolved = createAction<SessionView | null>('identity/resolved');
export const identity = createReducer<IdentityState>({ status: 'checking', session: null }, builder => builder
  .addCase(identityResolved, (state, action) => { state.session = action.payload; state.status = action.payload ? 'authenticated' : 'anonymous'; })
  .addCase(sessionCleared, (state, action) => { state.session = null; state.status = action.payload.reason === 'external' ? 'checking' : 'anonymous'; }));
