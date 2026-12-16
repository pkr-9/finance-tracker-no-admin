import { baseApi } from '../../api/baseApi';
import { commandRequest } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import { actorTag, workspaceTag } from '../../api/tags';
import type { components } from '../../api/generated/schema';

export type PrivacyPreview = Required<components['schemas']['PrivacyPreview']>;
export type DeletionReceipt = Required<components['schemas']['DeletionReceipt']>;
export const privacyApi = baseApi.injectEndpoints({ endpoints: builder => ({
  deletionPreview: builder.query<PrivacyPreview, string>({ query: () => ({ url: '/account-deletion-preview', userInitiated: true }) }),
  requestDeletion: builder.mutation<DeletionReceipt, { actorId: string; intent: CommandIntent }>({ query: a => commandRequest(a.intent) }),
  deletionStatus: builder.mutation<DeletionReceipt, string>({ query: receiptToken => ({ url: '/account-deletion-status', method: 'POST', body: { receiptToken }, anonymousFailure: true, write: { kind: 'unkeyed' } }) }),
  closeWorkspace: builder.mutation<Required<components['schemas']['ClosureView']>, { actorId: string; workspaceId: string; intent: CommandIntent }>({
    query: a => commandRequest(a.intent),
    invalidatesTags: (_data, error, a) => error ? [] : [actorTag(a.actorId, 'Workspaces'), workspaceTag(a.actorId, a.workspaceId, 'Workspaces')],
  }),
}) });
export const { useDeletionPreviewQuery, useRequestDeletionMutation, useDeletionStatusMutation, useCloseWorkspaceMutation } = privacyApi;

export function newReceiptToken() {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=/g, '');
}
