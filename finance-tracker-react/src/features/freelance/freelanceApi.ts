import { baseApi } from '../../api/baseApi';
import type { components } from '../../api/generated/schema';
import { workspaceTag } from '../../api/tags';
import type { Scope } from '../accounts/ledgerApi';

type Complete<T> = T extends (infer U)[] ? Complete<U>[] : T extends object ? { [K in keyof T]-?: Complete<T[K]> } : T;
export type Model<K extends keyof components['schemas']> = Complete<components['schemas'][K]>;
export type Client = Model<'Client'>;
export type Invoice = Model<'Invoice'>;
export type Receipt = Model<'Receipt'>;
export type Allocation = Model<'InvoiceAllocationInput'>;
export type ReceiptDetail = Model<'ReceiptDetail'>;
type List = Scope & { cursor?: string };
const tags = (a: Scope) => [workspaceTag(a.actorId,a.workspaceId,'Invoices'),workspaceTag(a.actorId,a.workspaceId,'Transactions')];
export const freelanceApi = baseApi.injectEndpoints({ endpoints: b => ({
  clients: b.query<Model<'ClientPage'>,List & { q?: string; includeArchived?: boolean }>({
    query: ({workspaceId,q,includeArchived,cursor}) => ({url:`/workspaces/${workspaceId}/clients`,params:{q,includeArchived,cursor,limit:25},userInitiated:true}),
    providesTags: (_d,_e,a) => tags(a),
  }),
  invoices: b.query<Model<'InvoicePage'>,List & { clientId?: string; status?: string; overdue?: boolean; from?: string; to?: string }>({
    query: ({workspaceId,clientId,status,overdue,from,to,cursor}) => ({url:`/workspaces/${workspaceId}/invoices`,params:{clientId,status,overdue,from,to,cursor,limit:25},userInitiated:true}),
    providesTags: (_d,_e,a) => tags(a),
  }),
  invoice: b.query<Model<'InvoiceDetail'>,Scope & { id:string; beforeChange?: number; paymentCursor?: string }>({
    query: ({workspaceId,id,beforeChange,paymentCursor}) => ({url:`/workspaces/${workspaceId}/invoices/${id}`,params:{beforeChange,paymentCursor,limit:25},userInitiated:true}),
    providesTags: (_d,_e,a) => tags(a),
  }),
  receipts: b.query<Model<'ReceiptPage'>,List>({
    query: ({workspaceId,cursor}) => ({url:`/workspaces/${workspaceId}/receipts`,params:{cursor,limit:25},userInitiated:true}),
    providesTags: (_d,_e,a) => tags(a),
  }),
  receipt: b.query<Model<'ReceiptDetail'>,Scope & {id:string; beforeRevision?: number}>({
    query: ({workspaceId,id,beforeRevision}) => ({url:`/workspaces/${workspaceId}/receipts/${id}`,params:{beforeRevision,limit:10},userInitiated:true}),
    providesTags: (_d,_e,a) => tags(a),
  }),
}) });
export const { useClientsQuery,useInvoicesQuery,useInvoiceQuery,useReceiptsQuery,useReceiptQuery } = freelanceApi;
