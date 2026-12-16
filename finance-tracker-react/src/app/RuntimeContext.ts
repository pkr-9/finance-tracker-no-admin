import { createContext, useContext } from 'react';
import type { RuntimeConfig } from './config';
export const RuntimeContext = createContext<RuntimeConfig | null>(null);
export function useRuntimeConfig() {
  const config = useContext(RuntimeContext);
  if (!config) throw new Error('Runtime provider is missing');
  return config;
}
