import { afterEach,expect,it } from 'vitest';
import { http,HttpResponse } from 'msw';
import { server } from '../../test/server';
import { createAppStore } from '../../app/store';
import { baseApi } from '../../api/baseApi';
import { importApi } from './importApi';
import { ledgerApi } from '../accounts/ledgerApi';
import { workspaceChanged } from '../workspaces/state';
import { createCommand } from '../../api/commands';
const config={apiBaseUrl:'http://localhost:8080/api/v1',frontendVersion:'0.16.0',environmentLabel:'local' as const};
const apps:ReturnType<typeof createAppStore>[]=[];
afterEach(()=>apps.splice(0).forEach(app=>app.store.dispatch(baseApi.util.resetApiState())));
it('isolates import caches by actor/area and refreshes them after finance corrections',async()=>{
  const reads:Record<string,number>={};const url=config.apiBaseUrl;
  server.use(http.get(url+'/auth/csrf',()=>HttpResponse.json({token:'c'.repeat(32),headerName:'X-CSRF-TOKEN'})),
    http.get(url+'/workspaces/:w/imports',({params})=>{reads[String(params.w)]=(reads[String(params.w)]??0)+1;return HttpResponse.json({items:[],nextCursor:null});}),
    http.get(url+'/workspaces/:w/imports/:id/rows',({request})=>{expect(new URL(request.url).searchParams.get('status')).toBe('REVIEW');return HttpResponse.json({items:[],nextCursor:null});}),
    http.post(url+'/workspaces/one/transactions/t/void',()=>HttpResponse.json({})));
  const app=createAppStore(config);apps.push(app);const {store}=app;const scope={actorId:'actor',workspaceId:'one'};
  await store.dispatch(importApi.endpoints.imports.initiate(scope));await store.dispatch(importApi.endpoints.imports.initiate({...scope,workspaceId:'two'}));
  await store.dispatch(importApi.endpoints.importRows.initiate({...scope,id:'i',status:'REVIEW'}));
  const intent=createCommand('/workspaces/one/transactions/t/void',{reason:'Correction'},1);
  await store.dispatch(ledgerApi.endpoints.ledgerWrite.initiate({...scope,path:intent.path,body:undefined,intent}));await Promise.all(store.dispatch(baseApi.util.getRunningQueriesThunk()));
  expect(reads).toEqual({one:2,two:1});store.dispatch(workspaceChanged('two'));expect(Object.keys(store.getState().financeApi.queries)).toHaveLength(0);
});
