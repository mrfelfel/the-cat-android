/* Bridge to Cat data.
 *
 * Two transports, one surface:
 *  - inside the app: `window.CatNative.catCall(id, method, argsJson)` and the
 *    answer comes back as `window.CatResult(id, ok, json)`;
 *  - standalone (local harness): request/response over `/rpc`, session from
 *    `/api/session`.
 * Screens only ever call `rpc()`/`getSession()`; nothing below leaks into UI.
 */

import { recordMarketEvent } from './activity';

export type SessionState = {
  id?: number;
  name?: string;
  username?: string;
  balance?: number;
  held?: number;
  score?: number;
  starsBalance?: number;
  wins?: number;
  level?: number;
  photo?: string;
  walletAddress?: string;
  walletBalance?: number | string;
  walletHeld?: number | string;
};

export type Session = {
  authed: boolean;
  state: SessionState;
  config: any;
};

type CatNative = {
  state(): string;
  config(): string | null;
  catCall(id: number, method: string, argsJson: string): void;
  sheet(open: boolean): void;
  tabs?(visible: boolean): void;
  ready?(): void;
  openLink(url: string): void;
  openUrl?(url: string): void;
  share?(text: string): void;
  buyStars?(count: number): void;
  buyPremium?(plan: string): void;
  openProfile?(userId: number): void;
  openMiniApp?(bot: string, startParam?: string): void;
  openBot?(username: string): void;
};

declare global {
  interface Window {
    CatNative?: CatNative;
    CatResult?: (id: number, ok: boolean, json: string) => void;
    CatApplyState?: (json: any) => void;
    CatApplyConfig?: (json: any) => void;
    CatApplyTheme?: (palette: any) => void;
    CatSetTheme?: (dark: boolean) => void;
    CatMarketUpdate?: (json: any) => void;
    CatGoRoot?: () => void;
    CatDismissSheet?: () => boolean;
    toast?: (msg: string) => void;
  }
}

export const isNative = (): boolean =>
  typeof window !== 'undefined' && !!window.CatNative && typeof window.CatNative.catCall === 'function';

let connectionListener: ((up: boolean) => void) | null = null;

export function isOnline(): boolean {
  return typeof navigator === 'undefined' || navigator.onLine !== false;
}

export function onConnection(cb: (up: boolean) => void): () => void {
  connectionListener = cb;
  cb(isOnline());
  return () => { connectionListener = null; };
}

function notifyConnection(up: boolean) {
  connectionListener?.(up);
}

/* ── pending calls (both transports) ────────────────────────────────── */

type Pending = { resolve: (v: any) => void; reject: (e: any) => void; timer: any };
const pending = new Map<number, Pending>();
let seq = 0;

function settle(id: number, ok: boolean, raw: string) {
  const p = pending.get(id);
  if (!p) return;
  pending.delete(id);
  clearTimeout(p.timer);
  let payload: any = {};
  try { payload = JSON.parse(raw || '{}'); } catch { /* keep {} */ }
  // A native answer that claims success but carries no object would resolve a
  // promise with undefined, and the caller's `res.foo` then throws inside its
  // own render. Treat "ok but empty" as a failure with a code the UI knows.
  if (ok && (payload === null || typeof payload !== 'object')) {
    p.reject({ code: 'EMPTY_RESULT', message: 'پاسخ سرور خالی بود' });
    return;
  }
  if (ok) p.resolve(payload);
  else p.reject(payload && typeof payload === 'object' ? payload : { code: 'BRIDGE_ERROR', message: 'پاسخ سرور خوانده نشد' });
}

if (typeof window !== 'undefined' && window.CatNative) {
  window.CatResult = (id, ok, json) => settle(id, ok, json);
}

/**
 * Call arguments as JSON.
 *
 * Amounts travel as BigInt: `JSON.stringify` throws on one, so they go out as
 * a decimal string, which is also the only form that keeps a nanoton count past
 * 2^53 exact all the way to the server.
 */
function jsonArgs(args: any): string {
  return JSON.stringify(args || {}, (_k, v) => (typeof v === 'bigint' ? v.toString() : v));
}

function requestNative<T>(method: string, args: any, timeoutMs: number): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const id = ++seq;
    const timer = setTimeout(() => {
      pending.delete(id);
      reject({ code: 'TIMEOUT', message: 'پاسخی از سرور نیامد' });
    }, timeoutMs);
    pending.set(id, { resolve, reject, timer });
    try {
      window.CatNative!.catCall(id, method, jsonArgs(args));
    } catch (e) {
      pending.delete(id);
      clearTimeout(timer);
      reject({ code: 'BRIDGE_ERROR', message: 'ارتباط با اپ برقرار نشد' });
    }
  });
}

/* ── standalone WebSocket transport ─────────────────────────────────── */

let ws: WebSocket | null = null;
const queue: string[] = [];

function connect(): WebSocket {
  if (ws && (ws.readyState === 0 || ws.readyState === 1)) return ws;
  const proto = location.protocol === 'https:' ? 'wss' : 'ws';
  ws = new WebSocket(`${proto}://${location.host}/rpc`);
  ws.onopen = () => {
    while (queue.length) ws!.send(queue.shift()!);
    notifyConnection(true);
  };
  ws.onmessage = (event) => {
    let msg: any;
    try { msg = JSON.parse(event.data); } catch { return; }
    if (msg && msg.push === 'market') {
      recordMarketEvent(msg.data);
      emitMarketUpdate();
      return;
    }
    settle(msg.id, !!msg.ok, msg.json);
  };
  ws.onclose = () => {
    ws = null;
    notifyConnection(false);
    for (const [id, p] of pending) {
      clearTimeout(p.timer);
      p.reject({ code: 'DISCONNECTED', message: 'ارتباط با پل قطع شد' });
      pending.delete(id);
    }
  };
  return ws;
}

