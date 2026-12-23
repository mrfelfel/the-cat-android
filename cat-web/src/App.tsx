import React, { memo, useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import { getSession, rpc, isNative, emitMarketUpdate, emitReconnect, onConnection, setTabsVisible } from './bridge';
import { account, config as configStore, auth, useAccount, useAuth, useConfig } from './store';
import { featureOn, purchaseLocked } from './access';
import { recordMarketEvent, unreadCount, subscribeActivity } from './activity';
import { errorText } from './errors';
import { fa } from './data';
import Icon from './Icon';
import LottieIcon from './LottieIcon';
import { absorbPerfHint } from './perf';
import { setMyHandle } from './trade';
import { subscribeProgress, progressSnapshot, clearFailure } from './progress';
import { BusyBar } from './ui';
import {
 Home, Market, Assets, Wallet, Board, Profile, Invite, Games, Services, Ads, Premium, Listing, Activity,
} from './screens';

const TITLES: Record<string, string> = {
 home: 'کت',
 market: 'بازار',
 mystore: 'داراییهای من',
 wallet: 'کیف پول',
 board: 'برترینها',
 profile: 'پروفایل',
 invite: 'ماموریتها',
 games: 'بازیها',
 services: 'شارژ و خدمات',
 ads: 'تبلیغات',
 premium: 'پرمیوم',
 stars: 'استارز',
 listing: 'دارایی',
 activity: 'رویدادها',
};

function parseHash(): { route: string; arg: string } {
 const raw = (location.hash || '#home').replace(/^#/, '');
 if (raw.startsWith('listing/')) return { route: 'listing', arg: raw.slice('listing/'.length) };
 return { route: TITLES[raw] ? raw : 'home', arg: '' };
}

/* The app may push state/config before React mounts (onPageFinished is not
  ordered against effects), so the push handlers live at module scope. */
let pushState: ((json: any) => void) | null = null;
let pushConfig: ((json: any) => void) | null = null;
let showToast: ((msg: string) => void) | null = null;
let goRoot: (() => void) | null = null;
/* Pushes can land before the first session read resolves; replay them then. */
let pendingState: any = null;
let pendingConfig: any = null;

window.CatApplyState = (json: any) => {
 if (json && typeof json === 'object') { pendingState = json; pushState?.(json); }
};
window.CatApplyConfig = (json: any) => {
 if (json && typeof json === 'object') { pendingConfig = json; pushConfig?.(json); }
};
window.CatSetTheme = (dark: boolean) => {
 document.documentElement.dataset.t = dark ? 'dark' : 'light';
};

/* The app's own palette (window background, text, accent, divider, dialog):
  the page wears exactly what the client wears instead of a fixed Cat skin. */
const THEME_VARS: Record<string, string> = {
 bg: '--tg-bg',
 bgGray: '--tg-bg-gray',
 text: '--tg-text',
 subtext: '--tg-subtext',
 hint: '--tg-hint',
 fill: '--tg-fill',
 link: '--tg-link',
 accent: '--tg-accent',
 accentText: '--tg-accent-text',
 separator: '--tg-separator',
 bar: '--tg-bar',
 barText: '--tg-bar-text',
 dialog: '--tg-dialog',
};

function applyThemePalette(palette: any) {
 if (!palette || typeof palette !== 'object') return;
 if (typeof palette.dark === 'boolean') {
  document.documentElement.dataset.t = palette.dark ? 'dark' : 'light';
 }
 const style = document.documentElement.style;
 for (const key of Object.keys(THEME_VARS)) {
  const value = palette[key];
  if (typeof value === 'string' && value) style.setProperty(THEME_VARS[key], value);
 }
}

window.CatApplyTheme = (palette: any) => applyThemePalette(palette);
window.CatMarketUpdate = (json: any) => {
 recordMarketEvent(json);
 emitMarketUpdate();
};
window.CatGoRoot = () => goRoot?.();
window.toast = (msg: string) => showToast?.(msg);

/* Memoized once at module scope: App re-renders on toast/online/nav changes,
  but an unchanged screen with a stable ctx is skipped entirely. */
const S = {
 home: memo(Home),
 market: memo(Market),
 mystore: memo(Assets),
 wallet: memo(Wallet),
 board: memo(Board),
 profile: memo(Profile),
 invite: memo(Invite),
 games: memo(Games),
 services: memo(Services),
 ads: memo(Ads),
 premium: memo(Premium),
 listing: memo(Listing),
 activity: memo(Activity),
};

const StarsPill = memo(function StarsPill({ onOpen }: { onOpen: () => void }) {
 const s = useAccount();
 const stars = Number(s.starsBalance ?? s.balance ?? 0);
 return (
  <div className="pill glass" onClick={onOpen} style={{ cursor: 'pointer' }} role="button">
   <LottieIcon name="star" size={18} />
   <span>{fa(stars)}</span>
  </div>
 );
});

export default function App() {
 const a = useAuth();
 const [nav, setNav] = useState(parseHash());
 const route = nav.route;
 const arg = nav.arg;
 const [toastMsg, setToastMsg] = useState<string | null>(null);
 const toastTimer = useRef<any>(null);
 const [online, setOnline] = useState(true);
 const [unread, setUnread] = useState(0);
 const cfg = useConfig();
 const marketOn = featureOn(cfg, 'market', true);
 const starsOn = featureOn(cfg, 'stars', true) && !purchaseLocked(cfg, 'stars');
 const walletOn = !(cfg && cfg.hideWallet === true);

 useEffect(() => {
  const onHash = () => setNav(parseHash());
  addEventListener('hashchange', onHash);
  if (!isNative()) {
   document.documentElement.dataset.t =
    matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark';
  }
  // A session read that never settles is a page stuck on its boot skeleton,
  // which is the "spins and nothing comes" report. Inside the app the answer
  // is a synchronous bridge call, so this covers the one case that can hang:
  // outside the app, a fetch to a server that is not answering.
  let gaveUp = false;
  const giveUp = window.setTimeout(() => {
   if (!auth.get().ready) {
    gaveUp = true;
    auth.set({ ready: true, authed: false, error: null });
   }
  }, 12000);
  getSession()
   .then((s) => {
    if (gaveUp) return;
    // A native push may have landed while this read was in flight; the push
    // is fresher, so it wins over the session snapshot.
    const state = { ...(s.state || {}), ...account.get(), ...(pendingState || {}) };
    absorbPerfHint((state as any).perf);
    account.set(state);
    const cfg = pendingConfig || s.config;
    if (cfg && cfg.theme) applyThemePalette(cfg.theme);
    configStore.set(cfg || null);
    auth.set({ ready: true, authed: true, error: null });
   })
   .catch((e) => {
    if (gaveUp) return;
    auth.set({ ready: true, authed: false, error: String(e?.message || e) });
   });
  return () => {
   window.clearTimeout(giveUp);
   removeEventListener('hashchange', onHash);
  };
 }, []);

 useEffect(() => {
  let wasOnline = navigator.onLine !== false;
  const apply = (v: boolean) => {
   setOnline(v);
   if (v && !wasOnline) emitReconnect();
   wasOnline = v;
  };
  const up = () => apply(true);
  const down = () => apply(false);
  addEventListener('online', up);
  addEventListener('offline', down);
  const offBridge = onConnection((v) => apply(v && navigator.onLine !== false));
  const sync = () => setUnread(unreadCount());
  sync();
  const offActivity = subscribeActivity(sync);
  return () => {
   removeEventListener('online', up);
   removeEventListener('offline', down);
   offBridge();
   offActivity();
  };
 }, []);

 useEffect(() => {
  pushState = (json) => {
   absorbPerfHint(json && json.perf);
   const prev = account.get();
   account.set({
    ...prev,
    ...json,
    starsBalance: Number(json.balance ?? prev.starsBalance ?? 0),
    // A nanoton count, past 2^53: keep the string the server sent and let
    // tomo()/tomanOf() do exact integer math. Number() here was what made
    // the printed balance differ from the wallet's own number.
    walletBalance: json.walletBalance ?? prev.walletBalance ?? 0,
    walletHeld: json.held ?? prev.walletHeld ?? 0,
   });
   if (!auth.get().authed) {
    auth.set({ ready: true, authed: true, error: null });
   }
  };
  pushConfig = (json) => {
   if (json && json.theme) applyThemePalette(json.theme);
   configStore.set(json);
  };
  showToast = (msg) => {
   setToastMsg(msg);
   window.clearTimeout(toastTimer.current);
   toastTimer.current = window.setTimeout(() => setToastMsg(null), 2600);
  };
  goRoot = () => { location.hash = 'home'; setNav(parseHash()); };
  return () => { pushState = pushConfig = showToast = goRoot = null; };
 }, []);

 // Only home keeps the app's floating tab bar. An inner screen owns the full
 // height: the bar is drawn outside the WebView, so the page has to ask.
 useEffect(() => {
  setTabsVisible(route === 'home');
 }, [route]);

 useEffect(() => {
  if (!a.authed || !walletOn) return;
  const t = setInterval(() => {
   rpc('wallet').then((w: any) => {
    const prev = account.get();
    account.set({ ...prev, walletBalance: w.balance, walletHeld: w.held, walletAddress: w.address });
   }).catch(() => {});
  }, 30000);
  return () => clearInterval(t);
 }, [a.authed, walletOn]);

 // The native shell keeps its own placeholder until the page has something
 // real to show. It fires once the session resolves — authed or not: a page
 // that gave up on the session still has its own screen to paint, and leaving
 // the shell waiting is the spinner-with-no-content state.
 useEffect(() => {
  if (!isNative() || !a.ready) return;
  const id = requestAnimationFrame(() => {
   const w: any = window;
   if (w.CatNative && typeof w.CatNative.ready === 'function') w.CatNative.ready();
  });
  return () => cancelAnimationFrame(id);
 }, [a.ready]);

 // A bid draws its own optimistic row, and that row needs the account's
 // handle to know it is the user's.
 useEffect(() => {
  if (a.authed) setMyHandle(String(account.get().username || ''));
 }, [a.authed]);

 // A write that failed after the screen that started it navigated away has
 // nobody left to toast it; the strip's own failure slot reports it instead.
 const progress = useSyncExternalStore(subscribeProgress, progressSnapshot, progressSnapshot);
 useEffect(() => {
  if (progress.failure && !progress.count) {
   const code = progress.failure.code;
   showToast?.(errorText(code ? { code, message: progress.failure.message } : progress.failure.message));
   clearFailure();
  }
 }, [progress.failure, progress.count]);

 const navigate = useCallback((r: string) => { location.hash = r; setNav(parseHash()); }, []);

 const toast = useCallback((msg: string) => { showToast?.(msg); }, []);
 const openStars = useCallback(() => navigate('stars'), [navigate]);

 const reloadConfig = useCallback(async () => {
  try {
   const cfg = await rpc('homeConfig');
   if (cfg && typeof cfg === 'object' && Object.keys(cfg).length) {
    configStore.set(cfg);
   } else {
    toast('چیدمان هنوز از سرور نیامده');
   }
  } catch (e) {
   toast(errorText(e));
  }
 }, [toast]);

 const ctx = useMemo(() => ({ navigate, toast, reloadConfig }), [navigate, toast, reloadConfig]);

 // Every hook must run before these early returns, or the hook count changes
 // when the session arrives (React #310) and the whole page unmounts.
 if (a.error) {
  // Inside the app the native shell owns the loading/error surface; showing
  // this banner in the page is the "broken page" the user should never see.
  return isNative() ? <div className="load" /> : <div className="load">خطا در اتصال: {errorText(a.error)}</div>;
 }
 if (!a.ready) return <div className="load">در حال اتصال…</div>;

 if (!a.authed) {
  const loginUrl = location.port === '5174' ? '/login' : `${location.protocol}//${location.hostname}:5174/login`;
  return (
   <div className="hc" style={{ marginTop: 80 }}>
    <div className="lb">برای دیدن نسخهٔ توسعه باید وارد شوی</div>
    <div className="h2" style={{ fontSize: 24, marginTop: 12 }}>کت</div>
    <a className="b p" style={{ textDecoration: 'none', marginTop: 18, display: 'inline-flex' }} href={loginUrl}>ورود با شماره</a>
    <div className="note">این صفحه مستقیم به سرور واقعی کت وصل میشود.</div>
   </div>
  );
 }

 const goBack = () => {
  if (route === 'listing') { navigate('market'); return; }
  if (route !== 'home') { navigate('home'); return; }
  // Home has no in-page back; the app's own back handling owns that press.
 };

 let screen: React.ReactNode;
 switch (route) {
  case 'market': screen = <S.market {...ctx} />; break;
  case 'mystore': screen = <S.mystore {...ctx} />; break;
  case 'wallet': screen = <S.wallet {...ctx} />; break;
  case 'board': screen = <S.board {...ctx} />; break;
  case 'profile': screen = <S.profile {...ctx} />; break;
  case 'invite': screen = <S.invite {...ctx} />; break;
  case 'games': screen = <S.games {...ctx} />; break;
  case 'services': screen = <S.services {...ctx} />; break;
  case 'ads': screen = <S.ads {...ctx} />; break;
  case 'premium':
  case 'stars': screen = <S.premium {...ctx} />; break;
  case 'listing': screen = <S.listing {...ctx} id={Number(arg)} />; break;
  case 'activity': screen = <S.activity {...ctx} />; break;
  default: screen = <S.home {...ctx} />;
 }

 return (
  <div>
   <header>
    <div className="hs">
     {route !== 'home' && (
      <button className="ib glass" aria-label="بازگشت" onClick={goBack}>
       <Icon name="back" />
      </button>
     )}
    </div>
    <h1>{TITLES[route] || 'کت'}</h1>
    <div className="hs e">
     {marketOn && (
      <button className="ib glass bell" aria-label="رویدادهای بازار" onClick={() => navigate('activity')}>
       <Icon name="bell" />
       {unread > 0 ? <span className="bdot">{unread > 9 ? '۹+' : fa(unread)}</span> : null}
      </button>
     )}
     {starsOn ? <StarsPill onOpen={openStars} /> : null}
    </div>
   </header>
   {!online && <div className="offline">اینترنت قطع است؛ بعضی بخشها در دسترس نیستند</div>}
   <BusyBar label={progress.label} count={progress.count} elapsed={progress.elapsed} />
   <main id="app" key={route + '/' + arg}>{screen}</main>
   <div id="toast" className={(toastMsg ? 's' : '') + (route === 'home' ? ' above' : '')}>{toastMsg}</div>
  </div>
 );
}
