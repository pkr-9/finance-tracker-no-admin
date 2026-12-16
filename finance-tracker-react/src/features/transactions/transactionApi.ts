import { baseApi } from '../../api/baseApi';
import { workspaceTag } from '../../api/tags';
import type { Scope } from '../accounts/ledgerApi';
import type { components } from '../../api/generated/schema';
type Complete<T> = T extends (infer U)[] ? Complete<U>[] : T extends object ? { [K in keyof T]-?: Complete<T[K]> } : T;
export type Transaction = Complete<components['schemas']['FinancialTransaction']>;
export type Group = Complete<components['schemas']['TransferGroup']>;
export type Preview = Complete<components['schemas']['ReconciliationPreview']>;
export const transactionApi = baseApi.injectEndpoints({ endpoints: builder => ({
  transactions: builder.query<Complete<components['schemas']['TransactionPage']>, Scope & { filters: Record<string, string> }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/transactions`, params: a.filters, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Transactions')] }),
  transaction: builder.query<Transaction, Scope & { id: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/transactions/${a.id}`, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Transactions')] }),
  transactionHistory: builder.query<Complete<components['schemas']['History']>, Scope & { id: string; cursor?: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/transactions/${a.id}/history`, params: { cursor: a.cursor, limit: 20 }, userInitiated: true }), providesTags: (_d, _e, a) => [workspaceTag(a.actorId, a.workspaceId, 'Transactions')] }),
  ownedTransfer: builder.query<Group, Scope & { id: string }>({ query: a => ({ url: `/owned-area-transfers/${a.id}`, userInitiated: true }), providesTags: (d, _e, a) => [a.workspaceId, d?.from.workspaceId, d?.to.workspaceId].filter((w): w is string => Boolean(w)).map(w => workspaceTag(a.actorId, w, 'Transactions')) }),
  voidPreview: builder.mutation<Complete<components['schemas']['VoidPreview']>, Scope & { id: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/transactions/${a.id}/void-preview`, method: 'POST', write: { kind: 'unkeyed' } }) }),
  reconciliationPreview: builder.mutation<Preview, Scope & { id: string; statementDate: string; statementBalance: string }>({ query: a => ({ url: `/workspaces/${a.workspaceId}/accounts/${a.id}/reconciliation-preview`, method: 'POST', body: { statementDate: a.statementDate, statementBalance: a.statementBalance }, write: { kind: 'unkeyed' } }) }),
}) });
export const { useTransactionsQuery, useTransactionQuery, useTransactionHistoryQuery, useOwnedTransferQuery, useVoidPreviewMutation, useReconciliationPreviewMutation } = transactionApi;