function requestWs<T>(method: string, args: any, timeoutMs: number): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const id = ++seq;
    const timer = setTimeout(() => {
      pending.delete(id);
      reject({ code: 'TIMEOUT', message: 'پاسخی از سرور نیامد' });
    }, timeoutMs);
    pending.set(id, { resolve, reject, timer });
    const raw = JSON.stringify({ id, method, args: jsonArgs(args) });
    const socket = connect();
    if (socket.readyState === 1) socket.send(raw);
    else queue.push(raw);
  });
}

export function rpc<T = any>(method: string, args: any = {}, timeoutMs = 20000): Promise<T> {
  return isNative()
    ? requestNative<T>(method, args, timeoutMs)
    : requestWs<T>(method, args, timeoutMs);
}

/* ── session ────────────────────────────────────────────────────────── */

function parseJson(raw: any): any {
  if (raw == null || raw === '') return null;
  if (typeof raw === 'object') return raw;
  try { return JSON.parse(raw); } catch { return null; }
}

export async function getSession(): Promise<Session> {
  if (isNative()) {
    const rawState = parseJson(window.CatNative!.state()) || {};
    return {
      authed: true,
      config: parseJson(window.CatNative!.config()),
      state: {
        ...rawState,
        starsBalance: Number(rawState.balance || 0),
        // Kept as the server sent them: nanoton counts are past 2^53, and a
        // Number() here silently rounded the balance the page then printed.
        walletBalance: rawState.walletBalance ?? 0,
        walletHeld: rawState.walletHeld ?? rawState.held ?? 0,
      },
    };
  }
  const res = await fetch('./api/session', { cache: 'no-store' });
  if (!res.ok) throw new Error('session ' + res.status);
  return res.json();
}

/* ── native-only actions ────────────────────────────────────────────── */

/** Bot mini app in the app's own sheet; false when the bridge is older. */
export function openMiniApp(bot: string, startParam = ''): boolean {
  const b = String(bot || '').replace(/^@/, '').trim();
  const fn = window.CatNative?.openMiniApp;
  if (!b || typeof fn !== 'function') return false;
  try { fn.call(window.CatNative, b, startParam); return true; } catch { return false; }
}

/** Bot chat inside the app (its mini app is one tap away). */
export function openBot(username: string): boolean {
  const u = String(username || '').replace(/^@/, '').trim();
  const fn = window.CatNative?.openBot;
  if (!u || typeof fn !== 'function') return false;
  try { fn.call(window.CatNative, u); return true; } catch { return false; }
}

/** Native profile screen; before this build there is nothing to open. */
export function openProfile(userId: number) {
  const id = Number(userId) || 0;
  if (!id) return;
  try { window.CatNative?.openProfile?.(id); } catch { /* outside the app */ }
}

export function markSheet(open: boolean) {
  try { window.CatNative?.sheet?.(open); } catch { /* outside the app */ }
}

/** The floating main tab bar is app chrome: inner screens ask it away. */
export function setTabsVisible(visible: boolean) {
  try { window.CatNative?.tabs?.(visible); } catch { /* outside the app */ }
}

let sheetCloser: (() => boolean) | null = null;

export function setSheetCloser(fn: (() => boolean) | null) {
  sheetCloser = fn;
}

if (typeof window !== 'undefined' && isNative()) {
  window.CatDismissSheet = () => {
    if (sheetCloser && sheetCloser()) return true;
    const ov = document.getElementById('ov');
    if (ov) { ov.classList.remove('s'); return true; }
    return false;
  };
}

export function openLink(url: string) {
  if (!url) return;
  const u = url.trim();
  if (isNative()) {
    if (u.startsWith('cat://') || u.startsWith('cr0.ir') || u.startsWith('@')) {
      window.CatNative!.openLink(u.startsWith('@') ? u.slice(1) : u);
      return;
    }
    if (/^https?:\/\//i.test(u) && window.CatNative!.openUrl) {
      window.CatNative!.openUrl(u);
      return;
    }
  }
  if (u.startsWith('cat://')) return;
  window.open(/^https?:\/\//i.test(u) ? u : 'https://' + u, '_blank', 'noopener');
}

/** System share sheet (SMS, messengers, copy). False outside the app. */
export function shareText(text: string): boolean {
  const t = String(text || '');
  const fn = window.CatNative?.share;
  if (!t || typeof fn !== 'function') return false;
  try { fn.call(window.CatNative, t); return true; } catch { return false; }
}

export function buyStars(count: number) {
  if (isNative() && window.CatNative!.buyStars) window.CatNative!.buyStars(count);
}

export function buyPremium(plan: string) {
  if (isNative() && window.CatNative!.buyPremium) window.CatNative!.buyPremium(plan);
}

const MARKET_EVENT = 'catmarket';
const RECONNECT_EVENT = 'cat-online';

export function emitReconnect() {
  window.dispatchEvent(new Event(RECONNECT_EVENT));
}

export function onReconnect(cb: () => void): () => void {
  window.addEventListener(RECONNECT_EVENT, cb);
  return () => window.removeEventListener(RECONNECT_EVENT, cb);
}

export function emitMarketUpdate() {
  window.dispatchEvent(new Event(MARKET_EVENT));
}

export function onMarketUpdate(cb: () => void): () => void {
  window.addEventListener(MARKET_EVENT, cb);
  return () => window.removeEventListener(MARKET_EVENT, cb);
}
