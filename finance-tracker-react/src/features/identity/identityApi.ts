import { baseApi } from '../../api/baseApi';
import { clientError, isUuid, record } from '../../api/errors';
import { actorTag } from '../../api/tags';
import type { SessionView } from './state';
import type { components } from '../../api/generated/schema';

export type Profile = Required<components['schemas']['Profile']>;
export type SessionItem = Required<components['schemas']['SessionItem']>;
type Action = 'register' | 'password-recovery' | 'password-reset' | 'email-verification' | 'email-verification/resend' | 'email-change/confirm' | 'reauthentication' | 'password-change' | 'email-change' | 'sessions/revoke-others' | 'logout';
export const identityApi = baseApi.injectEndpoints({ endpoints: builder => ({
  currentSession: builder.query<SessionView, string>({
    async queryFn(_actor, _api, _extra, query) {
      const result = await query({ url: '/auth/session', anonymousFailure: _actor === 'bootstrap' });
      if (result.error) return { error: result.error };
      const data = record(result.data); const user = record(data.user);
      if (!isUuid(user.id) || typeof user.emailVerified !== 'boolean' || typeof user.displayName !== 'string' ||
          ![data.authenticatedAt, data.idleExpiresAt, data.absoluteExpiresAt].every(v => typeof v === 'string' && Number.isFinite(Date.parse(v)))) {
        return { error: clientError('INVALID_SESSION', 'The account response could not be read. Please try again.') };
      }
      return { data: data as unknown as SessionView };
    },
  }),
  login: builder.mutation<SessionView, { identifier: string; password: string }>({ query: body => ({ url: '/auth/login', method: 'POST', body, anonymousFailure: true, write: { kind: 'unkeyed' } }) }),
  identityAction: builder.mutation<unknown, { action: Action; body?: Record<string, unknown>; actorId?: string }>({
    query: ({ action, body }) => ({ url: `/auth/${action}`, method: 'POST', body, write: { kind: 'unkeyed' } }),
  }),
  profile: builder.query<Profile, string>({ query: () => ({ url: '/profile', userInitiated: true }), providesTags: (_data, _error, actor) => [actorTag(actor, 'Profile')] }),
  updateProfile: builder.mutation<Profile, { actorId: string; version: number; displayName: string; timezone: string }>({
    query: ({ version, displayName, timezone }) => ({ url: '/profile', method: 'PATCH', body: { displayName, timezone }, write: { kind: 'versioned', etag: `"${version}"` } }),
    invalidatesTags: (_data, error, arg) => error ? [] : [actorTag(arg.actorId, 'Profile')],
  }),
  sessions: builder.query<{ items: SessionItem[]; nextCursor?: string | null }, { actorId: string; cursor?: string }>({
    query: ({ cursor }) => ({ url: '/auth/sessions', params: { cursor, limit: 10 } }),
    providesTags: (_data, _error, arg) => [actorTag(arg.actorId, 'Sessions')],
  }),
  revokeSession: builder.mutation<void, { actorId: string; id: string }>({
    query: ({ id }) => ({ url: `/auth/sessions/${id}`, method: 'DELETE', write: { kind: 'unkeyed' } }),
    invalidatesTags: (_data, _error, arg) => [actorTag(arg.actorId, 'Sessions')],
  }),
}) });
export const { useLoginMutation, useIdentityActionMutation, useProfileQuery, useUpdateProfileMutation, useSessionsQuery, useRevokeSessionMutation } = identityApi;

