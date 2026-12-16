import { baseApi } from '../../api/baseApi';
import { workspaceTag } from '../../api/tags';
import type { Scope } from '../accounts/ledgerApi';
import type { Model } from './freelanceApi';

export type Classification = Model<'Classification'>;
export type Claim = Model<'Claim'>;
export type Equipment = Model<'Equipment'>;
export type TaxPlan = Model<'TaxPlan'>;
export type TaxDate = Model<'TaxDate'>;
const tags = (scope: Scope) => [workspaceTag(scope.actorId,scope.workspaceId,'Invoices')];
export const businessApi = baseApi.injectEndpoints({endpoints: b => ({
  businessHistory: b.query<Model<'BusinessHistory'>,Scope & {id:string;beforeVersion?:number}>({
    query: ({workspaceId,id,beforeVersion})=>({url:`/workspaces/${workspaceId}/business-history/${id}`,params:{beforeVersion,limit:10},userInitiated:true}),
    providesTags: (_d,_e,a)=>tags(a),
  }),
  classification: b.query<Classification,Scope & {eventId:string}>({
    query: ({workspaceId,eventId}) => ({url:`/workspaces/${workspaceId}/transactions/${eventId}/business-classification`,userInitiated:true}),
    providesTags: (_d,_e,a)=>tags(a),
  }),
  claims: b.query<Model<'Claims'>,Scope & {cursor?:string;clientId?:string;status?:string}>({
    query: ({workspaceId,cursor,clientId,status})=>({url:`/workspaces/${workspaceId}/reimbursement-claims`,params:{cursor,clientId,status,limit:25},userInitiated:true}),
    providesTags: (_d,_e,a)=>tags(a),
  }),
  equipment: b.query<Model<'EquipmentPage'>,Scope & {cursor?:string;includeDisposed?:boolean}>({
    query: ({workspaceId,cursor,includeDisposed})=>({url:`/workspaces/${workspaceId}/equipment`,params:{cursor,includeDisposed,limit:25},userInitiated:true}),
    providesTags: (_d,_e,a)=>tags(a),
  }),
  taxPlan: b.query<TaxPlan,Scope & {year:number}>({
    query: ({workspaceId,year})=>({url:`/workspaces/${workspaceId}/tax-plans/${year}`,userInitiated:true}),
    providesTags: (_d,_e,a)=>tags(a),
  }),
  businessReport: b.query<Model<'BusinessReport'>,Scope & {from:string;to:string;clientId?:string}>({
    query: ({workspaceId,from,to,clientId})=>({url:`/workspaces/${workspaceId}/reports/freelance`,params:{from,to,clientId},userInitiated:true}),
    providesTags: (_d,_e,a)=>tags(a),
  }),
})});
export const {useBusinessHistoryQuery,useClassificationQuery,useClaimsQuery,useEquipmentQuery,useTaxPlanQuery,useBusinessReportQuery}=businessApi;
