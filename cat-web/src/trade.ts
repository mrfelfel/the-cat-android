/* The trading data service.
 *
 * A rotation re-mounts the page and every `useState` in it is gone. So the
 * market, the inventory and each listing live here, at module scope, backed by
 * the warm-start cache: a remounted screen reads the last answer immediately
 * and the component's own state only holds what the user is typing.
 *
 * Reads are event-driven, not polled: a market push or a reconnect refreshes
 * the slices, and a screen that already has data never shows a spinner while
 * that refresh is in flight.
 */

import { useSyncExternalStore } from 'react';
import { readCache, writeCache } from './cache';
import { rpc, onMarketUpdate, onReconnect } from './bridge';

/** The username floor, in whole Tomo. The server enforces its own number and
 *  answers CAT_MARKET_PRICE_BELOW_FLOOR when the two disagree; the client never
 *  clamps to the old 250,000. */
export const FLOOR_TOMO = 50000;
export const BID_STEP_TOMO = 1000;
export const QUICK_BID_TOMO = [1000, 10000, 100000];
export const MIN_AUCTION_HOURS = 3;
export const MAX_AUCTION_DAYS = 30;
export const NANO = 1e9;
/** Sent with every listing so the server's window check cannot be lost to the
 *  seconds that pass between computing endsAt and the request arriving. */
export const AUCTION_CUSHION_SEC = 60;
const FRESH_MS = 20000;

type Listener = () => void;
const listeners = new Set<Listener>();

function emit() {
  for (const l of listeners) l();
}

function subscribe(l: Listener): () => void {
  listeners.add(l);
  return () => { listeners.delete(l); };
}

function persisted<T extends object>(key: string, initial: T) {
  let value: T = (readCache<T>(key) ?? initial);
  return {
    get: () => value,
    set(next: T) {
      value = next;
      writeCache(key, next);
      emit();
    },
    patch(p: Partial<T>) {
      this.set({ ...value, ...p });
    },
  };
}

/* ── market list ────────────────────────────────────────────────────── */

export type MarketState = {
  q: string;
  kind: number;
  /** 2 = most expensive first, 1 = cheapest first. */
  sort: number;
  items: any[];
  total: number;
  loading: boolean;
  error: any;
  at: number;
};

export const market = persisted<MarketState>('trade:market', {
  q: '', kind: 0, sort: 2, items: [], total: 0, loading: false, error: null, at: 0,
});

export const useMarket = () => useSyncExternalStore(subscribe, market.get, market.get);

const marketSig = (s: MarketState) => s.q + '|' + s.kind + '|' + s.sort;
let marketReq = 0;

export async function loadMarket(force = false) {
  const sent = market.get();
  if (!force && sent.at && Date.now() - sent.at < FRESH_MS) return;
  const req = ++marketReq;
  const quiet = !sent.items.length && !sent.loading && !sent.error;
  if (quiet) market.patch({ loading: true });
  try {
    const r = await rpc<any>('marketList', {
      q: sent.q, kind: sent.kind, sort: sent.sort, offset: 0, limit: 50,
    });
    if (req !== marketReq) return;
    if (marketSig(market.get()) !== marketSig(sent)) return;
    const items = r.items || [];
    for (const row of items) seedFromRow(Number(row.id), row);
    market.patch({
      items,
      total: Number(r.total || 0),
      loading: false,
      error: null,
      at: Date.now(),
    });
  } catch (e) {
    if (req !== marketReq) return;
    market.patch({ loading: false, error: e });
  }
}

export function setMarketQuery(p: Partial<Pick<MarketState, 'q' | 'kind' | 'sort'>>) {
  const items = market.get().items;
  market.patch({ ...p, loading: !items.length, error: null });
  loadMarket(true);
}

/* ── auction sort helpers ───────────────────────────────────────────── */

/** Price a row actually trades at: the top bid on an auction, the ask otherwise. */
export function listingPrice(l: any): number {
  const n = l && l.saleMode === 1 ? Number(l.topBid || 0) : 0;
  return n > 0 ? n : Number(l?.price || 0);
}

/** Sort by price on the client too, so a server that ignores `sort` still
 *  answers in the order the user picked. */
export function sortByPrice(items: any[], desc: boolean): any[] {
  return items.slice().sort((a, b) => {
    const av = listingPrice(a);
    const bv = listingPrice(b);
    if (av !== bv) return desc ? bv - av : av - bv;
    return String(a.handle || '').localeCompare(String(b.handle || ''), 'fa');
  });
}

/* ── one listing ────────────────────────────────────────────────────── */

const listings = new Map<number, any>();
type ListingStatus = { loading: boolean; error: any; at: number };
// One shared object for "never loaded": useSyncExternalStore compares the
// snapshot by identity, so a fresh literal here would loop forever.
const IDLE: ListingStatus = { loading: false, error: null, at: 0 };
const listingStatus = new Map<number, ListingStatus>();

