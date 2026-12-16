import { setupServer } from 'msw/node';

// No permissive fallback: an unmocked request fails instead of reaching a real service.
export const server = setupServer();
