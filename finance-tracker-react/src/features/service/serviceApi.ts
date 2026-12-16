import { baseApi } from '../../api/baseApi';
import type { components } from '../../api/generated/schema';
import { record, clientError } from '../../api/errors';
export type ServiceInfo = components['schemas']['ServiceInfo'];
export const serviceApi = baseApi.injectEndpoints({ endpoints: builder => ({
  serviceInfo: builder.query<ServiceInfo, void>({
    async queryFn(_argument, _api, _extra, query) {
      const result = await query({ url: '/service-info' });
      if (result.error) return { error: result.error };
      const data = record(result.data);
      if (data.apiVersion !== 'v1' || typeof data.registrationOpen !== 'boolean' ||
          !Array.isArray(data.supportedFrontendVersions) || !data.supportedFrontendVersions.every(item => typeof item === 'string') ||
          !Array.isArray(data.capabilities) || !data.capabilities.every(item => typeof item === 'string')) {
        return { error: clientError('INCOMPATIBLE_SERVICE', 'The service response is incompatible. Please try again later.') };
      }
      return { data: data as ServiceInfo };
    },
    providesTags: ['Service'],
  }),
}) });
export const { useServiceInfoQuery } = serviceApi;