const listingCacheKey = (id: number) => 'trade:listing:' + id;

export function getListing(id: number): any {
  if (!listings.has(id)) listings.set(id, readCache(listingCacheKey(id)));
  return listings.get(id) ?? null;
}

export function getListingStatus(id: number): ListingStatus {
  return listingStatus.get(id) || IDLE;
}

export function putListing(id: number, value: any) {
  listings.set(id, value);
  writeCache(listingCacheKey(id), value);
  emit();
}

/** Seed a listing from a market or inventory row.
 *
 * The detail read is not always the freshest answer. A live listing of ours
 * (238, on auction at 250,000 with a bid) came back from `marketListing` as
 * state 4 with price 0 and no bids, while `marketList` and `myItems` both had
 * it active with its price: the server resolved the numeric id to the asset
 * handle and looked the listing up under the number, found nothing, and
 * answered the owned-asset fallback. The row the user tapped is the truth
 * about the listing being listed, so it seeds the detail; the detail read
 * then fills in bids and history and wins on everything it actually returns.
 */
function listingFromRow(row: any): any {
  if (!row) return null;
  return {
    id: row.id, handle: row.handle, kind: row.kind, state: row.state,
    price: row.price, owner: row.owner, ownerId: row.ownerId, tier: row.tier,
    saleMode: row.saleMode, endsAt: row.endsAt,
    topBid: row.topBid || 0, bidCount: row.bidCount || 0,
    feePercent: row.feePercent || 0, source: row.source || '',
    originPeerId: row.originPeerId || 0, originTitle: row.originTitle || '',
    netAmount: row.netAmount || 0,
    history: row.history || [], offers: row.offers || [], myBid: row.myBid || 0,
  };
}

function seedFromRow(id: number, row: any) {
  const seed = listingFromRow(row);
  if (!seed) return;
  const cur = getListing(id);
  if (cur && cur.state === 0 && seed.state === 4) return;   // detail is fresher
  listings.set(id, { ...(cur || {}), ...seed });
  writeCache(listingCacheKey(id), listings.get(id));
  emit();
}

export const useListing = (id: number) =>
  useSyncExternalStore(subscribe, () => getListing(id), () => getListing(id));

export const useListingStatus = (id: number) =>
  useSyncExternalStore(subscribe, () => getListingStatus(id), () => getListingStatus(id));

const listingReq = new Map<number, number>();

/** Is this asset listed, according to the caller's own inventory?
 *
 * `myItems` is the one unfiltered, authoritative read of our own holdings and
 * it reports state 0 exactly while a listing is live. The market list cannot
 * answer this: it is filtered by q/kind and paginated, so a row missing from
 * it proves nothing. */
function listedPerInventory(id: number): boolean | null {
  const row = inventory.get().items.find((x) => Number(x.id) === id);
  if (!row) return null;
  return row.state === 0;
}

/** A detail answer that says "owned, price 0, no bids" about an asset our own
 *  inventory still reports as listed is the server's owned-asset fallback, not
 *  a cancellation. Keep the known-good listing fields and let the detail's
 *  real values through. The inventory check is what keeps a genuine cancel
 *  (inventory flips to state 4) from being masked. */
function reconcile(id: number, detail: any): any {
  const cur = getListing(id);
  if (!cur || !detail) return detail;
  if (!(detail.state === 4 && cur.state === 0)) return detail;
  if (listedPerInventory(id) !== true) return detail;
  return {
    ...detail,
    state: cur.state,
    price: detail.price || cur.price,
    saleMode: detail.saleMode || cur.saleMode,
    endsAt: detail.endsAt || cur.endsAt,
    topBid: detail.topBid || cur.topBid,
    bidCount: detail.bidCount || cur.bidCount,
    feePercent: detail.feePercent || cur.feePercent,
    source: detail.source || cur.source,
    originTitle: detail.originTitle || cur.originTitle,
    netAmount: detail.netAmount || cur.netAmount,
    offers: detail.offers && detail.offers.length ? detail.offers : cur.offers,
    history: detail.history && detail.history.length ? detail.history : cur.history,
    myBid: detail.myBid || cur.myBid,
  };
}

export async function loadListing(id: number, force = false) {
  if (!id) return;
  const st = getListingStatus(id);
  if (!force && st.at && Date.now() - st.at < FRESH_MS) return;
  const req = (listingReq.get(id) || 0) + 1;
  listingReq.set(id, req);
  if (st.loading !== !getListing(id) || st.error) {
    listingStatus.set(id, { ...st, loading: !getListing(id), error: null });
    emit();
  }
  try {
    // The inventory has to be in hand before the detail lands, or a fallback
    // answer cannot be told apart from a real cancellation. It is cached and
    // freshness-gated, so on every visit after the first this is a no-op.
    await loadInventory();
    const r = await rpc<any>('marketListing', { id });
    if (listingReq.get(id) !== req) return;
    putListing(id, reconcile(id, r));
    listingStatus.set(id, { loading: false, error: null, at: Date.now() });
    emit();
  } catch (e) {
    if (listingReq.get(id) !== req) return;
    listingStatus.set(id, { loading: false, error: e, at: st.at });
    emit();
  }
}

