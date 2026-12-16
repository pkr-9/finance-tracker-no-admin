export type Theme = 'light' | 'dark';
export function readTheme(): Theme {
  try { if (localStorage.getItem('finance-theme') === 'dark') return 'dark'; } catch { /* Optional preference. */ }
  return 'light';
}
export function saveTheme(theme: Theme) { try { localStorage.setItem('finance-theme', theme); } catch { /* Works in memory. */ } }
