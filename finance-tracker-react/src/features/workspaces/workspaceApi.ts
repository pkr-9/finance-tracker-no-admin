import { baseApi } from '../../api/baseApi';
import { actorTag, workspaceTag } from '../../api/tags';
import { commandRequest } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import type { components } from '../../api/generated/schema';

export type Workspace = Omit<Required<components['schemas']['Workspace']>, 'closure'> & { closure?: components['schemas']['ClosureSchedule'] | null };
export type Participant = Required<components['schemas']['Participant']>;
export type Adult = Required<components['schemas']['AdultMembership']>;
export type Invitation = Required<components['schemas']['Invitation']>;
export type InvitationPreview = Required<components['schemas']['InvitationPreview']>;
type Scope = { actorId: string; workspaceId: string };
export const workspaceApi = baseApi.injectEndpoints({ endpoints: builder => ({
  workspaces: builder.query<{ items: Workspace[] }, string>({ query: () => ({ url: '/workspaces', userInitiated: true }), providesTags: (_data, _error, actor) => [actorTag(actor, 'Workspaces')] }),
  workspace: builder.query<Workspace, Scope>({ query: arg => ({ url: `/workspaces/${arg.workspaceId}`, userInitiated: true }), providesTags: (_data, _error, arg) => [workspaceTag(arg.actorId, arg.workspaceId, 'Workspaces')] }),
  members: builder.query<{ adults: Adult[]; dependents: Participant[] }, Scope>({ query: arg => ({ url: `/workspaces/${arg.workspaceId}/members` }), providesTags: (_data, _error, arg) => [workspaceTag(arg.actorId, arg.workspaceId, 'Members')] }),
  invitations: builder.query<{ items: Invitation[]; nextCursor?: string | null }, Scope & { cursor?: string }>({ query: arg => ({ url: `/workspaces/${arg.workspaceId}/invitations`, params: { cursor: arg.cursor, limit: 20 } }), providesTags: (_data, _error, arg) => [workspaceTag(arg.actorId, arg.workspaceId, 'Invitations')] }),
  workspaceWrite: builder.mutation<unknown, { actorId: string; workspaceId?: string; intent?: CommandIntent; path: string; method: 'POST' | 'PATCH' | 'DELETE'; body?: unknown; version?: number }>({
    query: arg => arg.intent ? commandRequest(arg.intent) : { url: arg.path, method: arg.method, body: arg.body, write: { kind: 'versioned', etag: `"${arg.version}"` } },
    invalidatesTags: (_data, error, arg) => error ? [] : [actorTag(arg.actorId, 'Workspaces'), ...(arg.workspaceId ? ['Workspaces', 'Members', 'Invitations'].map(resource => workspaceTag(arg.actorId, arg.workspaceId!, resource as 'Workspaces' | 'Members' | 'Invitations')) : [])],
  }),
  resolveInvitation: builder.mutation<InvitationPreview, string>({ query: token => ({ url: '/invitations/resolve', method: 'POST', body: { token }, write: { kind: 'unkeyed' } }) }),
}) });
export const { useWorkspacesQuery, useWorkspaceQuery, useMembersQuery, useInvitationsQuery, useWorkspaceWriteMutation, useResolveInvitationMutation } = workspaceApi;
