/* Invite code entry state.
 *
 * The apply-code entry is one-time per account: while it is unconfirmed it can
 * be dismissed and reopened from a menu, and once a code is confirmed it
 * disappears. The server is authoritative when it answers; localStorage keeps
 * the UI stable across restarts while the server does not implement invite yet.
 */

export type AppliedInvite = { code: string; reward: number; at: number };

const APPLIED_KEY = 'cat.invite.applied.v1';
const HIDDEN_KEY = 'cat.invite.hidden.v1';

export function readApplied(): AppliedInvite | null {
  try {
    const raw = localStorage.getItem(APPLIED_KEY);
    if (!raw) return null;
    const v = JSON.parse(raw);
    if (!v || typeof v !== 'object' || typeof v.code !== 'string') return null;
    return { code: v.code, reward: Number(v.reward) || 0, at: Number(v.at) || 0 };
  } catch {
    return null;
  }
}

export function writeApplied(code: string, reward: number) {
  try {
    localStorage.setItem(APPLIED_KEY, JSON.stringify({ code, reward, at: Date.now() }));
  } catch { /* storage blocked */ }
}

export function clearApplied() {
  try { localStorage.removeItem(APPLIED_KEY); } catch { /* ignore */ }
}

export function isEntryHidden(): boolean {
  try { return localStorage.getItem(HIDDEN_KEY) === '1'; } catch { return false; }
}

export function hideEntry() {
  try { localStorage.setItem(HIDDEN_KEY, '1'); } catch { /* ignore */ }
}

export function showEntry() {
  try { localStorage.removeItem(HIDDEN_KEY); } catch { /* ignore */ }
}

/** Codes are case-insensitive and never carry spaces or separators. */
export function normalizeCode(raw: unknown): string {
  return String(raw ?? '').toUpperCase().replace(/[\s\-_]/g, '');
}

export function validCode(code: string): boolean {
  return /^[A-Z0-9]{4,16}$/.test(code);
}
