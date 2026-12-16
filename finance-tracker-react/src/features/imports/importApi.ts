import { baseApi } from '../../api/baseApi';
import { workspaceTag } from '../../api/tags';
import type { Scope } from '../accounts/ledgerApi';
import type { SharedInput } from '../household/householdApi';
import type { components } from '../../api/generated/schema';
type Schema=components['schemas'];
export type Columns=Schema['CsvMapping'] & Required<Pick<Schema['CsvMapping'],'headerRow'|'delimiter'|'dateColumn'|'dateFormat'|'descriptionColumn'|'amountMode'|'decimalSeparator'>>;
export type Delimiter=Columns['delimiter'];
export type Mapping=Omit<Schema['ImportMapping'],'columns'|'incomeCategoryId'|'expenseCategoryId'> & {columns:Columns;incomeCategoryId?:string|null;expenseCategoryId?:string|null};
export type ImportInput=Omit<Required<Schema['ImportInput']>,'household'|'type'|'amount'|'categoryId'|'transferAccountId'> & {type:'INCOME'|'EXPENSE';amount:string;household?:SharedInput|null;categoryId?:string|null;transferAccountId?:string|null};
export type ImportRow=Omit<Required<Schema['ImportRow']>,'values'|'candidates'|'decision'|'existingEventId'|'existingVersion'|'outcome'|'eventId'|'undoOutcome'|'outcomeCode'> & {values:ImportInput|null;candidates:Required<Schema['ImportCandidate']>[];decision:Schema['ImportRow']['decision']|null;existingEventId:string|null;existingVersion:number|null;outcome:string|null;eventId:string|null;undoOutcome:string|null;outcomeCode:string|null};
export type ImportView=Omit<Required<Schema['ImportView']>,'mapping'> & {mapping:Mapping|null};
export type UndoPreview=Omit<Required<Schema['ImportUndoPreview']>,'items'|'nextCursor'> & {items:Required<Schema['ImportUndoItem']>[];nextCursor?:string|null};
const tags = (s: Scope) => [workspaceTag(s.actorId,s.workspaceId,'Imports')];
export const importApi = baseApi.injectEndpoints({ endpoints: builder => ({
  imports: builder.query<{items: ImportView[]; nextCursor: string | null}, Scope & {cursor?: string}>({ query: a => ({url: `/workspaces/${a.workspaceId}/imports`,params:{cursor:a.cursor,limit:20},userInitiated:true}),providesTags:(_d,_e,a)=>tags(a) }),
  importDetail: builder.query<ImportView, Scope & {id:string}>({ query: a => ({url:`/workspaces/${a.workspaceId}/imports/${a.id}`}),providesTags:(_d,_e,a)=>tags(a) }),
  importRows: builder.query<{items:ImportRow[];nextCursor:string|null;previewExpired:boolean}, Scope & {id:string;cursor?:string;status?:string}>({query:a=>({url:`/workspaces/${a.workspaceId}/imports/${a.id}/rows`,params:{cursor:a.cursor,limit:25,status:a.status},userInitiated:true}),providesTags:(_d,_e,a)=>tags(a)}),
  uploadImport: builder.mutation<ImportView, Scope & {file:File;accountId:string;delimiter:Delimiter;key:string}>({query:a=>{const body=new FormData();body.append('file',a.file);body.append('accountId',a.accountId);body.append('delimiter',a.delimiter);return {url:`/workspaces/${a.workspaceId}/imports`,method:'POST',body,timeout:60000,write:{kind:'command',key:a.key}};},invalidatesTags:(_d,e,a)=>e?[]:tags(a)}),
  importUndoPreview: builder.mutation<UndoPreview, Scope & {id:string;cursor?:string}>({query:a=>({url:`/workspaces/${a.workspaceId}/imports/${a.id}/undo-preview`,params:{limit:50,cursor:a.cursor},method:'POST',write:{kind:'unkeyed'}})}),
}) });
export const {useImportsQuery,useImportDetailQuery,useImportRowsQuery,useUploadImportMutation,useImportUndoPreviewMutation}=importApi;
