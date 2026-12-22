/* Effective feature switches and purchase locks.
 *
 * The native side resolves `features.byBrand` and the store-build market veto
 * into plain booleans before the page sees the document, so the page only
 * reads booleans. An absent key keeps the bundled default; a raw byBrand
 * object (older/native-less harness) also falls back to the default.
 */

export function featureOn(config: any, key: string, def = true): boolean {
  const f = config && config.features;
  if (!f || typeof f !== 'object' || !(key in f)) return def;
  const v = f[key];
  return typeof v === 'boolean' ? v : def;
}

export function purchaseLocked(config: any, key: 'premium' | 'stars'): boolean {
  const l = config && config.locks;
  return !!(l && typeof l === 'object' && l[key] === true);
}
