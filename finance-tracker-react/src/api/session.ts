import { createAction } from '@reduxjs/toolkit';
export const sessionCleared = createAction<{ reason: 'unauthorized' | 'logout' | 'external' }>('session/cleared');
/** Bootstrap is local; an explicit login/actor replacement may notify other tabs once. */
export const sessionEstablished = createAction('session/established', (broadcast = false, preserveInitialPage = false) => ({ payload: { broadcast, preserveInitialPage } }));
