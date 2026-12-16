import { createAction, createReducer } from '@reduxjs/toolkit';
import { sessionCleared, sessionEstablished } from '../../api/session';
export const workspaceChanged = createAction<string | null>('workspace/changed');
export const workspaceScope = createReducer({ id: null as string | null }, builder => builder
  .addCase(workspaceChanged, (state, action) => { state.id = action.payload; })
  .addCase(sessionCleared, state => { state.id = null; })
  .addCase(sessionEstablished, state => { state.id = null; }));
