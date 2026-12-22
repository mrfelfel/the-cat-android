import React, { useEffect, useId, useRef, useState } from 'react';
import { rpc, openLink, openProfile, openMiniApp, openBot, onMarketUpdate, onReconnect, buyStars, buyPremium, isNative, shareText } from './bridge';
import { fa, toman, tomo, tomanOf, nanoOf, parseNum, mediaUrl, SORTS, STATE_LABEL, KIND_LABEL } from './data';
import { readApplied, writeApplied, clearApplied, isEntryHidden, hideEntry, showEntry, normalizeCode, validCode } from './invite';
import { featureOn, purchaseLocked } from './access';
import { marketEvents, marketEventLabel, markActivitySeen, clearActivity, subscribeActivity } from './activity';
import { readCache, writeCache } from './cache';
import { errorText, errorCode } from './errors';
import { Sheet, ErrorBox, Empty, CopyButton, copyText, ConfirmTx } from './ui';
import Icon from './Icon';
import { useAccount, useConfig } from './store';
import LottieIcon from './LottieIcon';

type Ctx = {
  navigate: (route: string) => void;
  toast: (msg: string) => void;
  reloadConfig?: () => void;
};

/* Navigation is app chrome, not server content: without it the page would be
   unusable while appConfig is missing. A server `tiles` section overrides it. */
const NAV_TILES = [
  { route: 'market', label: 'بازار', icon: 'shop' },
  { route: 'board', label: 'برترین‌ها', icon: 'trophy' },
  { route: 'invite', label: 'ماموریت‌ها', icon: 'gift' },
  { route: 'wallet', label: 'کیف پول', icon: 'wallet' },
  { route: 'services', label: 'شارژ', icon: 'bolt' },
  { route: 'games', label: 'بازی‌ها', icon: 'game' },
  { route: 'profile', label: 'پروفایل', icon: 'users' },
];

/** Server decides what a game opens: webapp/url in the browser, miniapp in the app. */
function gameHref(g: any): string {
  if (!g) return '';
  if (g.type === 'miniapp') {
    const bot = String(g.bot || g.username || g.app || '').replace(/^@/, '');
    if (bot) return 'cat://miniapp/' + bot + (g.payload ? '?startapp=' + encodeURIComponent(g.payload) : '');
  }
  return String(g.url || g.link || '');
}

function Card({ children, className = '', style, ...rest }: any) {
  return <div className={'glass ' + className} style={style} {...rest}>{children}</div>;
}

/** Where a name can be attached: the account first, then channels and groups.
 *  One picker instead of a button per target — an account can own a hundred. */
function TargetSelect({ targets, value, onChange, disabled }: {
  targets: any[];
  value: string;
  onChange: (v: string) => void;
  disabled?: boolean;
}) {
  const list = targets.slice().sort((a, b) =>
    (a.kind - b.kind) ||
    String(a.title || a.username || '').localeCompare(String(b.title || b.username || ''), 'fa'));
  return (
    <div className="selwrap">
      <select className="in" value={value} disabled={disabled}
              onChange={(e) => onChange(e.target.value)}>
        <option value="">انتخاب مقصد…</option>
        {list.map((t) => (
          <option key={t.kind + ':' + t.id} value={t.kind + ':' + t.id}>
            {t.kind === 0 ? 'حساب من' : (t.title || (t.username ? '@' + t.username : 'کانال/گروه'))}
          </option>
        ))}
      </select>
    </div>
  );
}

function targetOf(targets: any[], key: string): any {
  return targets.find((t) => t.kind + ':' + t.id === key) || null;
}

/** Renders rows in chunks as the sentinel nears the viewport, so a 100-row
 *  list never builds 100 DOM subtrees before the first paint. */
export function Chunked<T>({ items, render, step = 12 }: {
  items: T[];
  render: (item: T, index: number) => React.ReactNode;
  step?: number;
}) {
  const [n, setN] = useState(step);
  const sentinel = useRef<HTMLDivElement>(null);
  useEffect(() => { setN(step); /* new list */ }, [items.length]);
  useEffect(() => {
    const el = sentinel.current;
    if (!el || typeof IntersectionObserver !== 'function') { setN(items.length); return; }
    const io = new IntersectionObserver((entries) => {
      if (entries.some((e) => e.isIntersecting)) setN((v) => Math.min(items.length, v + step));
    }, { rootMargin: '400px' });
    io.observe(el);
    return () => io.disconnect();
  }, [items.length, n, step]);
  return (
    <>
      {items.slice(0, n).map(render)}
      {n < items.length ? <div ref={sentinel} style={{ height: 1 }} /> : null}
    </>
  );
}

export function Skeleton({ h = 72, style }: { h?: number; style?: React.CSSProperties }) {
  return <div className="shimmer" style={{ height: h, ...style }} />;
}

export function Field({ label, hint, children }: { label: string; hint?: string; children: React.ReactNode }) {
  return (
    <div className="field">
      <label>{label}</label>
      {children}
      {hint ? <div className="hint">{hint}</div> : null}
    </div>
  );
}

const AV_CACHE = new Map<number, string | null>();

const AV_COLORS = ['#e17076', '#7bc862', '#e5ca77', '#65aadd', '#a695e7', '#ee7aae', '#6ec9cb', '#faa774'];

/** Telegram-style stable color from the name. */
function avatarColor(name?: string): string {
  const s = String(name || '?');
  let hash = 0;
  for (let i = 0; i < s.length; i++) hash = (hash * 31 + s.charCodeAt(i)) >>> 0;
  return AV_COLORS[hash % AV_COLORS.length];
}

export function Avatar({ id, name, size = 44, src }: { id?: number; name?: string; size?: number; src?: string }) {
  const [photo, setPhoto] = useState<string | null>(src || (id && AV_CACHE.has(id) ? AV_CACHE.get(id)! : null));
  useEffect(() => {
    if (src) { setPhoto(src); return; }
    if (!id) return;
    if (AV_CACHE.has(id)) { setPhoto(AV_CACHE.get(id)!); return; }
    let alive = true;
    rpc('avatar', { userId: id })
      .then((r) => { if (!alive) return; const v = r.dataUrl || null; AV_CACHE.set(id, v); setPhoto(v); })
      .catch(() => { AV_CACHE.set(id, null); });
    return () => { alive = false; };
  }, [id, src]);
  if (photo) return <img className="av" src={photo} alt="" style={{ width: size, height: size, objectFit: 'cover' }} />;
  return (
    <div className="av" style={{
      width: size, height: size, fontSize: Math.round(size * 0.4),
      background: avatarColor(name), color: '#fff', boxShadow: 'none',
    }}>{(name || '?').slice(0, 1).toUpperCase()}</div>
  );
}

/* ── home ─────────────────────────────────────────────────────────── */

export function Home(ctx: Ctx) {
  const state = useAccount();
  const config = useConfig();
  // Store and brand builds have no Tomo/TON wallet; the middle tile and the
  // wallet card become Stars + premium subscription instead.
  const hideWallet = !!(config && config.hideWallet === true);
  const { navigate, reloadConfig } = ctx;
  const [wallet, setWallet] = useState<any>(() => readCache('wallet'));
  const [profile, setProfile] = useState<any>(() => readCache('appProfile:0'));
  const [top, setTop] = useState<any[]>(() => readCache('home:top') || []);
  const [topLoading, setTopLoading] = useState(() => !readCache('home:top'));
  const [tick, setTick] = useState(0);

  useEffect(() => {
    if (!hideWallet) {
      rpc('wallet').then((w) => { setWallet(w); writeCache('wallet', w); }).catch(() => {});
    }
    rpc('appProfile', { userId: 0 }).then((p) => { setProfile(p); writeCache('appProfile:0', p); }).catch(() => {});
    if (!featureOn(config, 'board', true)) {
      setTop([]);
      setTopLoading(false);
      return;
    }
    rpc('leaderboard', { kind: 2, limit: 3 })
      .then(async (r) => {
        const entries = r.entries || [];
        if (!entries.length) { setTop([]); writeCache('home:top', []); return; }
        let list: any[];
        try {
          const u = await rpc('getUsers', { ids: entries.map((e: any) => e.userId) });
          const map: Record<number, any> = {};
          for (const x of u.users || []) map[x.id] = x;
          list = entries.map((e: any) => ({ ...e, name: map[e.userId]?.name || '#' + e.userId }));
        } catch {
          list = entries.map((e: any) => ({ ...e, name: '#' + e.userId }));
        }
        setTop(list);
        writeCache('home:top', list);
      })
      .catch(() => setTop([]))
      .finally(() => setTopLoading(false));
  }, [tick, hideWallet, config]);

  useEffect(() => onReconnect(() => setTick((v) => v + 1)), []);
  useEffect(() => onMarketUpdate(() => setTick((v) => v + 1)), []);

  // Server images are absolute https URLs, or paths relative to this base.
  const assetsBase = config && (config.assetsBase || config.assets_base);
  const sections = ((config && config.sections) || []).filter((s: any) => s.on !== false);
  const serverTiles = sections.find((s: any) => s.t === 'tiles');
  const games = ((config && config.games) || []).filter((g: any) => g.on !== false);
  const charge = ((config && config.charge) || []).filter((c: any) => c.on !== false);
  const invite = config && config.invite;
  const premiumOn = featureOn(config, 'premium', true) && !purchaseLocked(config, 'premium');
  const starsOn = featureOn(config, 'stars', true) && !purchaseLocked(config, 'stars');
  const hasPremium = (premiumOn || starsOn)
    && !!(config && (config.premium || config.premiumPlans || config.stars || config.starPacks));
  const stars = profile?.starsBalance ?? state.starsBalance ?? state.balance ?? 0;
  const score = profile?.score ?? state.score ?? 0;
  const walletBalance = wallet?.balance ?? state.walletBalance ?? 0;
  const held = wallet?.held ?? state.walletHeld ?? 0;

  const open = (item: any) => {
    if (!item) return;
    if (item.route) return navigate(item.route);
    const listingId = item.listingId ?? item.listing_id;
    if (listingId) return navigate('listing/' + listingId);
    if (item.link || item.url) openLink(item.link || item.url);
  };

  const seenRoutes = new Set<string>();
  // The server's tile list wins, but only for the routes it actually names. A
  // server config that omits wallet/services/profile (it happens: the published
  // default listed only the first four) used to delete those destinations from
  // home entirely, which reads as "my inventory and profile are gone". Any
  // destination the build itself ships stays reachable; a server that wants one
  // hidden sets that route `on:false` in its own items.
  const serverRoutes = new Set<string>();
  for (const it of (serverTiles && serverTiles.items) || []) {
    if (it && it.route) serverRoutes.add(it.route);
  }
  const missingDefaults = NAV_TILES.filter((t) => !serverRoutes.has(t.route));
  const tiles = ((serverTiles && serverTiles.items ? serverTiles.items : NAV_TILES) as any[])
    .concat(serverTiles && serverTiles.items ? missingDefaults : [])
    .filter((i: any) => i.on !== false)
    .map((i: any) => (hideWallet && i.route === 'wallet')
      ? { ...i, route: 'premium', label: 'استارز و اشتراک', icon: 'crown' }
      : i)
    .filter((i: any) => {
      if (i.route === 'market' || i.route === 'mystore') return featureOn(config, 'market', true);
      if (i.route === 'board') return featureOn(config, 'board', true);
      if (i.route === 'invite') return featureOn(config, 'invite', true);
      if (i.route === 'services' || i.route === 'charge') return featureOn(config, 'charge', true);
      if (i.route === 'games') return featureOn(config, 'games', true);
      if (i.route === 'premium' || i.route === 'stars') return premiumOn || starsOn;
      return true;
    })
    .filter((i: any) => {
      if (!i.route) return true;
      if (seenRoutes.has(i.route)) return false;
      seenRoutes.add(i.route);
      return true;
    });

  const renderSection = (sec: any, idx: number) => {
    if (sec.on === false) return null;
    if (sec.t === 'featured' && sec.kind === 'auction' && !featureOn(config, 'market', true)) return null;
    if (sec.t === 'car') {
      if (sec.id === 'groups' && !featureOn(config, 'groups', true)) return null;
      if (sec.id === 'near' && !featureOn(config, 'near', true)) return null;
      if (sec.id === 'ads' && !featureOn(config, 'market', true)) return null;
    }
    switch (sec.t) {
      case 'wallet':
        return null; // account card below is always shown
      case 'tiles':
        return null; // rendered once above, server items if present
      case 'banner':
        return (
          <div key={idx}>
            {(sec.items || []).filter((b: any) => b.on !== false && mediaUrl(b.image, assetsBase)).map((b: any, i: number) => (
              <a key={i} className="banner" onClick={() => open(b)}>
                <img src={mediaUrl(b.image, assetsBase)} loading="lazy" decoding="async" alt=""
                     onError={(e) => { e.currentTarget.style.visibility = 'hidden'; }} />
                {b.badge ? <span className="bd">{b.badge}</span> : null}
                {(b.title || b.sub) ? (
                  <div className="ov">
                    {b.title ? <div className="tt">{b.title}</div> : null}
                    {b.sub ? <div className="sb">{b.sub}</div> : null}
                  </div>
                ) : null}
              </a>
            ))}
          </div>
        );
      case 'featured': {
        const kind = sec.kind === 'auction' ? 'auction' : 'account';
        return (
          <div key={idx}>
            {sec.title ? <div className="sec" style={{ margin: '18px 16px 8px' }}>{sec.title}</div> : null}
            <div className="car">
              {(sec.items || []).filter((i: any) => i.on !== false).map((it: any, i: number) => (
                <Card key={i} className="sg" onClick={() => open(it)}>
                  {mediaUrl(it.image, assetsBase) ? (
                    <img src={mediaUrl(it.image, assetsBase)} alt="" loading="lazy" decoding="async"
                         onError={(e) => { e.currentTarget.style.visibility = 'hidden'; }}
                         style={{ width: '100%', height: 84, objectFit: 'cover', borderRadius: 12, marginBottom: 8 }} />
                  ) : null}
                  <div className="tt">{it.title || (it.listingId ? '#' + it.listingId : '')}</div>
                  <div className="sb">{it.sub || (kind === 'auction' ? 'حراج' : '')}</div>
                  <div className="bd" style={{ marginTop: 8, display: 'inline-block' }}>
                    {it.badge || (kind === 'auction' ? 'حراج' : 'پیشنهاد ویژه')}
                  </div>
                </Card>
              ))}
            </div>
          </div>
        );
      }
      case 'car':
        return (
          <div key={idx}>
            {sec.title ? <div className="sec" style={{ margin: '18px 16px 8px' }}>{sec.title}</div> : null}
            <div className="car">
              {(sec.items || []).filter((i: any) => i.on !== false).map((it: any, i: number) => (
                <Card key={i} className="sg" onClick={() => open(it)}>
                  <div className="tt">{it.title || (it.listingId ? '#' + it.listingId : '')}</div>
                  <div className="sb">{it.sub || ''}</div>
                  {it.badge ? <div className="bd o" style={{ marginTop: 8, display: 'inline-block' }}>{it.badge}</div> : null}
                </Card>
              ))}
            </div>
          </div>
        );
      case 'list':
        return (
          <div key={idx}>
            {(sec.items || []).filter((i: any) => i.on !== false).map((it: any, i: number) => (
              <Card key={i} className="row" onClick={() => open(it)}>
                <i className="tc"><Icon name={it.icon || 'star'} /></i>
                <div className="tx"><div className="tt">{it.title}</div><div className="sb">{it.sub}</div></div>
              </Card>
            ))}
          </div>
        );
      default:
        return null;
    }
  };

  return (
    <div>
      <Card className="wl">
        <Avatar id={Number(state.id) || 0} name={state.name} size={56} src={state.photo} />
        <div className="tx">
          <div className="tt">{state.name || 'کاربر کت'}</div>
          <div className="sb" style={{ direction: 'ltr', textAlign: 'start' }}>
            {state.username ? '@' + state.username : 'بدون یوزرنیم'}
          </div>
        </div>
        <div className="wlv">
          <div className="wlx">
            <b style={{ display: 'flex', alignItems: 'center', gap: 4, justifyContent: 'center' }}>
              <LottieIcon name="star" size={16} />{fa(stars)}
            </b>
            <span>ستاره</span>
          </div>
          <div className="wlx"><b>{fa(score)}</b><span>امتیاز</span></div>
        </div>
      </Card>

      <div className="qg">
        {tiles.map((i: any, idx: number) => (
          <a key={(i.route || i.label || 'tile') + ':' + idx} className="qi glass"
             onClick={() => { if (i.route) navigate(i.route); else if (i.link) openLink(i.link); }}>
            <i className="tc"><Icon name={i.icon} /></i>
            <span>{i.label}</span>
          </a>
        ))}
      </div>

      {hideWallet ? (
        (premiumOn || starsOn) ? (
          <Card className="wl" style={{ cursor: 'pointer', marginTop: 10 }} onClick={() => navigate('premium')}>
            <LottieIcon name="star" size={34} />
            <div className="tx">
              <div className="tt">استارز و اشتراک</div>
              <div className="sb">خرید استارز و پرمیوم از داخل اپ</div>
            </div>
            <Icon name="chev" size={18} />
          </Card>
        ) : null
      ) : (
        <Card className="wl" style={{ cursor: 'pointer', marginTop: 10 }} onClick={() => navigate('wallet')}>
          <LottieIcon name="wallet" size={34} />
          <div className="tx">
            {/* One number, one label. The pair of full amounts plus the ≈
                conversion rendered at the title size and overflowed the card
                on a phone, which is the "کیف پول انقدر بزرگه" report. */}
            <div className="tt" style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <LottieIcon name="tomo" size={16} />{tomo(walletBalance)}
            </div>
            <div className="sb">{held ? tomo(held) + ' در گرو' : 'کیف پول تومو'}</div>
          </div>
          <Icon name="chev" size={18} />
        </Card>
      )}

      {featureOn(config, 'board', true) && (topLoading ? (
        <div style={{ marginTop: 16 }}>
          <Skeleton h={18} style={{ width: 120, margin: '0 16px 10px' }} />
          <div style={{ display: 'flex', gap: 10, padding: '0 16px' }}>
            <Skeleton h={96} style={{ width: 140 }} />
            <Skeleton h={96} style={{ width: 140 }} />
            <Skeleton h={96} style={{ width: 140 }} />
          </div>
        </div>
      ) : top.length > 0 ? (
        <div>
          <div className="sec" style={{ margin: '18px 16px 8px' }}>برترین‌ها</div>
          <div className="car">
            {top.map((e) => (
              <Card key={e.userId} className="sg" onClick={() => openProfile(e.userId)}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Avatar id={Number(e.userId)} name={e.name} size={36} />
                  <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>{e.name}</div>
                </div>
                <div className="sb" style={{ marginTop: 8 }}>{fa(e.value)} امتیاز</div>
                <div className="bd" style={{ marginTop: 8, display: 'inline-block' }}>رتبه {fa(e.rank)}</div>
              </Card>
            ))}
          </div>
        </div>
      ) : null)}

      {sections.map(renderSection)}

      {games.length > 0 && featureOn(config, 'games', true) && (
        <>
          <div className="sec" style={{ margin: '18px 16px 8px' }}>بازی‌ها</div>
          {games.map((g: any) => (
            <Card key={g.id || g.title} className="row" onClick={() => {
              const href = gameHref(g);
              if (href) openLink(href);
            }}>
              <i className="tc"><Icon name={g.icon || 'game'} /></i>
              <div className="tx">
                <div className="tt">{g.title}</div>
                <div className="sb">{g.sub}{g.players ? ' · ' + g.players : ''}</div>
              </div>
              {g.reward ? <div className="vl">{fa(g.reward)}<small className="sb">امتیاز</small></div> : null}
            </Card>
          ))}
        </>
      )}

      {charge.length > 0 && featureOn(config, 'charge', true) && (
        <>
          <div className="sec" style={{ margin: '18px 16px 8px' }}>شارژ و خدمات</div>
          {charge.map((c: any, i: number) => (
            <Card key={c.id || c.title || i} className="row" onClick={() => navigate('services')}>
              <i className="tc"><Icon name={c.icon || 'bolt'} /></i>
              <div className="tx"><div className="tt">{c.title}</div><div className="sb">{c.sub}</div></div>
              <Icon name="chev" size={18} />
            </Card>
          ))}
        </>
      )}

      {invite && featureOn(config, 'invite', true) && (
        <Card className="row" onClick={() => navigate('invite')}>
          <i className="tc"><Icon name="gift" /></i>
          <div className="tx">
            <div className="tt">دعوت دوستان</div>
            <div className="sb" style={{ direction: 'ltr', textAlign: 'start' }}>{invite.code || invite.link || ''}</div>
          </div>
          <Icon name="chev" size={18} />
        </Card>
      )}

      {hasPremium && !hideWallet && (
        <Card className="row" onClick={() => navigate('premium')}>
          <i className="tc"><Icon name="crown" /></i>
          <div className="tx"><div className="tt">پرمیوم و استارز</div><div className="sb">خرید از داخل اپ</div></div>
          <Icon name="chev" size={18} />
        </Card>
      )}
      <div style={{ height: 20 }} />
    </div>
  );
}

