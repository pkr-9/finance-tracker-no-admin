import { baseApi } from '../../api/baseApi';
import { record } from '../../api/errors';
import type { components } from '../../api/generated/schema';
export type SupportRequest = components['schemas']['SupportRequest'];
export const supportApi = baseApi.injectEndpoints({ endpoints: builder => ({
  supportRequest: builder.mutation<{ message: string; requestId?: string }, { actorId?: string; body: SupportRequest }>({
    query: a => ({ url: '/support-requests', method: 'POST', body: a.body, write: { kind: 'unkeyed' }, anonymousFailure: true }),
    transformResponse: (response: unknown) => ({ message: String(record(response).message), requestId: String(record(response).id) }),
  }),
}) });
export const { useSupportRequestMutation } = supportApi;
