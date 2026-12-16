import { createApi } from '@reduxjs/toolkit/query/react';
import { financeBaseQuery } from './baseQuery';
export const baseApi = createApi({
  reducerPath: 'financeApi', baseQuery: financeBaseQuery, tagTypes: ['Service', 'Scoped'],
  keepUnusedDataFor: 0, refetchOnFocus: true, refetchOnReconnect: true, refetchOnMountOrArgChange: 30,
  endpoints: () => ({}),
});
