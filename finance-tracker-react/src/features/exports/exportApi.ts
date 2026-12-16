import { baseApi } from '../../api/baseApi';
import { commandRequest } from '../../api/commands';
import type { CommandIntent } from '../../api/commands';
import { clientError } from '../../api/errors';
import type { components } from '../../api/generated/schema';
import { readExportResponse, saveExport } from './download';

export type ExportView = Omit<Required<components['schemas']['ExportView']>, 'scopes'> & { scopes: Required<components['schemas']['ExportScope']>[] };
export type ExportFilters = components['schemas']['ExportFilters'];
export const exportApi = baseApi.injectEndpoints({ endpoints: builder => ({
  createExport: builder.mutation<ExportView, { actorId: string; intent: CommandIntent }>({ query: a => commandRequest(a.intent) }),
  exportStatus: builder.query<ExportView, { actorId: string; id: string }>({ query: a => ({ url: `/exports/${a.id}` }) }),
  downloadExport: builder.mutation<null, { actorId: string; id: string }>({
    async queryFn(a, _api, _extra, query) {
      const result = await query({ url: `/exports/${a.id}/download`, timeout: 60000, userInitiated: true, responseHandler: readExportResponse });
      if (result.error) return { error: result.error };
      if (!(result.data instanceof Blob)) return { error: clientError('INVALID_EXPORT_FILE', 'The downloaded file could not be verified. Request it again.') };
      saveExport(result.data, a.id);
      return { data: null };
    },
  }),
}) });
export const { useCreateExportMutation, useExportStatusQuery, useDownloadExportMutation } = exportApi;