export function Market(ctx: Ctx) {
  const { navigate } = ctx;
  const config = useConfig();
  const on = featureOn(config, 'market', true);
  const [items, setItems] = useState<any[]>(() => (readCache('market:market::0:0') || {}).items || []);
  const [loading, setLoading] = useState(() => !readCache('market:market::0:0'));
  const [error, setError] = useState<any>(null);
  const [q, setQ] = useState('');
  const [sort, setSort] = useState(0);
  const [kind, setKind] = useState(0);
  const [total, setTotal] = useState(() => (readCache('market:market::0:0') || {}).total || 0);
  const cacheKey = `market:market:${q.trim()}:${kind}:${sort}`;
  const KINDS = [{ v: 0, l: 'همه' }, { v: 1, l: 'نام کاربری' }, { v: 2, l: 'کلکتیبل' }, { v: 3, l: 'شماره' }];

  const load = () => {
    if (!on) {
      setItems([]);
      setTotal(0);
      setError(null);
      setLoading(false);
      return;
    }
    setError(null);
    const cached = readCache(cacheKey);
    if (cached) {
      setItems(cached.items || []);
      setTotal(Number(cached.total || 0));
      setLoading(false);
    } else {
      setLoading(true);
    }
    rpc<any>('marketList', { q: q.trim(), kind, sort, offset: 0, limit: 50 })
      .then((r) => {
        setItems(r.items || []);
        setTotal(Number(r.total || 0));
        writeCache(cacheKey, { items: r.items || [], total: Number(r.total || 0) });
      })
      .catch((e) => { setItems([]); setError(e); })
      .finally(() => setLoading(false));
  };

  useEffect(() => { if (on) load(); /* eslint-disable-next-line */ }, [kind, sort, on]);
  useEffect(() => onMarketUpdate(() => { if (on) load(); }), [q, sort, kind, on]);
  useEffect(() => onReconnect(() => { if (on) load(); }), [kind, q, sort, on]);

  if (!on) return <div className="empty">بازار در این نسخه فعال نیست</div>;

  return (
    <div>
      <div className="fr" style={{ marginBottom: 12, alignItems: 'flex-end' }}>
        <div style={{ flex: 1 }}>
          <Field label="جستجوی نام کاربری" hint="خالی بگذار تا همه بیایند">
            <input className="in" placeholder="مثلاً meow" value={q} onChange={(e) => setQ(e.target.value)}
                   onKeyDown={(e) => e.key === 'Enter' && load()} style={{ textAlign: 'start' }} />
          </Field>
        </div>
        <button className="b" onClick={() => setSort((sort + 1) % SORTS.length)}>{SORTS[sort]}</button>
      </div>

      <div className="cp" style={{ marginTop: -4 }}>
        {KINDS.map((k) => (
          <b key={k.v} className={kind === k.v ? 'on' : ''} onClick={() => setKind(k.v)}>{k.l}</b>
        ))}
      </div>

      {loading && (
        <div>
          <Skeleton h={68} style={{ marginBottom: 8 }} />
          <Skeleton h={68} style={{ marginBottom: 8 }} />
          <Skeleton h={68} />
        </div>
      )}
      {!loading && error && <ErrorBox error={error} onRetry={load} />}
      {!loading && !error && items.length === 0 && (
        <div className="empty">{q.trim() ? 'چیزی با این نام پیدا نشد' : 'آگهی فعالی برای فروش نیست'}</div>
      )}

      {!loading && <Chunked items={items} render={(l) => {
        const where = l.source === 'channel' || l.source === 'group'
          ? (l.originTitle || (l.source === 'channel' ? 'کلکتیبل کانال' : 'کلکتیبل گروه'))
          : (l.ownerId ? 'کاربر کت' : 'کیف پول');
        const sourceLabel = l.source === 'channel' ? 'کانال' : l.source === 'group' ? 'گروه' : '';
        return (
          <Card key={l.id} className="row" onClick={() => navigate('listing/' + l.id)}>
            <Avatar id={Number(l.ownerId)} name={l.handle} size={44} />
            <div className="tx">
              <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>@{l.handle}</div>
              <div className="sb">
                {STATE_LABEL[l.state] || 'آگهی'}
                {sourceLabel ? ' · ' + sourceLabel : ''}
                {where && !sourceLabel ? ' · ' + where : ''}
                {l.feePercent ? ' · کارمزد ' + fa(l.feePercent) + '٪' : ''}
              </div>
            </div>
            <div className="vl">
              {l.saleMode === 1 && l.topBid > 0 ? tomo(l.topBid) : l.price ? tomo(l.price) : '—'}
              <small className="sb">{l.saleMode === 1 ? 'بالاترین پیشنهاد' : 'تومو'}</small>
              {(l.saleMode === 1 ? l.topBid : l.price) ? (
                <small className="sb">≈ {tomanOf(l.saleMode === 1 ? l.topBid : l.price)} تومان</small>
              ) : null}
            </div>
          </Card>
        );
      }} />}
      {!loading && total > items.length && (
        <div className="note">نمایش {fa(items.length)} از {fa(total)} آگهی</div>
      )}
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── my assets: the single page for everything the account owns ────── */

export function Assets(ctx: Ctx) {
  const { toast, navigate } = ctx;
  const config = useConfig();
  const on = featureOn(config, 'market', true);
  const [items, setItems] = useState<any[]>(() => (readCache('assets:mine') || {}).items || []);
  const [loading, setLoading] = useState(() => !readCache('assets:mine'));
  const [error, setError] = useState<any>(null);
  const [names, setNames] = useState<any[]>(() => readCache('myUsernames:entries') || []);
  const [targets, setTargets] = useState<any[] | null>(null);
  const [targetKey, setTargetKey] = useState('');
  const [pick, setPick] = useState<any>(null);
  const [detachPick, setDetachPick] = useState<any>(null);
  const [busy, setBusy] = useState(false);
  const [filter, setFilter] = useState<'all' | 'wallet' | 'listed' | 'attached'>('all');

  const load = () => {
    if (!on) {
      setItems([]);
      setError(null);
      setLoading(false);
      return;
    }
    setError(null);
    rpc<any>('myItems', { offset: 0, limit: 100 })
      .then((r) => {
        setItems(r.items || []);
        writeCache('assets:mine', { items: r.items || [] });
      })
      .catch((e) => { setItems([]); setError(e); })
      .finally(() => setLoading(false));
    rpc<any>('myUsernames')
      .then((r) => {
        const list = r.entries || [];
        setNames(list);
        writeCache('myUsernames:entries', list);
      })
      .catch(() => {});
  };

  useEffect(load, []);
  useEffect(() => onMarketUpdate(() => { if (on) load(); }), [on]);
  useEffect(() => onReconnect(() => { if (on) load(); }), [on]);

  if (!on) return <div className="empty">دارایی‌های بازار در این نسخه فعال نیست</div>;

  const openAttach = (asset: any) => {
    setPick(asset);
    setTargetKey('');
    if (targets !== null) return;
    rpc<any>('attachTargets')
      .then((r) => setTargets(r.items || []))
      .catch(() => setTargets([]));
  };

  const attachTo = async (t: any) => {
    if (!pick || busy) return;
    setBusy(true);
    try {
      await rpc('attachUsername', {
        username: pick.handle,
        target: t.kind === 0 ? 0 : 1,
        channelId: t.kind === 0 ? 0 : t.id,
      });
      toast('نام به ' + (t.kind === 0 ? 'حساب شما' : (t.title || 'کانال/گروه')) + ' وصل شد');
      setPick(null);
      load();
    } catch (e: any) {
      if (errorCode(e) === 'CAT_USERNAME_TAKEBACK_REQUIRED') {
        toast('اول باید این نام را با خرید بازگشتی برداشت');
        setPick(null);
        // pick is captured before the await; on a timed-out call the asset may
        // already be gone from the inventory, so a listing route would open an
        // empty page. Inventory is the stable place to land.
        navigate('listing/' + (pick?.id || pick?.handle || ''));
      } else {
        toast(errorText(e));
      }
    } finally {
      setBusy(false);
    }
  };

  const detach = async () => {
    if (!detachPick || busy) return;
    setBusy(true);
    try {
      await rpc('detachUsername', { username: detachPick.username });
      toast('نام از حساب/کانال جدا شد و در دارایی‌ها ماند');
      setDetachPick(null);
      load();
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const attachedOf = (handle: string) => names.find((n) => n.username === handle && n.collectible);

  const stateOf = (l: any) => {
    if (l.state === 0) return l.saleMode === 1 ? { key: 'listed', label: 'در حراج', cls: 'o' } : { key: 'listed', label: 'در بازار', cls: 'o' };
    if (l.state === 1) return { key: 'sold', label: 'فروخته شده', cls: '' };
    if (l.state === 2) return { key: 'cancelled', label: 'لغو شده', cls: '' };
    if (l.state === 3) return { key: 'expired', label: 'منقضی', cls: '' };
    const att = attachedOf(l.handle);
    return att
      ? { key: 'attached', label: 'وصل به ' + (att.source === 'user' ? 'حساب' : (att.title || 'کانال/گروه')), cls: 'g' }
      : { key: 'wallet', label: 'در کیف پول', cls: 'g' };
  };

  const visible = items.filter((l) => {
    const st = stateOf(l).key;
    if (filter === 'wallet') return st === 'wallet';
    if (filter === 'listed') return st === 'listed';
    if (filter === 'attached') return st === 'attached';
    return true;
  });

  return (
    <div>
      <Card style={{ padding: 14, marginBottom: 12 }}>
        <div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal' }}>
          هر چیزی که در کیف پول شماست اینجاست: نام‌های درون کیف پول، آگهی‌های فعال و
          نام‌هایی که به حساب یا کانال وصل شده‌اند. وضعیت هرکدام روی کارت خودش است و
          عملیات (وصل، قطع، فروش) از همین‌جا انجام می‌شود.
        </div>
      </Card>

      <div className="seg glass" style={{ ['--n' as any]: 4, ['--i' as any]: filter === 'all' ? 0 : filter === 'wallet' ? 1 : filter === 'listed' ? 2 : 3 }}>
        <i />
        <b className={filter === 'all' ? 'on' : ''} onClick={() => setFilter('all')}>همه</b>
        <b className={filter === 'wallet' ? 'on' : ''} onClick={() => setFilter('wallet')}>کیف پول</b>
        <b className={filter === 'listed' ? 'on' : ''} onClick={() => setFilter('listed')}>در بازار</b>
        <b className={filter === 'attached' ? 'on' : ''} onClick={() => setFilter('attached')}>وصل‌شده</b>
      </div>

      {loading && <><Skeleton h={70} style={{ marginBottom: 8 }} /><Skeleton h={70} /></>}
      {!loading && error && <ErrorBox error={error} onRetry={load} />}
      {!loading && !error && visible.length === 0 && (
        <div className="empty">{filter === 'all' ? 'هنوز دارایی‌ای نداری' : 'در این فیلتر چیزی نیست'}</div>
      )}

      {!loading && <Chunked items={visible} render={(l) => {
        const st = stateOf(l);
        const att = attachedOf(l.handle);
        return (
          <Card key={l.id} className="row" style={{ alignItems: 'flex-start' }}>
            <Avatar id={Number(l.ownerId)} name={l.handle} size={44} />
            <div className="tx">
              <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>@{l.handle}</div>
              <div className="sb">
                <span className={'bd ' + st.cls} style={{ padding: '1px 7px', marginInlineEnd: 6 }}>{st.label}</span>
                {l.state === 0
                  ? (l.saleMode === 1 ? tomo(l.topBid || l.price) + ' تومو · ' + fa(l.bidCount) + ' پیشنهاد' : tomo(l.price) + ' تومو')
                  : l.state === 4 ? 'مالکیت شما' : ''}
              </div>
              <div className="fr" style={{ marginTop: 8, gap: 6 }}>
                <button className="b g" style={{ padding: '6px 12px', fontSize: 12 }}
                        onClick={() => navigate('listing/' + l.id)}>
                  {l.state === 0 ? 'مدیریت' : 'جزئیات'}
                </button>
                {l.state === 4 && !att && (
                  <button className="b p" style={{ padding: '6px 12px', fontSize: 12 }} onClick={() => openAttach(l)}>
                    وصل به حساب/کانال
                  </button>
                )}
                {att && (
                  <button className="b g" style={{ padding: '6px 12px', fontSize: 12 }} onClick={() => setDetachPick(att)}>
                    قطع
                  </button>
                )}
              </div>
            </div>
            <div className="vl" style={{ direction: 'ltr' }}>
              {l.price ? tomo(l.price) : '—'}
              <small className="sb">تومو</small>
              {l.price ? <small className="sb">≈ {tomanOf(l.price)} تومان</small> : null}
            </div>
          </Card>
        );
      }} />}

      <Sheet open={!!pick} onClose={() => setPick(null)} title={pick ? '@' + pick.handle : ''}>
        {pick && (
          <>
            <div className="dl">نام را به حساب خودت یا کانال/گروهی که سازنده‌اش هستی وصل کن. یوزرنیم اصلی عوض نمی‌شود.</div>
            {targets === null && <Skeleton h={44} style={{ marginTop: 10 }} />}
            {targets !== null && targets.length === 0 && (
              <div className="hint" style={{ marginTop: 10 }}>مقصدی پیدا نشد؛ کانال باید از قبل عمومی و با یوزرنیم باشد.</div>
            )}
            {targets !== null && targets.length > 0 && (
              <>
                <div className="field" style={{ marginTop: 10 }}>
                  <label>مقصد</label>
                  <TargetSelect targets={targets} value={targetKey} onChange={setTargetKey} disabled={busy} />
                </div>
                <button className="b p" style={{ width: '100%' }} disabled={busy || !targetKey}
                        onClick={() => { const t = targetOf(targets, targetKey); if (t) attachTo(t); }}>
                  وصل کردن
                </button>
              </>
            )}
          </>
        )}
      </Sheet>

      <Sheet open={!!detachPick} onClose={() => setDetachPick(null)} title={detachPick ? '@' + detachPick.username : ''}>
        {detachPick && (
          <>
            <div className="dl">این نام کلکسیونی به {detachPick.source === 'user' ? 'حساب شما' : (detachPick.title || 'کانال/گروه')} وصل است. با قطع، بدون کارمزد جدا می‌شود و در کیف پول می‌ماند.</div>
            <button className="b p" style={{ width: '100%', marginTop: 10 }} disabled={busy} onClick={detach}>قطع</button>
          </>
        )}
      </Sheet>
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── wallet ───────────────────────────────────────────────────────── */

export function Wallet(ctx: Ctx) {
  const state = useAccount();
  const config = useConfig();
  const walletOn = !(config && config.hideWallet === true);
  const { toast } = ctx;
  const [sendErr, setSendErr] = useState<string | null>(null);
  const [w, setW] = useState<any>(() => readCache('wallet'));
  const [rows, setRows] = useState<any[]>(() => (readCache('tx:all') || {}).items || []);
  const [filter, setFilter] = useState<'all' | 'in' | 'out'>('all');
  const [err, setErr] = useState<any>(null);
  const [loading, setLoading] = useState(false);
  const [next, setNext] = useState('');
  const [showSend, setShowSend] = useState(false);
  const [showReceive, setShowReceive] = useState(false);
  const [tx, setTx] = useState<any>(null);
  const [sending, setSending] = useState(false);
  const [step, setStep] = useState(1);
  const [peer, setPeer] = useState<any>(null);
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<any[]>([]);
  const [searching, setSearching] = useState(false);
  const [searchErr, setSearchErr] = useState<any>(null);
  const [amount, setAmount] = useState(''); const [comment, setComment] = useState('');

  const load = (reset: boolean) => {
    if (!walletOn) { setLoading(false); return; }
    if (loading && !reset) return;
    const cacheKey = 'tx:' + filter;
    if (reset) {
      const cached = readCache(cacheKey);
      if (cached) {
        setRows(cached.items || []);
        setNext(cached.nextOffset || '');
      } else {
        setRows([]);
        setNext('');
      }
      setErr(null);
    }
    setLoading(true);
    rpc('wallet').then((v) => { setW(v); writeCache('wallet', v); }).catch(() => {});
    rpc('transactions', {
      inbound: filter !== 'out', outbound: filter !== 'in',
      offset: reset ? '' : next, limit: 50,
    })
      .then((t) => {
        setRows((r) => reset ? (t.items || []) : r.concat(t.items || []));
        setNext(t.nextOffset || '');
        if (reset) writeCache(cacheKey, { items: t.items || [], nextOffset: t.nextOffset || '' });
      })
      .catch((e) => setErr(e))
      .finally(() => setLoading(false));
  };

  useEffect(() => { if (walletOn) load(true); /* eslint-disable-next-line */ }, [filter, walletOn]);
  useEffect(() => onReconnect(() => { if (walletOn) load(true); }), [filter, walletOn]);

  const RECENTS_KEY = 'cat.recents.v1';
  const readRecents = (): any[] => {
    try { const v = JSON.parse(localStorage.getItem(RECENTS_KEY) || '[]'); return Array.isArray(v) ? v : []; }
    catch { return []; }
  };

  const resetSend = () => {
    setStep(1); setPeer(null); setQuery(''); setResults([]); setSearchErr(null);
    setAmount(''); setComment('');
  };

  const openSend = () => {
    resetSend();
    setShowReceive(false);
    setShowSend(true);
  };

  useEffect(() => {
    if (!showSend || step !== 1) return;
    const q = query.replace(/^@/, '').trim();
    if (!q) {
      setResults(readRecents());
      setSearching(false);
      setSearchErr(null);
      return;
    }
    let alive = true;
    setSearching(true);
    setSearchErr(null);
    const timer = setTimeout(async () => {
      try {
        const r = await rpc<any>('searchPeers', { q, limit: 20 });
        if (alive) setResults(r.items || []);
      } catch (e: any) {
        if (!alive) return;
        // Older bridges lack searchPeers; a username still resolves.
        if (/^[a-zA-Z][a-zA-Z0-9_]{2,}$/.test(q)) {
          try {
            const u = await rpc<any>('resolveUser', { username: q });
            if (alive && u && u.id) setResults([u]);
            else if (alive) setSearchErr(e);
          } catch (e2) {
            if (alive) setSearchErr(e);
          }
        } else {
          setSearchErr(e);
        }
      } finally {
        if (alive) setSearching(false);
      }
    }, 260);
    return () => { alive = false; clearTimeout(timer); };
  }, [showSend, step, query]);

  // Every hook above must run before this return, or the hook count changes
  // when the flavor policy flips and React unmounts the page.
  if (!walletOn) return <div className="empty">کیف پول تومو در این نسخه فعال نیست</div>;

  const choosePeer = (p: any) => {
    setPeer(p);
    setStep(2);
  };

  const rememberPeer = (p: any) => {
    try {
      const list = readRecents().filter((x) => !(x.id && p.id ? x.id === p.id : x.username === p.username));
      localStorage.setItem(RECENTS_KEY, JSON.stringify([p, ...list].slice(0, 8)));
    } catch { /* storage blocked */ }
  };

  const toReview = () => {
    const value = parseNum(amount);
    if (!isFinite(value) || value < 0.001) { toast('حداقل مبلغ انتقال ۰٫۰۰۱ تومو است'); return; }
    if (comment.length > 128) { toast('یادداشت حداکثر ۱۲۸ کاراکتر است'); return; }
    setStep(3);
  };

  const send = async () => {
    const username = String(peer?.username || '').replace(/^@/, '').trim();
    const userId = Number(peer?.id || 0);
    const value = parseNum(amount);
    if (!username && !userId) { toast('گیرنده را انتخاب کنید'); return; }
    if (!isFinite(value) || value < 0.001) { toast('حداقل مبلغ انتقال ۰٫۰۰۱ تومو است'); return; }
    // The wallet balance is a nanoton count above 2^53, so comparing through
    // Number() rounded it: a request for the whole balance could be judged
    // "too much" (or a balance just below it judged sufficient) by an amount
    // that only looked right. Both sides are integers, so compare them as such.
    const nano = Math.round(value * 1e9);
    if (!Number.isSafeInteger(nano)) { toast('مبلغ بیش از حد بزرگ است'); return; }
    if (BigInt(nano) > nanoOf(w?.balance)) { toast('موجودی قابل خرج کافی نیست'); return; }
    if (comment.length > 128) { toast('یادداشت حداکثر ۱۲۸ کاراکتر است'); return; }
    if (sending) return;
    setSending(true);
    setSendErr(null);
    try {
      const args: any = { amount: Math.round(value * 1e9), comment: comment.trim() };
      if (userId) args.toUserId = userId;
      else args.toUsername = username;
      const res: any = await rpc('transfer', args);
      rememberPeer({ id: userId || undefined, name: peer?.name || username, username });
      setStep(4);
      rpc('wallet').then(setW).catch(() => {});
      load(true);
      if (res && res.fee) toast('کارمزد شبکه: ' + tomo(res.fee) + ' تومو');
    } catch (e: any) {
      const code = errorCode(e);
      if (['PEER_WALLET_UNAVAILABLE', 'WALLET_NOT_CREATED', 'USER_WALLET_MISSING', 'CAT_WALLET_NOT_CREATED'].includes(code)) {
        setSendErr('کیف پول گیرنده هنوز ساخته نشده؛ انتقال انجام نشد و مبلغی کسر نگردید. برایش دعوت بفرست تا کیف پولش ساخته شود.');
      } else {
        toast(errorText(e));
      }
    }
    finally { setSending(false); }
  };

  const fdate = (ts: number) => ts
    ? new Intl.DateTimeFormat('fa-IR', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(ts * 1000))
    : '—';

  const unavailable = errorCode(err) === 'NOT_IMPLEMENTED';
  const noWallet = errorCode(err) === 'WALLET_UNAVAILABLE';

  return (
    <div className="wallet">
      <Card className="wl">
        <LottieIcon name="wallet" size={34} />
        <div className="tx">
          <div className="tt">کیف پول تومو</div>
          <div className="sb" style={{ direction: 'ltr', textAlign: 'start', fontSize: 10.5, display: 'flex', alignItems: 'center', gap: 4 }}>
            <LottieIcon name="blockchain" size={14} />
            {state.username ? '@' + state.username + ' · وایب چین' : (w?.address ? w.address.slice(0, 10) + '…' : 'بدون آدرس')}
          </div>
        </div>
        <div className="wlv">
          <div className="wlx">
            <b style={{ display: 'flex', alignItems: 'center', gap: 4, justifyContent: 'center' }}><LottieIcon name="tomo" size={14} />{tomo(w?.balance || 0)}</b>
            <span>قابل خرج · ≈ {tomanOf(w?.balance || 0)} تومان</span>
          </div>
          <div className="wlx"><b>{tomo(w?.held || 0)}</b><span>در گرو · ≈ {tomanOf(w?.held || 0)} تومان</span></div>
        </div>
      </Card>

      <div className="fr" style={{ margin: '10px 0' }}>
        <button className="b p" style={{ flex: 1 }} onClick={openSend}>انتقال تومو</button>
        <button className="b g" style={{ flex: 1 }} onClick={() => { setShowReceive(true); setShowSend(false); }}>دریافت تومو</button>
      </div>

      <Card style={{ padding: 14, margin: '10px 0 14px' }}>
        <div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal' }}>
          هر <b>۱ تومو</b> برابر <b>۱ تومان</b> است. تومو واحد پول داخلی وایب چین است و برای
          خرید و فروش بازار، حراج و خدمات داخل کت استفاده می‌شود. تومو دارایی درون‌اکوسیستمی است،
          نه رمزارز قابل معامله در صرافی‌های بیرونی.
        </div>
      </Card>

      <Sheet open={showSend} onClose={() => setShowSend(false)} title="انتقال تومو">
        {step < 4 && (
          <div className="dl" style={{ marginTop: 0 }}>مرحله {fa(step)} از ۳</div>
        )}

        {step === 1 && (
          <>
            <Field label="گیرنده" hint="نام مخاطب، یوزرنیم یا انتخاب از اخیرها">
              <input className="in" placeholder="نام یا @username" value={query}
                     onChange={(e) => setQuery(e.target.value)} style={{ textAlign: 'start' }} />
            </Field>

            {searching && <Skeleton h={54} style={{ marginBottom: 8 }} />}
            {!searching && searchErr && <ErrorBox error={searchErr} />}
            {!searching && !query.trim() && results.length > 0 && (
              <div className="sec" style={{ margin: '4px 2px 6px' }}>اخیر</div>
            )}
            {!searching && results.map((p: any, i: number) => (
              <Card key={(p.id || p.username || i) + ':' + i} className="row" style={{ marginBottom: 6 }}
                    onClick={() => choosePeer(p)}>
                <Avatar id={Number(p.id) || 0} name={p.name || p.username} size={40} />
                <div className="tx">
                  <div className="tt">{p.name || p.username}</div>
                  <div className="sb" style={{ direction: 'ltr', textAlign: 'start' }}>
                    {p.username ? '@' + p.username : (p.kind === 'chat' ? 'گروه/کانال' : '')}
                  </div>
                </div>
                <Icon name="chev" size={16} />
              </Card>
            ))}
            {!searching && !results.length && query.trim() && (
              <Card className="row" onClick={() => choosePeer({ username: query.replace(/^@/, '').trim(), name: query.trim() })}>
                <i className="tc"><Icon name="users" /></i>
                <div className="tx">
                  <div className="tt">ارسال به «{query.trim()}»</div>
                  <div className="sb">اگر یوزرنیم معتبر باشد مستقیم پیدا می‌شود</div>
                </div>
                <Icon name="chev" size={16} />
              </Card>
            )}
          </>
        )}

        {step === 2 && peer && (
          <>
            <Card className="row" style={{ marginBottom: 12 }} onClick={() => setStep(1)}>
              <Avatar id={Number(peer.id) || 0} name={peer.name || peer.username} size={40} />
              <div className="tx">
                <div className="tt">{peer.name || peer.username}</div>
                <div className="sb" style={{ direction: 'ltr', textAlign: 'start' }}>
                  {peer.username ? '@' + peer.username : 'انتخاب‌شده'}
                </div>
              </div>
              <span className="bd o">تغییر</span>
            </Card>
            <Field label="مبلغ (تومو)" hint="حداقل ۰٫۰۰۱ تومو">
              <input className="in" placeholder="مثلاً ۱٫۵" value={amount}
                     onChange={(e) => setAmount(e.target.value)} inputMode="decimal" />
              {amount ? <div className="hint">≈ {tomanOf(Math.round(parseNum(amount) * 1e9))} تومان</div> : null}
            </Field>
            <Field label="یادداشت" hint="اختیاری؛ حداکثر ۱۲۸ کاراکتر">
              <input className="in" placeholder="مثلاً برای قهوه" value={comment}
                     onChange={(e) => setComment(e.target.value)} />
            </Field>
            <button className="b p" style={{ width: '100%' }} disabled={!amount} onClick={toReview}>ادامه</button>
          </>
        )}

        {step === 3 && peer && (
          <>
            <div className="card" style={{ marginTop: 0 }}>
              <div className="detail"><span>گیرنده</span><b>{peer.name || peer.username}{peer.username ? ' (@' + peer.username + ')' : ''}</b></div>
              <div className="detail"><span>مبلغ</span><b>{tomo(Math.round(parseNum(amount) * 1e9))} تومو</b></div>
              <div className="detail"><span>کارمزد شبکه</span><b>طبق شبکه، پس از امضا</b></div>
              {comment ? <div className="detail"><span>یادداشت</span><b>{comment}</b></div> : null}
            </div>
            {sendErr ? <div className="empty" style={{ marginTop: 10 }}>{sendErr}</div> : null}
            <div className="note">انتقال تومو برگشت‌ناپذیر است؛ گیرنده و مبلغ را یک بار دیگر چک کن. کارمزد شبکه در همان تراکنش ثبت می‌شود.</div>
            <div className="acts">
              <button className="b p" disabled={sending} onClick={send}>
                {sending ? 'در حال امضا…' : 'تأیید و امضا'}
              </button>
              <button className="b g" disabled={sending} onClick={() => setStep(2)}>بازگشت</button>
            </div>
          </>
        )}

        {step === 4 && peer && (
          <div className="hc" style={{ paddingTop: 6 }}>
            <i className="tc" style={{ margin: '0 auto 12px', width: 64, height: 64, borderRadius: 22 }}>
              <Icon name="chev" size={28} />
            </i>
            <div className="tt" style={{ fontSize: 18 }}>ارسال شد</div>
            <div className="sb" style={{ marginTop: 6 }}>
              {tomo(Math.round(parseNum(amount) * 1e9))} تومو برای {peer.name || peer.username}
            </div>
            <div className="acts" style={{ width: '100%' }}>
              <button className="b p" onClick={() => setShowSend(false)}>تمام</button>
              <button className="b g" onClick={resetSend}>ارسال دوباره</button>
            </div>
          </div>
        )}
      </Sheet>


      <div className="seg glass" style={{ ['--n' as any]: 3, ['--i' as any]: filter === 'all' ? 0 : filter === 'in' ? 1 : 2 }}>
        <i />
        <b className={filter === 'all' ? 'on' : ''} onClick={() => setFilter('all')}>همه</b>
        <b className={filter === 'in' ? 'on' : ''} onClick={() => setFilter('in')}>ورودی</b>
        <b className={filter === 'out' ? 'on' : ''} onClick={() => setFilter('out')}>خروجی</b>
      </div>

      {unavailable && <div className="empty">تاریخچهٔ تراکنش‌ها هنوز در سرور پیاده نشده</div>}
      {noWallet && <div className="empty">کیف پولت هنوز ساخته نشده</div>}
      {!unavailable && !noWallet && err && <ErrorBox error={err} onRetry={() => load(true)} />}
      {!unavailable && !noWallet && !err && rows.length === 0 && !loading && <div className="empty">تراکنشی در این فیلتر نیست</div>}

      {rows.map((t, i) => (
        <Card key={t.id || i} className="row" style={{ ['--d' as any]: (Math.min(i, 12) * 0.035) + 's' }} onClick={() => setTx(t)}>
          <i className="tc" style={{ color: t.incoming ? 'var(--ac2)' : 'var(--f3)' }}><Icon name={t.incoming ? 'chev' : 'tag'} /></i>
          <div className="tx">
            <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>
              {t.peerUsername ? '@' + t.peerUsername : (t.peerName || (t.address ? t.address.slice(0, 10) + '…' : (t.incoming ? 'ورودی' : 'خروجی')))}
            </div>
            <div className="sb">{fdate(t.date)}{t.comment ? ' · ' + t.comment : ''}{t.failed ? ' · ناموفق' : ''}</div>
          </div>
          <div className="vl" style={{ direction: 'ltr' }}>
            {(t.incoming ? '+' : '−') + tomo(Math.abs(Number(t.amount) || 0))}<small className="sb">تومو</small>
          </div>
        </Card>
      ))}
      {next && !unavailable && (
        <button className="b g" style={{ margin: '12px auto', display: 'block' }} onClick={() => load(false)}>بیشتر</button>
      )}

      <Sheet open={showReceive} onClose={() => setShowReceive(false)} title="دریافت تومو">
        <div className="dl">این آدرس کیف پول شما در وایب چین است. فقط تومو را به این آدرس بفرستید.</div>
        <Card style={{ marginTop: 12, padding: 14 }}>
          <div className="detail" style={{ flexDirection: 'column', alignItems: 'stretch', gap: 8 }}>
            <span>آدرس کیف پول</span>
            <div className="copyrow" style={{ padding: 10, borderRadius: 12, background: 'var(--f1)' }}>
              <code>{w?.address || 'آدرس هنوز ساخته نشده'}</code>
              {w?.address ? <CopyButton value={w.address} toast={toast} /> : null}
            </div>
          </div>
        </Card>
        <div className="note">
          هر ۱ تومو برابر ۱ تومان است؛ تومو واحد داخلی وایب چین است. انتقال اشتباه به آدرس دیگر
          قابل بازگشت نیست.
        </div>
        <div className="acts">
          <button className="b p" onClick={() => setShowReceive(false)}>بستن</button>
        </div>
      </Sheet>

      <Sheet open={!!tx} onClose={() => setTx(null)} title="جزئیات تراکنش">
        {tx && (
          <>
            <div className="card" style={{ marginTop: 0 }}>
              <div className="detail"><span>نوع</span><b>{tx.incoming ? 'ورودی' : 'خروجی'}{tx.failed ? ' · ناموفق' : ''}</b></div>
              <div className="detail"><span>مبلغ</span><b>{tomo(Math.abs(Number(tx.amount) || 0))} تومو</b></div>
              <div className="detail"><span>کارمزد شبکه</span><b>{tx.fee ? tomo(tx.fee) + ' تومو' : 'رایگان'}</b></div>
              {!tx.incoming ? (
                <div className="detail"><span>مجموع کسر شده</span><b>{tomo(Math.abs(Number(tx.amount) || 0) + Number(tx.fee || 0))} تومو</b></div>
              ) : null}
              <div className="detail"><span>تاریخ</span><b>{fdate(tx.date)}</b></div>
              <div className="detail" style={tx.peerId ? { cursor: 'pointer' } : undefined}
                   onClick={() => { if (tx.peerId) openProfile(tx.peerId); }}>
                <span>طرف حساب</span>
                <b>{tx.peerUsername ? '@' + tx.peerUsername : (tx.peerName || (tx.address ? tx.address.slice(0, 12) + '…' : '—'))}{tx.peerId ? ' ›' : ''}</b>
              </div>
              {tx.comment ? <div className="detail"><span>یادداشت</span><b>{tx.comment}</b></div> : null}
            </div>
            {tx.txHash ? (
              <Card style={{ marginTop: 10 }}>
                <div className="copyrow" style={{ padding: '6px 0' }}>
                  <code>{tx.txHash}</code>
                  <CopyButton value={tx.txHash} toast={toast} />
                </div>
              </Card>
            ) : null}
            <div className="note">شناسهٔ داخلی: {tx.id || '—'}</div>
            <div className="acts">
              <button className="b g" onClick={() => setTx(null)}>بستن</button>
            </div>
          </>
        )}
      </Sheet>
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── leaderboard ──────────────────────────────────────────────────── */

export function Board(ctx: Ctx) {
  const state = useAccount();
  const config = useConfig();
  const on = featureOn(config, 'board', true);
  const { navigate } = ctx;
  const [kind, setKind] = useState(0);
  const [entries, setEntries] = useState<any[]>(() => (readCache('board:0') || {}).list || []);
  const [users, setUsers] = useState<Record<number, any>>(() => (readCache('board:0') || {}).users || {});
  const [error, setError] = useState<any>(null);
  const [loading, setLoading] = useState(() => !readCache('board:0'));
  const [tick, setTick] = useState(0);

  useEffect(() => {
    let alive = true;
    setError(null);
    if (!on) {
      setEntries([]);
      setUsers({});
      setLoading(false);
      return () => { alive = false; };
    }
    const cached = readCache('board:' + kind);
    if (cached) {
      setEntries(cached.list || []);
      setUsers(cached.users || {});
      setLoading(false);
    } else {
      setEntries([]);
      setUsers({});
      setLoading(true);
    }
    rpc('leaderboard', { kind, limit: 50 })
      .then(async (r) => {
        const list = r.entries || [];
        if (!alive) return;
        setEntries(list);
        const ids = list.map((e: any) => e.userId);
        if (!ids.length) {
          writeCache('board:' + kind, { list, users: {} });
          return;
        }
        try {
          const u = await rpc('getUsers', { ids });
          if (!alive) return;
          const map: Record<number, any> = {};
          for (const x of u.users || []) map[x.id] = x;
          setUsers(map);
          writeCache('board:' + kind, { list, users: map });
        } catch {
          writeCache('board:' + kind, { list, users: {} });
        }
      })
      .catch((e) => { if (alive) { setEntries([]); setError(e); } })
      .finally(() => { if (alive) setLoading(false); });
    return () => { alive = false; };
  }, [kind, tick, on]);
  useEffect(() => onReconnect(() => setTick((t) => t + 1)), []);

  if (!on) return <div className="empty">رتبه‌بندی در این نسخه فعال نیست</div>;

  const tabs = ['خرج‌کرده', 'موجودی استارز', 'امتیاز'];
  const unit = kind === 2 ? 'امتیاز' : 'ستاره';

  return (
    <div>
      <div className="seg glass" style={{ ['--n' as any]: 3, ['--i' as any]: kind }}>
        <i />
        {tabs.map((t, i) => (
          <b key={t} className={kind === i ? 'on' : ''} onClick={() => setKind(i)}>{t}</b>
        ))}
      </div>
      {loading && (
        <div>
          <Skeleton h={62} style={{ marginBottom: 8 }} />
          <Skeleton h={62} style={{ marginBottom: 8 }} />
          <Skeleton h={62} />
        </div>
      )}
      {!loading && error && <ErrorBox error={error} onRetry={() => setTick((t) => t + 1)} />}
      {!loading && !error && entries.length === 0 && <div className="empty">جدول خالی است</div>}
      {!loading && <Chunked items={entries} render={(e, i) => {
        const u = users[e.userId];
        const name = u?.name || '#' + e.userId;
        const sub = u?.username ? '@' + u.username : '';
        const me = Number(state.id) === Number(e.userId);
        return (
          <Card key={e.userId + ':' + e.rank + ':' + i} className="row" onClick={() => openProfile(e.userId)} style={me ? { boxShadow: 'var(--hs), inset 0 0 0 1px var(--ac)' } : undefined}>
            <div className="pl" style={{ color: e.rank <= 3 ? 'var(--ac2)' : 'var(--fg)' }}>{fa(e.rank)}</div>
            <Avatar id={Number(e.userId)} name={name} size={42} />
            <div className="tx">
              <div className="tt">{name}{me ? <span className="bd" style={{ marginInlineStart: 6 }}>شما</span> : null}</div>
              <div className="sb" style={{ direction: 'ltr', textAlign: 'start' }}>{sub}</div>
            </div>
            <div className="vl">{fa(e.value)}<small className="sb">{unit}</small></div>
          </Card>
        );
      }} />}
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── profile ──────────────────────────────────────────────────────── */

export function Profile(ctx: Ctx) {
  const state = useAccount();
  const config = useConfig();
  const marketOn = featureOn(config, 'market', true);
  const inviteOn = featureOn(config, 'invite', true);
  const { toast, navigate } = ctx;
  const [p, setP] = useState<any>(() => readCache('appProfile:0'));
  const [entries, setEntries] = useState<any[]>(() => readCache('myUsernames:entries') || []);
  const [pick, setPick] = useState<any>(null);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(() => !readCache('myUsernames:entries'));
  const [entriesError, setEntriesError] = useState<any>(null);

  const load = () => {
    setEntriesError(null);
    rpc('appProfile', { userId: 0 }).then((v) => { setP(v); writeCache('appProfile:0', v); }).catch(() => {});
    rpc<any>('myUsernames')
      .then((r) => {
        const list: string[] = r.usernames || [];
        const es = (r.entries || []) as any[];
        const normalized = es.length ? es : list.map((username) => ({
          username, source: 'user', peerId: 0, title: '', feePercent: 5, canSurrender: true, reason: '',
        }));
        setEntries(normalized);
        writeCache('myUsernames:entries', normalized);
      })
      .catch((e) => { setEntries([]); setEntriesError(e); })
      .finally(() => setLoading(false));
  };
  useEffect(load, []);
  useEffect(() => onReconnect(load), []);

  const SOURCE_LABEL: Record<string, string> = { user: 'حساب', channel: 'کانال', group: 'گروه' };
  const REASON_LABEL: Record<string, string> = {
    NO_CHANGE_INFO_RIGHT: 'حق تغییر اطلاعات کانال را ندارید',
  };

  const [detachPick, setDetachPick] = useState<any>(null);
  // The chain-transfer quote: one price for both buttons, so this is the same
  // number the market's take-back sheet shows.
  const [quote, setQuote] = useState<any>(null);

  const startSurrender = (e: any) => {
    setPick(e);
    // The transfer now costs money, so the price is read before the sheet opens
    // rather than discovered by an error after the user confirms.
    setQuote(null);
    rpc<any>('takebackQuote').then((q) => setQuote(q)).catch(() => setQuote(null));
  };

  const detach = async () => {
    if (!detachPick || busy) return;
    setBusy(true);
    try {
      await rpc('detachUsername', { username: detachPick.username });
      toast('نام از حساب/کانال جدا شد و در دارایی‌های شما ماند');
      setDetachPick(null);
      load();
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const submit = async () => {
    if (!pick || busy) return;
    setBusy(true);
    try {
      // Transfer to the chain, not "surrender for sale": the asset lands in the
      // wallet and is listed later from there.
      await rpc('surrender', { username: pick.username, price: 0 });
      toast('نام به زنجیره منتقل شد و در دارایی‌های شماست');
      setPick(null);
      load();
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <Card className="wl">
        <Avatar id={Number(state.id) || 0} name={state.name} size={56} src={state.photo} />
        <div className="tx"><div className="tt">{state.name}</div><div className="sb">{state.username ? '@' + state.username : ''}</div></div>
      </Card>
      <div className="stats">
        <Card className="sx"><b>{fa(p?.score || 0)}</b><span>امتیاز</span></Card>
        <Card className="sx"><b>{fa(p?.starsBalance || 0)}</b><span>استارز</span></Card>
        <Card className="sx"><b>{fa(p?.wins || 0)}</b><span>برد</span></Card>
      </div>
      {marketOn && (
        <Card className="row" onClick={() => navigate('mystore')}>
          <i className="tc"><Icon name="wallet" /></i>
          <div className="tx">
            <div className="tt">دارایی‌های من</div>
            <div className="sb">نام‌های در کیف پول، آگهی‌های فعال و وصل‌شده‌ها — یک صفحه</div>
          </div>
          <Icon name="chev" size={16} />
        </Card>
      )}
      {inviteOn && !readApplied() && (
        <Card className="row" onClick={() => { showEntry(); navigate('invite'); }}>
          <i className="tc"><Icon name="gift" /></i>
          <div className="tx">
            <div className="tt">وارد کردن کد دعوت</div>
            <div className="sb">کد دوستت را ثبت کن و پاداش بگیر</div>
          </div>
          <Icon name="chev" size={16} />
        </Card>
      )}
      {marketOn && (<>
      <div className="sec">یوزرنیم‌های من</div>
      {loading && <Skeleton h={58} style={{ marginBottom: 8 }} />}
      {!loading && entriesError && <ErrorBox error={entriesError} onRetry={load} />}
      {!loading && !entriesError && entries.length === 0 && <div className="empty">یوزرنیمی ثبت نشده</div>}
      {!loading && entries.map((e: any) => (
        <Card key={e.username + ':' + (e.peerId || 0)} className="row">
          <div className="tx">
            <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>@{e.username}</div>
            <div className="sb">
              {SOURCE_LABEL[e.source] || (e.source || 'حساب')}
              {e.title ? ' · ' + e.title : ''}
              {e.collectible && e.source === 'user' && e.username === state.username
                ? ' · یوزرنیم اصلی حساب'
                : e.collectible
                  ? ' · کلکسیونی (وصل‌شده)'
                  : ' · کارمزد ' + fa(e.feePercent || 5) + '٪'}
              {!e.collectible && !e.canSurrender ? ' · ' + (REASON_LABEL[e.reason] || e.reason || 'تسلیم ممکن نیست') : ''}
            </div>
          </div>
          {e.collectible && !(e.source === 'user' && e.username === state.username) ? (
            <button
              className="b g" style={{ padding: '8px 12px', fontSize: 12, width: 'auto' }}
              onClick={() => setDetachPick(e)}
            >
              قطع
            </button>
          ) : e.collectible ? (
            <span className="bd g" style={{ alignSelf: 'center' }}>یوزرنیم اصلی</span>
          ) : (
            <button
              className="b p" style={{ padding: '8px 12px', fontSize: 12, width: 'auto' }}
              disabled={!e.canSurrender} onClick={() => startSurrender(e)}
            >
              انتقال به بلاکچین
            </button>
          )}
        </Card>
      ))}
      <div className="note">
        «انتقال به بلاکچین» نام را از حساب/کانال برمی‌دارد و به‌صورت دارایی در کیف پول شما
        می‌نشاند. هزینهٔ انتقال پیش از برداشتن نام از کیف پول تومو کسر می‌شود و همان عددی
        است که هنگام وصل‌کردن نام هم پرداخت می‌کنید؛ کارمزد فروش فقط وقتی خودتان در بازار
        آگهی می‌گذارید و فروش انجام می‌شود اعمال می‌گردد. نامی که به‌صورت کلکسیونی وصل شده،
        با «قطع» بدون هزینه آزاد می‌شود و در دارایی‌های شما می‌ماند.
      </div>
      </>)}

      <Sheet open={!!detachPick} onClose={() => setDetachPick(null)} title={detachPick ? '@' + detachPick.username : ''}>
        {detachPick && (
          <>
            <div className="dl">
              این نام کلکسیونی به {detachPick.source === 'user' ? 'حساب شما' : (detachPick.title || 'کانال/گروه')} وصل است.
              با «قطع»، نام از حساب/کانال جدا می‌شود، بدون کارمزد، و در «دارایی‌های من» می‌ماند تا بتوانی آگهی‌اش کنی.
            </div>
            <button className="b p" style={{ width: '100%' }} disabled={busy} onClick={detach}>
              قطع از {detachPick.source === 'user' ? 'حساب' : 'کانال/گروه'}
            </button>
          </>
        )}
      </Sheet>

      <ConfirmTx
        open={!!pick}
        title="انتقال به بلاکچین"
        intro={pick ? `نام @${pick.username} از ${SOURCE_LABEL[pick.source] || 'حساب'}${pick.title ? ' ' + pick.title : ''} برداشته می‌شود و به‌صورت دارایی در کیف پول شما می‌نشیند.` : ''}
        rows={pick ? [
          { label: 'نام', value: '@' + pick.username },
          { label: 'مبدأ', value: (SOURCE_LABEL[pick.source] || pick.source) + (pick.title ? ' · ' + pick.title : '') },
          ...(quote ? [{ label: 'هزینهٔ انتقال', value: tomo(quote.purchasePrice) + ' تومو' }] : []),
        ] : []}
        fee={quote ? Number(quote.purchasePrice) : null}
        warning="هزینهٔ انتقال از کیف پول تومو کسر می‌شود. فروش کارمزد دیگری ندارد تا وقتی خودتان در بازار آگهی بگذارید."
        busy={busy}
        onClose={() => setPick(null)}
        onConfirm={submit}
      />
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── invite ───────────────────────────────────────────────────────── */

export function Invite(ctx: Ctx) {
  const config = useConfig();
  const on = featureOn(config, 'invite', true);
  const { toast } = ctx;
  const inv = config && config.invite;
  const [remote, setRemote] = useState<any>(null);
  const [applied, setApplied] = useState<any>(() => readApplied());
  const [hidden, setHidden] = useState(() => isEntryHidden());
  const [codeInput, setCodeInput] = useState('');
  const [busy, setBusy] = useState(false);
  const [applyErr, setApplyErr] = useState<string | null>(null);

  // The server answers with live state when it implements invite; until then
  // the home config is the source and the applied flag is local.
  useEffect(() => {
    let alive = true;
    if (!on) return () => { alive = false; };
    rpc<any>('invite')
      .then((r) => {
        if (!alive || !r || typeof r !== 'object') return;
        setRemote(r);
        if (typeof r.applied === 'boolean') {
          if (r.applied) {
            const code = String(r.appliedCode || '');
            const reward = Number(r.reward) || 0;
            if (code) writeApplied(code, reward);
            setApplied({ code, reward, at: Date.now() });
          } else {
            clearApplied();
            setApplied(null);
          }
        }
      })
      .catch(() => { /* server not ready; config stays the source */ });
    return () => { alive = false; };
  }, [on]);

  if (!on) return <div className="empty">دعوت در این نسخه فعال نیست</div>;

  const data = { ...(inv || {}), ...(remote || {}) };
  const code = String(data.code || '');
  const link = String(data.link || '');
  const milestones = (data.milestones || []).map((m: any) => Array.isArray(m)
    ? { n: Number(m[0]) || 0, pts: Number(m[1]) || 0 }
    : { n: Number(m.count ?? m.friends ?? m.n ?? 0) || 0, pts: Number(m.reward ?? m.points ?? m.pts ?? 0) || 0 })
    .sort((a: any, b: any) => a.n - b.n);
  const friends = (data.friends || []).map((f: any) => Array.isArray(f)
    ? { name: String(f[0] || ''), active: !!f[1], pts: Number(f[2]) || 0 }
    : { name: String(f.name ?? f.username ?? ''), active: !!(f.active ?? f.joined), pts: Number(f.reward ?? f.points ?? 0) || 0 });
  const activeCount = Number(data.active ?? friends.filter((f: any) => f.active).length);
  const totalCount = Number(data.total ?? friends.length);
  const next = milestones.find((m: any) => m.n > activeCount) || null;
  const myCode = normalizeCode(code);
  const hasStats = friends.length > 0 || milestones.length > 0 || data.active != null;

  const share = async (value: string) => {
    if (!value) return;
    if (shareText(value)) return;
    try {
      if (navigator.share) { await navigator.share({ text: value }); return; }
    } catch { /* cancelled */ }
    const ok = await copyText(value);
    toast(ok ? 'کپی شد' : 'کپی نشد');
  };

  const submit = async () => {
    const value = normalizeCode(codeInput);
    if (!validCode(value)) { setApplyErr('کد دعوت معتبر نیست'); return; }
    if (myCode && value === myCode) { setApplyErr('نمی‌توانی کد خودت را وارد کنی'); return; }
    if (busy) return;
    setBusy(true);
    setApplyErr(null);
    try {
      const r = await rpc<any>('applyInviteCode', { code: value });
      if (!r || r.ok === false) {
        setApplyErr(String(r?.message || 'کد ثبت نشد'));
        return;
      }
      const reward = Number(r.reward) || 0;
      writeApplied(value, reward);
      setApplied({ code: value, reward, at: Date.now() });
      setCodeInput('');
      setHidden(false);
      toast(reward > 0 ? 'کد ثبت شد؛ ' + fa(reward) + ' امتیاز گرفتی' : 'کد دعوت ثبت شد');
    } catch (e: any) {
      setApplyErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const dismiss = () => { hideEntry(); setHidden(true); };
  const reopen = () => { showEntry(); setHidden(false); setApplyErr(null); };

  return (
    <div>
      {code || link ? (
        <Card className="hc">
          <div className="lb">کد دعوت تو</div>
          <div className="code" style={{ direction: 'ltr' }}>
            {code.split('').map((c: string, i: number) => (
              <div key={i} className="tl glass" style={{ animationDelay: i * 0.05 + 's' }}>{c}</div>
            ))}
          </div>
          {link ? <div className="lk" style={{ direction: 'ltr' }}>{link}</div> : null}
          <div className="acts half" style={{ marginTop: 12 }}>
            {code ? <button className="b g" onClick={() => share(code)}>اشتراک کد</button> : null}
            {link ? <button className="b g" onClick={() => share(link)}>اشتراک لینک</button> : null}
          </div>
          <div className="acts half" style={{ marginTop: 8 }}>
            {code ? <CopyButton value={code} toast={toast} label="کپی کد" /> : null}
            {link ? <CopyButton value={link} toast={toast} label="کپی لینک" /> : null}
          </div>
        </Card>
      ) : (
        <Card style={{ padding: 14, marginBottom: 10 }}>
          <div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal' }}>
            کد دعوت تو هنوز از سرور نیامده؛ بعداً دوباره سر بزن.
          </div>
        </Card>
      )}

      {applied ? (
        <Card className="row" style={{ cursor: 'default' }}>
          <i className="tc"><Icon name="check" /></i>
          <div className="tx">
            <div className="tt">کد دعوت ثبت شد</div>
            <div className="sb" style={{ direction: 'ltr', textAlign: 'start' }}>
              {applied.code}{applied.reward ? ' · ' + fa(applied.reward) + ' امتیاز' : ''}
            </div>
          </div>
        </Card>
      ) : hidden ? (
        <Card className="row" onClick={reopen}>
          <i className="tc"><Icon name="gift" /></i>
          <div className="tx">
            <div className="tt">وارد کردن کد دعوت</div>
            <div className="sb">کد دوستت را داری؟ بزن و پاداشت را بگیر</div>
          </div>
          <Icon name="chev" size={18} />
        </Card>
      ) : (
        <Card style={{ padding: 14 }}>
          <div className="tt" style={{ fontSize: 15 }}>کد دعوت دوستت را داری؟</div>
          <div className="sb" style={{ marginTop: 6, lineHeight: 2, whiteSpace: 'normal' }}>
            کد را وارد کن تا پاداش دعوت به حسابت بیاید. اگر الان نمی‌خواهی، بعداً از همین صفحه
            یا از پروفایل می‌توانی واردش کنی.
          </div>
          <Field label="کد دعوت">
            <input className="in" placeholder="CAT7K2M9" value={codeInput}
                   onChange={(e) => setCodeInput(e.target.value)}
                   style={{ textAlign: 'start', direction: 'ltr', textTransform: 'uppercase' }}
                   maxLength={16} />
          </Field>
          {applyErr ? <div className="hint" style={{ color: 'var(--ac2)' }}>{applyErr}</div> : null}
          <div className="acts half">
            <button className="b p" disabled={busy || !codeInput.trim()} onClick={submit}>
              {busy ? 'در حال ثبت…' : 'ثبت کد'}
            </button>
            <button className="b g" disabled={busy} onClick={dismiss}>بعداً</button>
          </div>
        </Card>
      )}

      <div className="sec">چطور کار می‌کند</div>
      <Card style={{ padding: 6, marginBottom: 10 }}>
        {[
          ['۱', 'کد دعوتت را برای دوستت بفرست؛ کد و لینک را می‌توانی جدا در پیامک، تلگرام یا هر پیام‌رسان دیگری بفرستی.'],
          ['۲', 'دوستت کد را در همین صفحه وارد می‌کند و پاداش ورودش را می‌گیرد.'],
          ['۳', 'وقتی اولین فعالیتش در کت ثبت شود، دعوت «فعال» می‌شود و پاداشش به تو می‌رسد.'],
        ].map(([n, text]) => (
          <div key={n} className="row" style={{ cursor: 'default', background: 'none', boxShadow: 'none' }}>
            <div className="pl" style={{ width: 34, height: 34, borderRadius: 12, fontSize: 15 }}>{n}</div>
            <div className="tx"><div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal', fontSize: 12.5 }}>{text}</div></div>
          </div>
        ))}
      </Card>

      {hasStats && (
        <>
          <div className="sec">وضعیت دعوت‌ها</div>
          <div className="stats">
            <Card className="sx"><b>{fa(totalCount)}</b><span>دعوت‌شده</span></Card>
            <Card className="sx"><b>{fa(activeCount)}</b><span>فعال</span></Card>
            <Card className="sx"><b>{fa(Math.max(0, totalCount - activeCount))}</b><span>در انتظار</span></Card>
          </div>
          {next ? (
            <div className="note" style={{ marginTop: 10 }}>
              {fa(Math.max(0, next.n - activeCount))} دعوت فعال دیگر تا پاداش {fa(next.n)} دوست
              ({fa(next.pts)} امتیاز).
            </div>
          ) : milestones.length > 0 ? (
            <div className="note" style={{ marginTop: 10 }}>همهٔ پاداش‌های دعوت را گرفته‌ای.</div>
          ) : null}
        </>
      )}

      {milestones.length > 0 && (
        <>
          <div className="sec">پاداش دعوت</div>
          <div className="mil">
            {milestones.map((m: any, i: number) => {
              const done = activeCount >= m.n;
              return (
                <Card key={i} className="mc" style={done ? { boxShadow: 'var(--hs), inset 0 0 0 1px var(--ac)' } : undefined}>
                  <Icon name={done ? 'check' : 'gift'} size={20} />
                  <b>{fa(m.n)} دوست</b>
                  {fa(m.pts)} امتیاز
                  <span className="sb" style={{ fontSize: 10.5 }}>{done ? 'دریافت شد' : fa(Math.max(0, m.n - activeCount)) + ' نفر مانده'}</span>
                </Card>
              );
            })}
          </div>
        </>
      )}

      {friends.length > 0 && (
        <>
          <div className="sec">دوستان دعوت‌شده</div>
          {friends.map((f: any, i: number) => (
            <Card key={f.name + ':' + i} className="row">
              <div className="av" style={{ width: 42, height: 42 }}>{String(f.name).replace(/^@/, '').slice(0, 1).toUpperCase()}</div>
              <div className="tx">
                <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>{f.name}</div>
                <div className="sb">{f.active ? 'فعال · پاداش واریز شد' : 'در انتظار اولین فعالیت'}</div>
              </div>
              <div className="vl">{f.active ? '+' + fa(f.pts) : '—'}</div>
            </Card>
          ))}
        </>
      )}

      <div className="note">
        ماموریت‌ها و پاداش‌ها را سرور تعیین می‌کند. عدد «فعال» فقط دعوت‌هایی را می‌شمارد که
        دوستت با کد تو وارد شده و اولین فعالیتش ثبت شده است؛ دعوت بازکرده ولی بی‌فعالیت،
        در ستون «در انتظار» می‌ماند.
      </div>
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── games ────────────────────────────────────────────────────────── */

export function Games(ctx: Ctx) {
  const config = useConfig();
  const on = featureOn(config, 'games', true);
  const games = on ? ((config && config.games) || []).filter((g: any) => g.on !== false) : [];
  if (!on) return <div className="empty">بازی‌ها در این نسخه فعال نیست</div>;
  if (!games.length) return <div className="empty">لیست بازی‌ها هنوز از سرور نیامده</div>;
  return (
    <div>
      {games.map((g: any) => (
        <Card key={g.id || g.title} className="row" onClick={() => {
          if (g.type === 'miniapp') {
            const bot = String(g.bot || g.username || g.app || '').replace(/^@/, '');
            if (openMiniApp(bot, String(g.payload || ''))) return;
          }
          const h = gameHref(g);
          if (h) openLink(h);
        }}>
          <i className="tc"><Icon name={g.icon || 'game'} /></i>
          <div className="tx">
            <div className="tt">{g.title}</div>
            <div className="sb">{g.sub}{g.players ? ' · ' + g.players : ''}</div>
          </div>
          {g.reward ? <div className="vl">{fa(g.reward)}<small className="sb">امتیاز</small></div> : null}
        </Card>
      ))}
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── services ─────────────────────────────────────────────────────── */

export function Services(ctx: Ctx) {
  const config = useConfig();
  const on = featureOn(config, 'charge', true);
  const { toast } = ctx;
  const [remote, setRemote] = useState<any[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<any>(null);
  const [tick, setTick] = useState(0);
  const [pick, setPick] = useState<any>(null);
  const [paying, setPaying] = useState(false);
  const [payErr, setPayErr] = useState<any>(null);
  const configured = on ? ((config && config.charge) || []).filter((x: any) => x.on !== false) : [];

  useEffect(() => {
    if (!on || configured.length) return;
    setLoading(true); setError(null);
    rpc('servicesCatalog')
      .then((r) => setRemote((r.items || []).filter((x: any) => x.on !== false)))
      .catch((e) => setError(e))
      .finally(() => setLoading(false));
  }, [config, tick, on]);

  if (!on) return <div className="empty">شارژ و خدمات در این نسخه فعال نیست</div>;

  const items = configured.length ? configured : remote;
  if (loading) return <div><Skeleton h={62} style={{ marginBottom: 8 }} /><Skeleton h={62} /></div>;
  if (error && !items.length) return <ErrorBox error={error} onRetry={() => setTick((t) => t + 1)} />;
  if (!items.length) return <div className="empty">خدمتی از سرور نیامده</div>;

  const start = async (it: any) => {
    if (paying) return;
    setPaying(true); setPayErr(null);
    try {
      const c = await rpc('createCheckout', { serviceId: it.id, product: it.catalog || '', amount: 0 });
      if (c.url) { setPick(null); openLink(c.url); } else toast('لینک پرداخت نیامد');
    } catch (e: any) {
      setPayErr(e);
    } finally {
      setPaying(false);
    }
  };

  return (
    <div>
      {items.map((it: any) => (
        <Card key={it.id || it.title} className="row" onClick={() => { setPayErr(null); setPick(it); }}>
          <i className="tc"><Icon name={it.icon || 'bolt'} /></i>
          <div className="tx"><div className="tt">{it.title}</div><div className="sb">{it.sub}</div></div>
          <Icon name="chev" size={18} />
        </Card>
      ))}

      <Sheet open={!!pick} onClose={() => setPick(null)} title={pick ? pick.title : ''}>
        {pick && (
          <>
            <div className="dl">{pick.sub}</div>
            <div className="card" style={{ marginTop: 12 }}>
              <div className="detail"><span>روش پرداخت</span><b>{pick.method || 'درگاه بانکی'}</b></div>
              {pick.catalog ? <div className="detail"><span>کد محصول</span><b>{pick.catalog}</b></div> : null}
            </div>
            {payErr ? <ErrorBox error={payErr} onRetry={() => start(pick)} /> : null}
            <div className="note">
              پرداخت در مرورگر امن بانکی انجام می‌شود و پس از بازگشت، نتیجه در کت ثبت می‌گردد.
            </div>
            <div className="acts">
              <button className="b p" disabled={paying} onClick={() => start(pick)}>
                {paying ? 'در حال آماده‌سازی…' : 'ادامه به پرداخت'}
              </button>
              <button className="b g" onClick={() => setPick(null)}>بستن</button>
            </div>
          </>
        )}
      </Sheet>
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── ads ──────────────────────────────────────────────────────────── */

export function Ads({ toast }: Ctx) {
  const config = useConfig();
  const on = featureOn(config, 'market', true);
  const [tab, setTab] = useState<'buy' | 'mine'>('buy');
  const [ads, setAds] = useState<any[]>([]);
  const [mine, setMine] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [adsError, setAdsError] = useState<any>(null);
  const [mineError, setMineError] = useState<any>(null);
  const [kind, setKind] = useState(0);
  const [handle, setHandle] = useState('');
  const [listingId, setListingId] = useState('');
  const [days, setDays] = useState('7');
  const [busy, setBusy] = useState(false);
  const [myItems, setMyItems] = useState<any[]>([]);
  const [cancelId, setCancelId] = useState<number | null>(null);

  const load = () => {
    if (!on) { setLoading(false); return; }
    setLoading(true); setAdsError(null); setMineError(null);
    Promise.all([
      rpc<any>('ads', { slot: 'home_ads', offset: 0, limit: 20 }).catch((e) => ({ __error: e })),
      rpc<any>('myAds').catch((e) => ({ __error: e })),
    ]).then(([a, m]) => {
      if (a && !a.__error) setAds(a.items || []); else setAdsError(a && a.__error);
      if (m && !m.__error) setMine(m.items || []); else setMineError(m && m.__error);
    }).finally(() => setLoading(false));
    rpc<any>('myItems', { offset: 0, limit: 50 })
      .then((r) => setMyItems((r.items || []).filter((x: any) => x.state === 0)))
      .catch(() => {});
  };
  useEffect(() => { if (on) load(); /* eslint-disable-next-line */ }, [on]);

  if (!on) return <div className="empty">تبلیغات در این نسخه فعال نیست</div>;

  const submit = async () => {
    if (busy) return;
    const d = Math.round(parseNum(days));
    if (!d || d < 1 || d > 365) { toast('مدت تبلیغ باید بین ۱ تا ۳۶۵ روز باشد'); return; }
    const lid = Math.round(parseNum(listingId) || 0);
    const h = handle.replace(/^@/, '').trim();
    if (kind === 0 && !h) { toast('یوزرنیم پروفایل را وارد کنید'); return; }
    if (kind === 1 && !lid) { toast('آگهی موردنظر را انتخاب کنید'); return; }
    setBusy(true);
    try {
      await rpc('buyAd', { kind, handle: h, listingId: lid, days: d });
      toast('تبلیغ ثبت شد');
      setHandle(''); setListingId(''); setTab('mine'); setLoading(true);
      load();
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const cancel = async (adId: number) => {
    if (busy) return;
    setBusy(true);
    try {
      await rpc('cancelAd', { adId });
      toast('تبلیغ لغو شد');
      setCancelId(null);
      load();
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const left = (endsAt: number) => {
    const s = Math.max(0, Number(endsAt || 0) - Math.floor(Date.now() / 1000));
    if (!s) return 'پایان‌یافته';
    return fa(Math.ceil(s / 86400)) + ' روز مانده';
  };

  return (
    <div>
      <div className="seg glass" style={{ ['--n' as any]: 2, ['--i' as any]: tab === 'buy' ? 0 : 1 }}>
        <i />
        <b className={tab === 'buy' ? 'on' : ''} onClick={() => setTab('buy')}>خرید تبلیغ</b>
        <b className={tab === 'mine' ? 'on' : ''} onClick={() => setTab('mine')}>تبلیغ‌های من</b>
      </div>

      {tab === 'buy' && (
        <>
          <Card style={{ padding: 14 }}>
            <Field label="نوع تبلیغ">
              <div className="seg glass" style={{ ['--n' as any]: 2, ['--i' as any]: kind }}>
                <i />
                <b className={kind === 0 ? 'on' : ''} onClick={() => setKind(0)}>پروفایل</b>
                <b className={kind === 1 ? 'on' : ''} onClick={() => setKind(1)}>آگهی</b>
              </div>
            </Field>
            {kind === 0 ? (
              <Field label="یوزرنیم پروفایل" hint="همان حسابی که می‌خواهید تبلیغ شود">
                <input className="in" placeholder="@username" value={handle}
                       onChange={(e) => setHandle(e.target.value)} style={{ textAlign: 'start' }} />
              </Field>
            ) : (
              <>
                {myItems.length > 0 && (
                  <div className="cp" style={{ marginBottom: 8 }}>
                    {myItems.map((it) => (
                      <b key={it.id} className={String(it.id) === listingId ? 'on' : ''}
                         onClick={() => setListingId(String(it.id))}>@{it.handle}</b>
                    ))}
                  </div>
                )}
                <Field label="شناسهٔ آگهی" hint="یا از دارایی‌های بالا یکی را انتخاب کنید">
                  <input className="in" placeholder="123" value={listingId}
                         onChange={(e) => setListingId(e.target.value)} inputMode="numeric" />
                </Field>
              </>
            )}
            <Field label="مدت (روز)" hint="بین ۱ تا ۳۶۵ روز؛ هزینه از کیف پول تومو کسر می‌شود">
              <input className="in" placeholder="۷" value={days} onChange={(e) => setDays(e.target.value)} inputMode="numeric" />
            </Field>
            <button className="b p" style={{ width: '100%' }} disabled={busy} onClick={submit}>
              {busy ? 'در حال ثبت…' : 'ثبت تبلیغ'}
            </button>
          </Card>

          {loading && <Skeleton h={62} style={{ marginTop: 8 }} />}
          {!loading && adsError && <ErrorBox error={adsError} onRetry={load} />}
          {!loading && !adsError && ads.length === 0 && <div className="empty">تبلیغ فعالی در خانه نیست</div>}
          {!loading && ads.map((a: any) => (
            <Card key={a.adId} className="row" onClick={() => a.link && openLink(a.link)}>
              <i className="tc"><Icon name="star" /></i>
              <div className="tx">
                <div className="tt">{a.handle ? '@' + a.handle : 'آگهی #' + a.adId}</div>
                <div className="sb">{left(a.endsAt)} · {a.spendTomo ? tomo(a.spendTomo) + ' تومو' : 'هزینه‌ای ثبت نشده'}</div>
              </div>
              <Icon name="chev" size={18} />
            </Card>
          ))}
        </>
      )}

      {tab === 'mine' && (
        <>
          {loading && <Skeleton h={62} />}
          {!loading && mineError && <ErrorBox error={mineError} onRetry={load} />}
          {!loading && !mineError && mine.length === 0 && (
            <Empty action="خرید تبلیغ" onAction={() => setTab('buy')}>هنوز تبلیغی نخریده‌اید.</Empty>
          )}
          {!loading && mine.map((a: any) => (
            <Card key={a.adId} className="row">
              <i className="tc"><Icon name="star" /></i>
              <div className="tx">
                <div className="tt">{a.handle ? '@' + a.handle : 'آگهی #' + a.adId}</div>
                <div className="sb">{a.slot} · {left(a.endsAt)}</div>
              </div>
              {cancelId === a.adId ? (
                <div style={{ display: 'flex', gap: 6 }}>
                  <button className="b g" style={{ padding: '7px 10px', fontSize: 12 }} disabled={busy} onClick={() => setCancelId(null)}>نه</button>
                  <button className="b p" style={{ padding: '7px 10px', fontSize: 12 }} disabled={busy} onClick={() => cancel(a.adId)}>لغو</button>
                </div>
              ) : (
                <button className="b g" style={{ padding: '7px 12px', fontSize: 12, width: 'auto' }}
                        disabled={busy} onClick={() => setCancelId(a.adId)}>لغو تبلیغ</button>
              )}
            </Card>
          ))}
        </>
      )}
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── premium / stars ─────────────────────────────────────────────── */

export function Premium(ctx: Ctx) {
  const config = useConfig();
  const { toast } = ctx;
  const asList = (v: any): any[] => Array.isArray(v) ? v : (v && Array.isArray(v.items) ? v.items : []);
  const premOn = featureOn(config, 'premium', true) && !purchaseLocked(config, 'premium');
  const starsOn = featureOn(config, 'stars', true) && !purchaseLocked(config, 'stars');
  const prem = premOn ? asList(config && (config.premium || config.premiumPlans)) : [];
  const stars = starsOn ? asList(config && (config.stars || config.starPacks)) : [];
  if (!premOn && !starsOn) {
    const msg = (!featureOn(config, 'premium', true) && !featureOn(config, 'stars', true))
      ? 'پرمیوم و استارز در این نسخه فعال نیست'
      : 'خرید فعلاً بسته است';
    return <div className="empty">{msg}</div>;
  }
  if (!prem.length && !stars.length) return <div className="empty">محصولات از سرور نیامده</div>;
  const price = (p: any) => toman(Number(p.price || p.amount || 0));
  const buyPrem = (p: any) => {
    if (isNative()) { buyPremium(String(p.id || p.plan || 'cat_panel')); return; }
    toast('خرید در نسخهٔ اپ انجام می‌شود');
  };
  const buyStar = (p: any) => {
    if (isNative()) { buyStars(Number(p.count || p.stars || p.amount || 0)); return; }
    toast('خرید در نسخهٔ اپ انجام می‌شود');
  };
  return (
    <div>
      {prem.length > 0 && <div className="sec">پرمیوم</div>}
      {prem.map((p: any) => (
        <Card key={p.id || p.title} className="row" onClick={() => buyPrem(p)}>
          <i className="tc"><Icon name="crown" /></i>
          <div className="tx"><div className="tt">{p.title}</div><div className="sb">{p.sub}</div></div>
          <div className="vl">{price(p)}<small className="sb">تومان</small></div>
        </Card>
      ))}
      {stars.length > 0 && <div className="sec">استارز</div>}
      {stars.map((p: any) => (
        <Card key={p.id || p.title} className="row" onClick={() => buyStar(p)}>
          <i className="tc"><Icon name="star" /></i>
          <div className="tx"><div className="tt">{p.title}</div><div className="sb">{p.sub}</div></div>
          <div className="vl">{price(p)}<small className="sb">تومان</small></div>
        </Card>
      ))}
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── listing detail ───────────────────────────────────────────────── */

function PriceChart({ history }: { history: number[] }) {
  const vals = (history || []).map((v) => Number(v) || 0).filter((v) => v > 0);
  const gid = 'g' + useId().replace(/:/g, '');
  if (vals.length === 0) return <div className="empty">تاریخچه‌ای برای این دارایی ثبت نشده</div>;
  if (vals.length === 1) {
    return (
      <div className="chr">
        <div className="empty" style={{ padding: '34px 0' }}>
          یک قیمت ثبت شده: <b>{tomo(vals[0])} تومو</b>
        </div>
      </div>
    );
  }
  const W = 340, H = 132, P = 10;
  const min = Math.min(...vals), max = Math.max(...vals);
  const pts = vals.map((v, i) => {
    const x = P + (i * (W - 2 * P)) / (vals.length - 1);
    const y = max === min ? H / 2 : H - P - ((v - min) / (max - min)) * (H - 2 * P);
    return [x, y] as const;
  });
  const line = pts.map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' ');
  const area = `${line} L${W - P},${H - P} L${P},${H - P} Z`;
  return (
    <div className="chr">
      <svg viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" style={{ width: '100%', height: 132 }}>
        <defs>
          <linearGradient id={gid} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stopColor="var(--ac)" stopOpacity="0.38" />
            <stop offset="1" stopColor="var(--ac)" stopOpacity="0" />
          </linearGradient>
        </defs>
        <path d={area} fill={`url(#${gid})`} />
        <path d={line} fill="none" stroke="var(--ac2)" strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
      </svg>
      <div className="rg"><span>{tomo(min)}</span><span>{tomo(max)}</span></div>
    </div>
  );
}

export function Listing(ctx: Ctx & { id: number }) {
  const state = useAccount();
  const config = useConfig();
  const on = featureOn(config, 'market', true);
  const { toast, navigate, id } = ctx;
  // Read from cache only: the sheet must not fire a fresh read mid-trade, and
  // the balance shown is what the confirm step is about to spend from.
  const walletBalance = readCache('wallet')?.balance ?? state.walletBalance ?? 0;
  const [l, setL] = useState<any>(() => readCache('listing:' + id));
  const [err, setErr] = useState<any>(null);
  const [bid, setBid] = useState('');
  const [sellPrice, setSellPrice] = useState(() => {
    const cached = readCache('listing:' + id);
    return cached ? String((cached.price || 0) / 1e9) : '';
  });
  const [saleMode, setSaleMode] = useState(0);
  const [days, setDays] = useState(3);
  const [busy, setBusy] = useState(false);
  const [names, setNames] = useState<any[]>([]);
  const [ownerName, setOwnerName] = useState('');
  const [ownerUsername, setOwnerUsername] = useState('');
  const [confirmAction, setConfirmAction] = useState<null | 'accept' | 'cancel'>(null);
  const [targets, setTargets] = useState<any[] | null>(null);
  const [targetKey, setTargetKey] = useState('');
  const [takeback, setTakeback] = useState<null | { quote: any; target: any }>(null);
  const [approve, setApprove] = useState<null | { kind: 'buy' | 'bid'; amount?: number }>(null);

  const load = () => {
    if (!id || !on) return;
    setErr(null);
    rpc<any>('marketListing', { id })
      .then((x) => {
        setL(x);
        writeCache('listing:' + id, x);
        setSellPrice(String((x.price || 0) / 1e9));
        if (x.saleMode === 1) setSaleMode(1);
      })
      .catch((e) => setErr(e));
    rpc<any>('myUsernames')
      .then((r) => setNames(r.entries || []))
      .catch(() => {});
  };
  useEffect(() => { load(); /* eslint-disable-next-line */ }, [id]);
  useEffect(() => onMarketUpdate(() => load()), [id]);
  useEffect(() => onReconnect(() => load()), [id]);
  useEffect(() => {
    if (!on || !l || l.state !== 4) { setTargets(null); return; }
    let alive = true;
    rpc<any>('attachTargets')
      .then((r) => { if (alive) setTargets(r.items || []); })
      .catch(() => { if (alive) setTargets([]); });
    return () => { alive = false; };
  }, [l?.state, l?.id]);
  useEffect(() => {
    if (!on || !l || !l.ownerId) { setOwnerName(''); setOwnerUsername(''); return; }
    let alive = true;
    rpc<any>('getUsers', { ids: [Number(l.ownerId)] })
      .then((r) => {
        if (!alive) return;
        setOwnerName(r.users?.[0]?.name || '');
        setOwnerUsername(r.users?.[0]?.username || '');
      })
      .catch(() => {});
    return () => { alive = false; };
  }, [l?.ownerId]);

  if (!on) return <div className="empty">بازار در این نسخه فعال نیست</div>;
  if (!id) return <div className="empty">این آگهی پیدا نشد</div>;
  if (err) return <ErrorBox error={err} onRetry={load} />;
  if (!l) return (
    <div>
      <Skeleton h={80} style={{ marginBottom: 10 }} />
      <Skeleton h={132} style={{ marginBottom: 10 }} />
      <Skeleton h={180} />
    </div>
  );

  const me = Number(state.id || 0);
  const owner = Number(l.ownerId) === me;
  const active = l.state === 0;
  const auction = l.saleMode === 1;
  const ends = l.endsAt ? new Intl.DateTimeFormat('fa-IR', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(l.endsAt * 1000)) : '';

  const attached = names.some((n) => n.username === l.handle && n.collectible);

  const attachTo = async (t: any) => {
    if (busy) return;
    setBusy(true);
    try {
      await rpc('attachUsername', {
        username: l.handle,
        target: t.kind === 0 ? 0 : 1,
        channelId: t.kind === 0 ? 0 : t.id,
      });
      toast('نام به ' + (t.kind === 0 ? 'حساب شما' : (t.title || 'کانال/گروه')) + ' وصل شد');
      setTakeback(null);
      navigate('profile');
    } catch (e: any) {
      if (errorCode(e) === 'CAT_USERNAME_TAKEBACK_REQUIRED') {
        try {
          const q = await rpc<any>('takebackQuote');
          setTakeback({ quote: q, target: t });
        } catch (e2: any) {
          toast(errorText(e2));
        }
      } else {
        toast(errorText(e));
      }
    } finally {
      setBusy(false);
    }
  };

  const doTakeback = async () => {
    if (!takeback || busy) return;
    setBusy(true);
    try {
      await rpc('takeback', { username: l.handle });
      toast('نام با خرید بازگشتی برداشته شد');
    } catch (e: any) {
      toast(errorText(e));
      setBusy(false);
      return;
    }
    setBusy(false);
    attachTo(takeback.target);
  };

  const act = async (method: string, args: any, okText: string, after?: () => void) => {
    if (busy) return;
    setBusy(true);
    try {
      const res = await rpc<any>(method, args);
      toast(okText);
      if (after) after();
      else if (res && res.id) setL(res);
      else load();
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      <Card className="wl">
        <Avatar id={Number(l.ownerId)} name={l.handle} size={56} src={owner ? state.photo : undefined} />
        <div className="tx">
          <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>@{l.handle}</div>
          <div className="sb">{KIND_LABEL[l.kind] || 'دارایی'} · {STATE_LABEL[l.state] || ''}</div>
        </div>
        <div className="wlv">
          <div className="wlx">
            <b style={{ display: 'flex', alignItems: 'center', gap: 4, justifyContent: 'center' }}>{l.price ? <LottieIcon name="tomo" size={14} /> : null}{l.price ? tomo(l.price) : '—'}</b>
            <span>تومو{l.price ? ' · ≈ ' + tomanOf(l.price) + ' تومان' : ''}</span>
          </div>
        </div>
      </Card>

      <div className="sec">تغییرات قیمت</div>
      <Card style={{ padding: 12 }}>
        <PriceChart history={l.history || []} />
      </Card>

      <div className="card">
        <div className="fact" style={l.ownerId ? { cursor: 'pointer' } : undefined}
             onClick={() => { if (l.ownerId) openProfile(l.ownerId); }}>
          <span>مالک</span>
          <b style={{ direction: 'ltr' }}>{ownerUsername ? '@' + ownerUsername : (ownerName || (l.owner ? l.owner.slice(0, 8) + '…' : '—'))}{l.ownerId ? ' ›' : ''}</b>
        </div>
        <div className="fact"><span>نوع فروش</span><b>{auction ? 'حراج' : 'قیمت ثابت'}</b></div>
        {l.source ? <div className="fact"><span>منبع</span><b>{l.source === 'channel' ? 'کانال' : l.source === 'group' ? 'گروه' : 'حساب'}{l.originTitle ? ' · ' + l.originTitle : ''}</b></div> : null}
        {l.feePercent > 0 ? (
          <div className="fact">
            <span>کارمزد</span>
            <b>{fa(l.feePercent)}٪{auction ? ' (بر اساس قیمت پایه)' : ''}</b>
          </div>
        ) : null}
        {l.feePercent === 15 ? (
          <div className="note" style={{ textAlign: 'start', margin: '0 0 4px' }}>۱۵٪ شامل ۵٪ فروش و ۱۰٪ کارمزد تسلیم از کانال/گروه است.</div>
        ) : null}
        {l.netAmount > 0 ? <div className="fact"><span>دریافتی فروشنده</span><b>{tomo(l.netAmount)} تومو</b></div> : null}
        {auction && <div className="fact"><span>بالاترین پیشنهاد</span><b>{tomo(l.topBid)} تومو</b></div>}
        {auction && <div className="fact"><span>تعداد پیشنهاد</span><b>{fa(l.bidCount)}</b></div>}
        {ends && <div className="fact"><span>پایان</span><b>{ends}</b></div>}
        {l.myBid > 0 && <div className="fact"><span>پیشنهاد شما</span><b>{tomo(l.myBid)} تومو</b></div>}
        {l.state === 3 && <div className="fact"><span>وضعیت</span><b>مهلت تمام شده؛ قابل خرید یا پیشنهاد نیست</b></div>}
        {l.state === 4 && <div className="fact"><span>وضعیت</span><b>از بازار برداشته شده و در دارایی‌های شماست</b></div>}
      </div>

      {l.offers && l.offers.length > 0 && (
        <>
          <div className="sec">پیشنهادها</div>
          {l.offers.map((o: any, i: number) => (
            <Card key={i} className="row">
              <div className="tx">
                <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>@{o.handle}{o.me ? ' ★' : ''}</div>
                <div className="sb">{o.ago}</div>
              </div>
              <div className="vl">{tomo(o.amount)}<small className="sb">تومو</small></div>
            </Card>
          ))}
        </>
      )}

      <div className="acts">
        {active && !owner && !auction && (
          <button className="b p" disabled={busy} onClick={() => setApprove({ kind: 'buy' })}>
            خرید با {tomo(l.price)} تومو · {tomanOf(l.price)} تومان
          </button>
        )}
        {active && !owner && auction && (
          <div>
            <Field label="مبلغ پیشنهاد (تومو / تومان)" hint="باید از بالاترین پیشنهاد بیشتر باشد">
              <input className="in" placeholder="مثلاً ۱۲۰۰" value={bid} onChange={(e) => setBid(e.target.value)} inputMode="decimal" />
              {bid ? <div className="hint">≈ {tomanOf(Math.round(parseNum(bid) * 1e9))} تومان</div> : null}
            </Field>
            <button className="b p" style={{ width: '100%' }} disabled={busy} onClick={() => {
              const amount = parseNum(bid);
              if (!isFinite(amount) || amount <= 0) { toast('مبلغ پیشنهاد را وارد کنید'); return; }
              // topBid is a nanoton count, so an exact comparison — see send().
              if (BigInt(Math.round(amount * 1e9)) <= nanoOf(l.topBid)) { toast('پیشنهاد باید از بالاترین پیشنهاد بیشتر باشد'); return; }
              setApprove({ kind: 'bid', amount: Math.round(amount * 1e9) });
            }}>ثبت پیشنهاد</button>
          </div>
        )}
        {l.myBid > 0 && (
          <button className="b g" disabled={busy} onClick={() => act('withdraw', { id: l.id }, 'پیشنهاد پس گرفته شد')}>
            پس گرفتن پیشنهاد
          </button>
        )}
        {owner && auction && l.topBid > 0 && l.state !== 1 && (
          <button className="b p" disabled={busy} onClick={() => setConfirmAction('accept')}>
            تسویه با بالاترین پیشنهاد ({tomo(l.topBid)} تومو)
          </button>
        )}
        {owner && active && (
          <button className="b g" disabled={busy} onClick={() => {
            if (l.bidCount > 0) { setConfirmAction('cancel'); return; }
            act('cancelListing', { id: l.id }, 'آگهی برداشته شد؛ دارایی در دارایی‌های شما ماند');
          }}>
            برداشتن از فروش
          </button>
        )}
      </div>

      {confirmAction && (
        <Card style={{ padding: 14 }}>
          <div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal' }}>
            {confirmAction === 'accept'
              ? 'با بالاترین پیشنهاد تسویه شود؟ سایر پیشنهادها آزاد می‌شوند و آگهی بسته می‌شود.'
              : 'این حراج پیشنهاد باز دارد؛ با لغو، همهٔ پیشنهادها آزاد می‌شوند و دارایی نزد شما می‌ماند.'}
          </div>
          <div className="acts half" style={{ marginTop: 12 }}>
            <button className="b g" disabled={busy} onClick={() => setConfirmAction(null)}>انصراف</button>
            <button className="b p" disabled={busy} onClick={() => {
              const what = confirmAction;
              setConfirmAction(null);
              if (what === 'accept') act('acceptBid', { id: l.id }, 'با بالاترین پیشنهاد تسویه شد');
              else act('cancelListing', { id: l.id }, 'آگهی برداشته شد؛ دارایی در دارایی‌های شما ماند');
            }}>تایید</button>
          </div>
        </Card>
      )}

      <ConfirmTx
        open={!!approve}
        title={approve?.kind === 'buy' ? 'تأیید خرید' : 'تأیید پیشنهاد'}
        intro={approve?.kind === 'buy'
          ? 'مبلغ از کیف پول تومو کسر می‌شود و دارایی همین حالا به کیف پول شما می‌آید؛ بعد از آن می‌توانید وصل یا آگهی کنید.'
          : 'مبلغ تا پایان حراج در کیف پول شما قفل می‌ماند. اگر پیشنهادتان اول نشود یا حراج بدون تسویه تمام شود، خودکار آزاد می‌گردد.'}
        rows={approve ? [
          { label: 'دارایی', value: '@' + l.handle },
          { label: approve.kind === 'buy' ? 'مبلغ پرداخت' : 'مبلغ پیشنهاد', value: tomo(approve.kind === 'buy' ? l.price : (approve.amount || 0)) + ' تومو' },
          { label: 'کیف پول شما', value: tomo(walletBalance) + ' تومو' },
        ] : []}
        fee={null}
        warning={approve?.kind === 'buy'
          ? 'پس از تأیید، این دارایی در «دارایی‌های من» است. فروش آن یک آگهی جداست.'
          : 'پیشنهاد یک تعهد است؛ مبلغ تا تسویه یا آزادشدن رزرو می‌ماند.'}
        busy={busy}
        onClose={() => setApprove(null)}
        onConfirm={() => {
          const a = approve;
          setApprove(null);
          if (!a) return;
          if (a.kind === 'buy') act('buy', { id: l.id }, 'خرید انجام شد؛ در دارایی‌های شماست', () => navigate('mystore'));
          else act('bid', { id: l.id, amount: a.amount }, 'پیشنهاد ثبت شد');
        }}
      />

      {owner && l.state === 4 && (
        <>
          <div className="sec">وصل کردن نام به حساب یا کانال</div>
          <Card style={{ padding: 14 }}>
            <div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal', marginBottom: 10 }}>
              می‌توانید یوزرنیمی که مالک آن هستید را به کانال یا حسابی وصل کنید. وصل‌کردن
              یوزرنیم اصلی را عوض نمی‌کند؛ نام به‌صورت کلکسیونی کنار آن می‌نشیند.
            </div>
            {attached && (
              <div className="hint" style={{ marginBottom: 10 }}>
                این نام از قبل به یک حساب یا کانال وصل است. برای تغییر مقصد، اول از صفحهٔ
                «یوزرنیم‌های من» آن را قطع کنید.
              </div>
            )}
            {!attached && targets === null && <Skeleton h={44} />}
            {!attached && targets !== null && targets.length === 0 && (
              <div className="hint">مقصدی برای وصل پیدا نشد. کانال باید از قبل عمومی و با یوزرنیم باشد.</div>
            )}
            {!attached && targets !== null && targets.length > 0 && (
              <>
                <div className="field" style={{ marginBottom: 8 }}>
                  <label>مقصد</label>
                  <TargetSelect targets={targets} value={targetKey} onChange={setTargetKey} disabled={busy} />
                </div>
                <button
                  className="b p"
                  style={{ width: '100%' }}
                  disabled={busy || !targetKey}
                  onClick={() => { const t = targetOf(targets, targetKey); if (t) attachTo(t); }}
                >
                  وصل کردن
                </button>
              </>
            )}
            {takeback && (
              <div className="offline" style={{ display: 'block', marginTop: 10, lineHeight: 2 }}>
                <b>این نام سابقهٔ خرید ندارد؛ هزینهٔ انتقال به زنجیره پرداخت نشده.</b>
                <div style={{ marginTop: 6 }}>
                  {/* One number: the server reports gas_fee 0 because the same
                      transfer fee is charged by both buttons, so listing a
                      separate "کارمزد شبکه" row would invent a second price. */}
                  هزینهٔ انتقال: <b>{tomo(takeback.quote.purchasePrice)} تومو</b>
                  {takeback.quote.gasFee > 0
                    ? <><br />کارمزد شبکه: {tomo(takeback.quote.gasFee)} تومو
                      <br />جمع: <b>{tomo(takeback.quote.total)} تومو</b></>
                    : null}
                </div>
                <div className="acts half" style={{ marginTop: 10 }}>
                  <button className="b g" disabled={busy} onClick={() => setTakeback(null)}>انصراف</button>
                  <button className="b p" disabled={busy} onClick={doTakeback}>پرداخت و برداشتن</button>
                </div>
              </div>
            )}
          </Card>
        </>
      )}

      {owner && l.state !== 1 && (
        <>
          <div className="sec">{active ? 'ویرایش آگهی' : l.state === 4 ? 'فروش / حراج' : 'تجدید آگهی'}</div>
          <Card style={{ padding: 14 }}>
            {active && l.bidCount > 0 && (
              <div className="hint" style={{ marginBottom: 10 }}>
                این آگهی پیشنهاد باز دارد؛ برای ویرایش، اول پیشنهادها را پس بگیرید یا با بالاترین پیشنهاد تسویه کنید.
              </div>
            )}
            <Field label="قیمت پایه (تومو)" hint="کف بازار ۲۵۰٬۰۰۰ تومو است؛ پیشنهادها از همین عدد بالا می‌روند">
              <input className="in" placeholder={fa(250000)} value={sellPrice} onChange={(e) => setSellPrice(e.target.value)} inputMode="decimal" disabled={active && l.bidCount > 0} />
              {sellPrice ? <div className="hint">≈ {tomanOf(Math.round(parseNum(sellPrice) * 1e9))} تومان</div> : null}
            </Field>
            {/* Username listings are auctions only: the server forces
                sale_mode=auction and refuses a zero deadline. Offering "قیمت
                ثابت" here sent saleMode 0 with endsAt 0 and produced a bare
                INPUT_REQUEST_INVALID the seller could not act on. */}
            <Field label="نوع فروش" hint="هر آگهی نام، حراج است؛ قیمت را برندهٔ بالاترین پیشنهاد می‌پردازد">
              <div className="seg glass" style={{ ['--n' as any]: 1, ['--i' as any]: 0 }}>
                <i />
                <b className="on">حراج</b>
              </div>
            </Field>
            <Field label="مدت حراج" hint="بر حسب روز؛ بین ۱ تا ۳۰ روز">
              <input className="in" placeholder="۳" value={days} onChange={(e) => setDays(Math.round(parseNum(e.target.value)) || 1)} inputMode="numeric" />
            </Field>
            <button
              className="b p" style={{ width: '100%' }} disabled={busy || (active && l.bidCount > 0)}
              onClick={() => {
                const value = parseNum(sellPrice);
                if (!isFinite(value) || value <= 0) { toast('قیمت را وارد کنید'); return; }
                // 9e18 is past 2^53, so this guard itself could be rounded.
                if (!Number.isSafeInteger(Math.round(value * 1e9))) { toast('قیمت بیش از حد بزرگ است'); return; }
                const d = Math.round(Number(days) || 0);
                if (d < 1 || d > 30) { toast('مدت حراج باید بین ۱ تا ۳۰ روز باشد'); return; }
                // The server accepts auctions only and refuses a zero deadline,
                // so both fields are always sent; saleMode is no longer a choice.
                act('sell', {
                  id: l.id,
                  price: Math.round(value * 1e9),
                  saleMode: 1,
                  endsAt: Math.floor(Date.now() / 1000) + d * 86400,
                }, active ? 'آگهی به‌روز شد' : 'آگهی ثبت شد');
              }}
            >
              {active ? 'به‌روزرسانی آگهی' : 'ثبت آگهی'}
            </button>
          </Card>
        </>
      )}

      <div className="note">قیمت‌ها به <b>تومو</b> هستند؛ هر ۱ تومو = ۱ تومان و تومو واحد پول داخلی وایب چین است. استارز قابل نقدشدن نیست و پرداخت واقعی از درگاه وب انجام می‌شود.</div>
      <div style={{ height: 20 }} />
    </div>
  );
}

/* ── activity ─────────────────────────────────────────────────────── */

export function Activity({ navigate }: Ctx) {
  const config = useConfig();
  const on = featureOn(config, 'market', true);
  const [items, setItems] = useState(() => marketEvents());
  const [tab, setTab] = useState<'all' | 'sale' | 'bid'>('all');
  const [confirmClear, setConfirmClear] = useState(false);

  useEffect(() => {
    markActivitySeen();
    return subscribeActivity(() => setItems(marketEvents()));
  }, []);
  useEffect(() => { markActivitySeen(); }, [items.length]);

  if (!on) return <div className="empty">رویدادهای بازار در این نسخه فعال نیست</div>;

  const shown = items.filter((e) => tab === 'all'
    ? true
    : tab === 'sale' ? e.type === 1 : e.type === 2);
  const when = (ts: number) => new Intl.DateTimeFormat('fa-IR', { dateStyle: 'short', timeStyle: 'short' })
    .format(new Date(ts));

  return (
    <div>
      <div className="seg glass" style={{ ['--n' as any]: 3, ['--i' as any]: tab === 'all' ? 0 : tab === 'sale' ? 1 : 2 }}>
        <i />
        <b className={tab === 'all' ? 'on' : ''} onClick={() => setTab('all')}>همه</b>
        <b className={tab === 'sale' ? 'on' : ''} onClick={() => setTab('sale')}>فروش</b>
        <b className={tab === 'bid' ? 'on' : ''} onClick={() => setTab('bid')}>پیشنهاد</b>
      </div>

      {shown.length === 0 ? (
        <Empty action="رفتن به بازار" onAction={() => navigate('market')}>
          رویدادی ثبت نشده؛ با خرید، فروش یا پیشنهاد در بازار، همین‌جا می‌بینی.
        </Empty>
      ) : shown.map((e) => (
        <Card key={e.id} className="row" onClick={() => e.listingId > 0 && navigate('listing/' + e.listingId)}>
          <i className="tc" style={{ color: e.type === 1 ? 'var(--ac2)' : 'var(--fg)' }}>
            <Icon name={e.type === 1 ? 'tag' : e.type === 2 ? 'trophy' : e.type === 5 ? 'lock' : 'bell'} />
          </i>
          <div className="tx">
            <div className="tt">
              {marketEventLabel(e.type)}
              {e.handle ? <span style={{ direction: 'ltr', display: 'inline-block', marginInlineStart: 6, color: 'var(--mu)', fontWeight: 500 }}>@{e.handle}</span> : null}
            </div>
            <div className="sb">{when(e.at)}{e.amount ? ' · ' + tomo(e.amount) + ' تومو' : ''}</div>
          </div>
          {e.listingId > 0 ? <Icon name="chev" size={18} /> : null}
        </Card>
      ))}

      {items.length > 0 && (
        <div style={{ marginTop: 12 }}>
          {confirmClear ? (
            <div className="acts half">
              <button className="b g" onClick={() => setConfirmClear(false)}>انصراف</button>
              <button className="b p" onClick={() => { clearActivity(); setConfirmClear(false); }}>پاک کردن</button>
            </div>
          ) : (
            <button className="b g" style={{ display: 'block', margin: '0 auto' }} onClick={() => setConfirmClear(true)}>
              پاک کردن رویدادها
            </button>
          )}
        </div>
      )}
      <div style={{ height: 20 }} />
    </div>
  );
}
