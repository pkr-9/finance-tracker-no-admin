export interface RuntimeConfig {
  apiBaseUrl: string;
  frontendVersion: string;
  environmentLabel: 'local' | 'staging' | 'production';
}

export class ConfigurationError extends Error {
  readonly code: 'MISSING_CONFIG' | 'INVALID_CONFIG';
  constructor(code: 'MISSING_CONFIG' | 'INVALID_CONFIG') {
    super('The site configuration could not be loaded. Reload or contact the site owner.');
    this.code = code;
  }
}

export function validateConfig(value: unknown, approvedOrigin: string, version: string): RuntimeConfig {
  if (!value || typeof value !== 'object' || Array.isArray(value)) throw new ConfigurationError('INVALID_CONFIG');
  const config = value as Record<string, unknown>;
  if (Object.keys(config).sort().join(',') !== 'apiBaseUrl,environmentLabel,frontendVersion' ||
      typeof config.apiBaseUrl !== 'string' || config.frontendVersion !== version ||
      !['local', 'staging', 'production'].includes(String(config.environmentLabel))) {
    throw new ConfigurationError('INVALID_CONFIG');
  }
  try {
    const url = new URL(config.apiBaseUrl);
    const approved = new URL(approvedOrigin);
    const local = config.environmentLabel === 'local';
    const loopback = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname);
    if (url.origin !== approved.origin || approved.href !== `${approved.origin}/` ||
        url.username || url.password || url.search || url.hash || url.pathname !== '/api/v1' ||
        (local ? !loopback || !['http:', 'https:'].includes(url.protocol) : url.protocol !== 'https:' || loopback)) {
      throw new Error('origin');
    }
    return Object.freeze({ apiBaseUrl: url.href, frontendVersion: version, environmentLabel: config.environmentLabel as RuntimeConfig['environmentLabel'] });
  } catch {
    throw new ConfigurationError('INVALID_CONFIG');
  }
}

export async function loadRuntimeConfig(approvedOrigin: string, version: string): Promise<RuntimeConfig> {
  const abort = new AbortController();
  const timeout = setTimeout(() => abort.abort(), 5000);
  try {
    const response = await fetch('/runtime-config.json', { cache: 'no-store', credentials: 'omit', redirect: 'error', signal: abort.signal });
    if (!response.ok || !response.headers.get('content-type')?.includes('application/json')) throw new ConfigurationError('MISSING_CONFIG');
    const text = await response.text();
    if (text.length > 4096) throw new ConfigurationError('INVALID_CONFIG');
    const config = validateConfig(JSON.parse(text), approvedOrigin, version);
    if (config.environmentLabel === 'local' && !['localhost', '127.0.0.1', '[::1]'].includes(location.hostname)) throw new ConfigurationError('INVALID_CONFIG');
    return config;
  } catch (error) {
    if (error instanceof ConfigurationError) throw error;
    throw new ConfigurationError('MISSING_CONFIG');
  } finally {
    clearTimeout(timeout);
  }
}
