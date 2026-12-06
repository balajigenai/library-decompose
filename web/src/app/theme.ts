const KEY = 'jarrecon.theme';
export type Theme = 'system' | 'light' | 'dark';

export function loadTheme(): Theme {
  try { const v = localStorage.getItem(KEY); return v === 'light' || v === 'dark' ? v : 'system'; } catch { return 'system'; }
}
export function applyTheme(t: Theme) {
  const r = document.documentElement;
  if (t === 'system') r.removeAttribute('data-theme'); else r.setAttribute('data-theme', t);
  try { localStorage.setItem(KEY, t); } catch { /* storage blocked */ }
}