/* ── my inventory ───────────────────────────────────────────────────── */

export type InventoryState = {
  items: any[];
  names: any[];
  loading: boolean;
  error: any;
  at: number;
};

export const inventory = persisted<InventoryState>('trade:inventory', {
  items: [], names: [], loading: false, error: null, at: 0,
});

export const useInventory = () => useSyncExternalStore(subscribe, inventory.get, inventory.get);

let inventoryReq = 0;

export async function loadInventory(force = false) {
  const st = inventory.get();
  if (!force && st.at && Date.now() - st.at < FRESH_MS) return;
  const req = ++inventoryReq;
  if (!st.items.length && !st.names.length && !st.loading && !st.error) inventory.patch({ loading: true });
  try {
    const [items, names] = await Promise.all([
      rpc<any>('myItems', { offset: 0, limit: 200 }),
      rpc<any>('myUsernames').catch(() => ({ entries: st.names })),
    ]);
    if (req !== inventoryReq) return;
    const rows = items.items || [];
    for (const row of rows) seedFromRow(Number(row.id), row);
    inventory.patch({
      items: rows,
      names: names.entries || [],
      loading: false,
      error: null,
      at: Date.now(),
    });
  } catch (e) {
    if (req !== inventoryReq) return;
    inventory.patch({ loading: false, error: e });
  }
}

/** Usernames only: gifts and numbers stay out of the trade screen until their
 *  own flow exists. The server answers kind 1 for every username row. */
export const isUsername = (l: any) => l && (l.kind === 1 || l.kind === 0);

export function attachedEntry(names: any[], handle: string) {
  return names.find((n) => n.username === handle && n.collectible) || null;
}

/** A name is sellable when the account owns it on the chain and it is not
 *  already listed or attached somewhere. */
export function sellable(items: any[], names: any[]) {
  return items.filter((l) => isUsername(l) && l.state === 4 && !attachedEntry(names, l.handle));
}

/* ── optimistic attach / detach ─────────────────────────────────────── */

/** A refresh that already reflects a successful write. If it does not (the
 *  chain read raced the write), the optimistic entry stays and the next market
 *  push or reconnect settles it. */
function confirmAttached(entry: any) {
  if (attachedEntry(inventory.get().names, entry.username)) return;
  inventory.patch({ names: [...inventory.get().names, entry] });
}

function confirmDetached(username: string) {
  if (!attachedEntry(inventory.get().names, username)) return;
  inventory.patch({ names: inventory.get().names.filter((n) => !(n.username === username && n.collectible)) });
}

export function sourceOfTarget(t: any): string {
  if (!t) return 'user';
  return t.kind === 0 ? 'user' : (t.kind === 2 ? 'group' : 'channel');
}

/** Shows the attachment before the chain answers; a failure puts the previous
 *  list back and rethrows so the caller can toast it. */
export async function attachName(username: string, target: any) {
  const before = inventory.get().names;
  const entry = {
    username,
    source: sourceOfTarget(target),
    peerId: target?.id || 0,
    title: target?.title || '',
    feePercent: 0,
    canSurrender: false,
    collectible: true,
    reason: '',
  };
  inventory.patch({
    names: [...before.filter((n) => !(n.username === username && n.collectible)), entry],
  });
  try {
    const r = await rpc<any>('attachUsername', {
      username,
      target: target?.kind === 0 ? 0 : 1,
      channelId: target?.kind === 0 ? 0 : (target?.id || 0),
    });
    if (r && r.ok === false) throw { code: 'CAT_USERNAME_ATTACHED' };
    // Keep the optimistic entry until the server agrees: the read can land
    // before the write is visible on the chain and would blank the row.
    loadInventory(true).then(() => confirmAttached(entry), () => {});
    return entry;
  } catch (e) {
    inventory.patch({ names: before });
    throw e;
  }
}

export async function detachName(username: string) {
  const before = inventory.get().names;
  inventory.patch({ names: before.filter((n) => !(n.username === username && n.collectible)) });
  try {
    const r = await rpc<any>('detachUsername', { username });
    if (r && r.ok === false) throw { code: 'INTERNAL_SERVER_ERROR' };
    loadInventory(true).then(() => confirmDetached(username), () => {});
  } catch (e) {
    inventory.patch({ names: before });
    throw e;
  }
}

/* ── event wiring, once for the whole page ──────────────────────────── */

function refreshAll() {
  loadMarket(true);
  loadInventory(true);
  for (const id of listings.keys()) loadListing(id, true);
}

onMarketUpdate(refreshAll);
onReconnect(refreshAll);
