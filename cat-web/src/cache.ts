/* Warm-start cache: screens render last-known data immediately, then refresh
   from the server in the background (stale-while-revalidate). This keeps tab
   switches smooth inside the app, where the WebView survives. */

const KEY = 'cat.cache.v1:';
const MEM = new Map<string, any>();

export function readCache<T = any>(key: string): T | null {
  if (MEM.has(key)) return MEM.get(key);
  try {
    const raw = localStorage.getItem(KEY + key);
    if (!raw) return null;
    const value = JSON.parse(raw);
    MEM.set(key, value);
    return value;
  } catch {
    return null;
  }
}

export function writeCache(key: string, value: any) {
  if (value === undefined) return;
  MEM.set(key, value);
  try { localStorage.setItem(KEY + key, JSON.stringify(value)); } catch { /* quota */ }
}

export function dropCache(prefix: string) {
  for (const k of Array.from(MEM.keys())) {
    if (k.startsWith(prefix)) MEM.delete(k);
  }
  try {
    for (let i = localStorage.length - 1; i >= 0; i--) {
      const k = localStorage.key(i);
      if (k && k.startsWith(KEY + prefix)) localStorage.removeItem(k);
    }
  } catch { /* ignore */ }
}
