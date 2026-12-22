/* Durable-enough market activity: every cat.marketUpdate (live push or
   difference) lands here so the user can see what happened while browsing or
   after coming back online. Capped, deduped, kept in localStorage. */

export type MarketEvent = {
  id: string;
  type: number;
  handle: string;
  listingId: number;
  amount: number;
  peerId: number;
  at: number;
};

const KEY = 'cat.activity.v1';
const SEEN_KEY = 'cat.activity.seen';
const MAX = 100;

const listeners = new Set<() => void>();
let events: MarketEvent[] = load();

function load(): MarketEvent[] {
  try {
    const raw = localStorage.getItem(KEY);
    const list = raw ? JSON.parse(raw) : [];
    return Array.isArray(list) ? list.filter((e) => e && typeof e === 'object') : [];
  } catch {
    return [];
  }
}

function save() {
  try { localStorage.setItem(KEY, JSON.stringify(events.slice(0, MAX))); } catch { /* full or blocked */ }
}

function emit() {
  for (const l of listeners) l();
}

export function recordMarketEvent(raw: any): MarketEvent | null {
  if (!raw || typeof raw !== 'object') return null;
  const type = Number(raw.type ?? raw.eventType ?? 0);
  const handle = String(raw.handle ?? '');
  const listingId = Number(raw.listingId ?? raw.listing_id ?? 0);
  const amount = Number(raw.amount ?? 0);
  const peerId = Number(raw.peerId ?? raw.peer_id ?? 0);
  const at = Date.now();
  // The same event can arrive both live and through difference.
  const dup = events.some((e) => e.type === type && e.handle === handle && e.listingId === listingId
    && e.amount === amount && Math.abs(e.at - at) < 5 * 60 * 1000);
  if (dup) return null;
  const event: MarketEvent = {
    id: `${listingId}:${type}:${amount}:${handle}:${at}`,
    type, handle, listingId, amount, peerId, at,
  };
  events = [event, ...events].slice(0, MAX);
  save();
  emit();
  return event;
}

export function marketEvents(): MarketEvent[] {
  return events;
}

export function unreadCount(): number {
  let seen = 0;
  try { seen = Number(localStorage.getItem(SEEN_KEY) || 0); } catch { /* ignore */ }
  return events.filter((e) => e.at > seen).length;
}

export function markActivitySeen() {
  const hadUnread = unreadCount() > 0;
  try { localStorage.setItem(SEEN_KEY, String(Date.now())); } catch { /* ignore */ }
  if (hadUnread) emit();
}

export function clearActivity() {
  events = [];
  save();
  emit();
}

export function subscribeActivity(cb: () => void): () => void {
  listeners.add(cb);
  return () => listeners.delete(cb);
}

const TYPES: Record<number, string> = {
  0: 'آگهی ساخته شد',
  1: 'فروخته شد',
  2: 'پیشنهاد تازه',
  3: 'پیشنهاد شما رد شد',
  4: 'پیشنهاد پس گرفته شد',
  5: 'آگهی لغو شد',
};

export function marketEventLabel(type: number): string {
  return TYPES[type] || 'رویداد بازار';
}
