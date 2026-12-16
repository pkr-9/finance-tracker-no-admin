import { baseApi } from '../../api/baseApi';
import { commandRequest, etag } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { components } from '../../api/generated/schema';

export type Preferences = Required<components['schemas']['NotificationPreferences']>;
export type PreferencePatch = components['schemas']['UpdateNotificationPreferences'];
export type Notice = Omit<Required<components['schemas']['NoticeView']>, 'readAt'> & { readAt?: string | null };
export const notificationApi = baseApi.injectEndpoints({ endpoints: builder => ({
  notices: builder.query<{ items: Notice[]; nextCursor?: string | null }, { actorId: string; unread: boolean; cursor?: string }>({
    query: a => ({ url: '/notifications', params: { unreadOnly: a.unread, cursor: a.cursor, limit: 20 } }),
    providesTags: (_r, _e, a) => [{ type: 'Scoped', id: `notices:${a.actorId}` }],
  }),
  readNotice: builder.mutation<Notice, { actorId: string; intent: CommandIntent }>({
    query: a => commandRequest(a.intent), invalidatesTags: (_r, _e, a) => [{ type: 'Scoped', id: `notices:${a.actorId}` }],
  }),
  preferences: builder.query<Preferences, string>({ query: () => ({ url: '/notification-preferences' }), providesTags: (_r, _e, a) => [{ type: 'Scoped', id: `preferences:${a}` }] }),
  updatePreferences: builder.mutation<Preferences, { actorId: string; version: number; body: PreferencePatch }>({
    query: a => ({ url: '/notification-preferences', method: 'PATCH', body: a.body, write: { kind: 'versioned', etag: etag(a.version) } }),
    invalidatesTags: (_r, _e, a) => [{ type: 'Scoped', id: `preferences:${a.actorId}` }, { type: 'Scoped', id: `notices:${a.actorId}` }],
  }),
}) });
export const { useNoticesQuery, useReadNoticeMutation, usePreferencesQuery, useUpdatePreferencesMutation } = notificationApi;
