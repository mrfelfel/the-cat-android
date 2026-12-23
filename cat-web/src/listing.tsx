/* One listing: the asset, its seller, the auction, and the bidders.
 *
 * Split out of screens.tsx because it is the only screen with a write that
 * mutates shared state (a bid changes the listing, the wallet and the
 * inventory at once). Keeping it beside the data layer that owns those writes
 * is what makes the optimistic path readable.
 */

import React, { useEffect, useId, useMemo, useRef, useState } from 'react';
import { rpc, openProfile } from './bridge';
import { fa, toman, tomo, tomanOf, nanoOf, parseNum, positive, tomoToNano, nanoToTomoString } from './data';
import { featureOn } from './access';
import { readCache } from './cache';
import { errorText, errorCode } from './errors';
import {
  FLOOR_TOMO, BID_STEP_TOMO, QUICK_BID_TOMO, MIN_AUCTION_HOURS, MAX_AUCTION_DAYS, NANO,
  AUCTION_CUSHION_SEC, sortOffers, attachedEntry, attachName,
  useListing, useListingStatus, loadListing, loadInventory, useInventory, putListing,
  getListing, holdListing, bidListing, withdrawBid, buyListing, acceptTopBid,
} from './trade';
import { useAccount, useConfig } from './store';
import { Card, Field, Skeleton, Avatar, ErrorBox, ConfirmTx, Sheet, TargetSelect, targetOf } from './ui';
import LottieIcon from './LottieIcon';

type Ctx = {
  navigate: (route: string) => void;
  toast: (msg: string) => void;
};

function PriceChart({ history }: { history: number[] }) {
  const vals = (history || []).map((v) => Number(v) || 0).filter((v) => v > 0);
  const gid = 'g' + useId().replace(/:/g, '');
  if (vals.length === 0) return <div className="empty">تاریخچه‌ای برای این دارایی ثبت نشده</div>;
  if (vals.length === 1) {
    return (
      <div className="chr">
        <div className="empty" style={{ padding: '34px 0' }}>
          یک قیمت ثبت‌شده: <b>{tomo(vals[0])} تومو</b>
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

/** The smallest acceptable next bid, computed exactly.
 *
 * Both terms are nanoton counts past 2^53, so the old `Math.floor(top/NANO)`
 * on a Number lost the low digits and could land one step below the server's
 * own floor — the bid was then rejected with BID_TOO_LOW on a number the page
 * had itself suggested.
 */
function minBidTomo(topBidNano: unknown): number {
  const topTomo = Number(nanoOf(topBidNano) / 1000000000n);
  return Math.max(FLOOR_TOMO, topTomo + BID_STEP_TOMO);
}

export function Listing(ctx: Ctx & { id: number }) {
  const state = useAccount();
  const config = useConfig();
  const on = featureOn(config, 'market', true);
  const { toast, navigate, id } = ctx;
  const l = useListing(id);
  const status = useListingStatus(id);
  const inv = useInventory();
  const walletBalance = readCache('wallet')?.balance ?? state.walletBalance ?? 0;

  const [bidOpen, setBidOpen] = useState(false);
  const [bid, setBid] = useState('');
  const [sellPrice, setSellPrice] = useState('');
  const [unit, setUnit] = useState<'h' | 'd'>('h');
  const [amount, setAmount] = useState('6');
  const [details, setDetails] = useState(false);
  const [allOffers, setAllOffers] = useState(false);
  const [ownerName, setOwnerName] = useState('');
  const [ownerUsername, setOwnerUsername] = useState('');
  const [confirmAccept, setConfirmAccept] = useState(false);
  const [targets, setTargets] = useState<any[] | null>(null);
  const [targetKey, setTargetKey] = useState('');
  const [takeback, setTakeback] = useState<null | { quote: any; target: any }>(null);
  const [approve, setApprove] = useState<null | { kind: 'buy' | 'bid'; amount?: bigint }>(null);
  const [saving, setSaving] = useState<null | 'sell' | 'attach' | 'takeback'>(null);
  // The chain writes below are optimistic, so the page no longer blocks on
  // them — but a second tap while the first is still on the wire would place
  // two bids. This guards the tap, not the UI.
  const writing = useRef(false);

  useEffect(() => { loadListing(id); loadInventory(); }, [id]);
  // A market push refreshes the listings a screen has open; nothing else.
  useEffect(() => holdListing(id), [id]);

  // Seed the price field from the listing, but only once per listing id: the
  // user's own edits must survive the background refresh that follows a write.
  useEffect(() => {
    setSellPrice(priceSeed(id));
  }, [id]);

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

  const offers = useMemo(() => sortOffers(l?.offers || []), [l?.offers]);

  if (!on) return <div className="empty">بازار در این نسخه فعال نیست</div>;
  if (!id) return <div className="empty">این آگهی پیدا نشد</div>;
  if (status.error && !l) return <ErrorBox error={status.error} onRetry={() => loadListing(id, true)} />;
  if (!l) {
    return (
      <div>
        <Skeleton h={80} style={{ marginBottom: 10 }} />
        <Skeleton h={132} style={{ marginBottom: 10 }} />
        <Skeleton h={180} />
      </div>
    );
  }

  const me = Number(state.id || 0);
  const owner = Number(l.ownerId) === me;
  const active = l.state === 0;
  const auction = l.saleMode === 1;
  const ends = l.endsAt
    ? new Intl.DateTimeFormat('fa-IR', { dateStyle: 'short', timeStyle: 'short' })
        .format(new Date(l.endsAt * 1000))
    : '';
  const attached = !!attachedEntry(inv.names, l.handle);

  // Kept as the server sent it (a decimal string, exact past 2^53); only the
  // formatted display path and the wallet arithmetic convert.
  const askPrice = auction ? (l.topBid || l.price || 0) : (l.price || 0);
  const minBid = minBidTomo(l.topBid);
  const bidTomo = parseNum(bid);
  const bidOk = isFinite(bidTomo) && bidTomo >= minBid;
  // A bid is compared against the account's free wallet, not against the sum
  // of every balance the page happens to hold.
  // Exact: the wallet holds nanoton counts past 2^53 and the shortfall is
  // compared against them, not against a rounded double.
  const bidNano = bidOk ? tomoToNano(bidTomo) : 0n;
  const shortBy = bidNano > nanoOf(walletBalance) ? Number(bidNano - nanoOf(walletBalance)) : 0;

  const bump = (delta: number) => {
    const base = isFinite(bidTomo) && bidTomo > 0 ? bidTomo : minBid;
    setBid(String(Math.max(minBid, base + delta)));
  };

  const openBid = () => {
    setBid(String(minBid));
    setBidOpen(true);
  };

  const attachTo = async (t: any) => {
    if (saving) return;
    setSaving('attach');
    try {
      await attachName(l.handle, t);
      toast('نام به ' + (t.kind === 0 ? 'حساب شما' : (t.title || 'کانال/گروه')) + ' وصل شد');
      setTakeback(null);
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
      setSaving(null);
    }
  };

  const doTakeback = async () => {
    if (!takeback || saving) return;
    setSaving('takeback');
    try {
      await rpc('takeback', { username: l.handle });
      toast('نام با خرید بازگشتی برداشته شد');
    } catch (e: any) {
      toast(errorText(e));
      setSaving(null);
      return;
    }
    setSaving(null);
    attachTo(takeback.target);
  };

  const hours = unit === 'h'
    ? Math.round(parseNum(amount) || 0)
    : Math.round(parseNum(amount) || 0) * 24;
  const windowOk = hours >= MIN_AUCTION_HOURS && hours <= MAX_AUCTION_DAYS * 24;

  const submitSell = async () => {
    const value = parseNum(sellPrice);
    if (!isFinite(value) || value <= 0) { toast('قیمت را وارد کن'); return; }
    if (value < FLOOR_TOMO) { toast('قیمت پایه باید از کف ' + toman(FLOOR_TOMO) + ' تومو کمتر نباشد'); return; }
    if (tomoToNano(value) <= 0n) { toast('قیمت بیش از حد بزرگ است'); return; }
    if (!windowOk) { toast('مدت حراج باید بین ' + fa(MIN_AUCTION_HOURS) + ' ساعت و ' + fa(MAX_AUCTION_DAYS) + ' روز باشد'); return; }
    if (saving) return;
    setSaving('sell');
    try {
      const res = await rpc<any>('sell', {
        id: l.id,
        price: tomoToNano(value),
        saleMode: 1,
        endsAt: Math.floor(Date.now() / 1000) + hours * 3600 + AUCTION_CUSHION_SEC,
      });
      toast(active ? 'آگهی به روز شد' : 'آگهی ثبت شد');
      if (res && res.id) putListing(id, res);
      loadListing(id, true);
      loadInventory(true);
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      setSaving(null);
    }
  };

  /** Runs one chain write, refusing a second tap until the first settles. */
  const once = async (label: string, run: () => Promise<any>) => {
    if (writing.current) return;
    writing.current = true;
    try {
      await run();
      toast(label);
    } catch (e: any) {
      toast(errorText(e));
    } finally {
      writing.current = false;
    }
  };

  const placeBid = (amountNano: bigint) =>
    once('پیشنهاد ثبت شد', () => bidListing(l.id, amountNano));

  const withdraw = () =>
    once('پیشنهاد پس گرفته شد', () => withdrawBid(l.id));

  const settle = () => {
    setConfirmAccept(false);
    return once('با بالاترین پیشنهاد تسویه شد', () => acceptTopBid(l.id));
  };

  const cancelListing = () =>
    once('آگهی برداشته شد؛ دارایی در دارایی‌های شما ماند', async () => {
      const res = await rpc<any>('cancelListing', { id: l.id });
      if (res && res.id) putListing(id, res);
      loadListing(id, true);
      loadInventory(true);
    });

  const shownOffers = allOffers ? offers : offers.slice(0, 5);

  return (
    <div>
      {/* 1. the name itself */}
      <Card className="wl">
        <Avatar id={Number(l.ownerId)} name={l.handle} size={56} src={owner ? state.photo : undefined} />
        <div className="tx">
          <div className="tt" style={{ direction: 'ltr', textAlign: 'start', fontSize: 20 }}>@{l.handle}</div>
          <div className="sb">
            {auction ? 'حراج' : 'فروش'}
            {l.bidCount ? ' · ' + fa(l.bidCount) + ' پیشنهاد' : ''}
            {l.state === 3 ? ' · مهلت تمام شده' : ''}
            {l.state === 4 ? ' · مالکیت شما' : ''}
          </div>
        </div>
        <div className="wlv">
          <div className="wlx">
            <b style={{ display: 'flex', alignItems: 'center', gap: 4, justifyContent: 'center' }}>
              {askPrice ? <LottieIcon name="tomo" size={14} /> : null}{askPrice ? tomo(askPrice) : '⋯'}
            </b>
            <span>{askPrice ? 'تومو · ≈ ' + tomanOf(askPrice) + ' تومان' : 'تومو'}</span>
          </div>
        </div>
      </Card>

      {/* 2. seller details, collapsed */}
      <Card style={{ padding: '4px 14px' }}>
        <div className="fact" style={{ cursor: 'pointer' }} onClick={() => setDetails((v) => !v)}>
          <span>فروشنده</span>
          <b>
            {owner ? 'شما' : (ownerUsername ? '@' + ownerUsername : (ownerName || (l.owner ? l.owner.slice(0, 8) + '…' : '⋯')))}
            {!owner && l.feePercent ? ' · سهم ' + fa(100 - Number(l.feePercent)) + '٪' : ''}
            {details ? '⌃' : '⌄'}
          </b>
        </div>
        {details && (
          <>
            <div className="fact" style={l.ownerId ? { cursor: 'pointer' } : undefined}
              onClick={() => { if (l.ownerId) openProfile(l.ownerId); }}>
              <span>پروفایل</span>
              <b style={{ direction: 'ltr' }}>{l.ownerId ? 'بازکردن ›' : '⋯'}</b>
            </div>
            <div className="fact"><span>نوع فروش</span><b>{auction ? 'حراج' : 'قیمت ثابت'}</b></div>
            {l.source ? <div className="fact"><span>منبع</span><b>{l.source === 'channel' ? 'کانال' : l.source === 'group' ? 'گروه' : 'حساب'}{l.originTitle ? ' · ' + l.originTitle : ''}</b></div> : null}
            {l.feePercent > 0 ? (
              <div className="fact">
                <span>کارمزد</span>
                <b>{fa(l.feePercent)}٪{auction ? ' (بر اساس قیمت پایه)' : ''}</b>
              </div>
            ) : null}
            {l.netAmount > 0 ? <div className="fact"><span>دریافتی فروشنده</span><b>{tomo(l.netAmount)} تومو</b></div> : null}
            {ends ? <div className="fact"><span>پایان</span><b>{ends}</b></div> : null}
            {positive(l.myBid) ? <div className="fact"><span>پیشنهاد شما</span><b>{tomo(l.myBid)} تومو</b></div> : null}
            {owner && l.state !== 0 && (
              <div className="fact">
                <span>وضعیت</span>
                <b>{attached ? 'روی حساب شما' : l.state === 2 ? 'از بازار برداشته شد' : l.state === 3 ? 'مهلت تمام شد' : 'در کیف پول'}</b>
              </div>
            )}
          </>
        )}
      </Card>

      {/* 3. price entry, immediately visible */}
      {owner && l.state !== 1 && (
        <>
          <div className="sec">{active ? 'ویرایش آگهی' : l.state === 4 ? 'قیمت و مدت حراج' : 'تجدید آگهی'}</div>
          <Card style={{ padding: 14 }}>
            {active && l.bidCount > 0 && (
              <div className="hint" style={{ marginBottom: 10 }}>
                این آگهی پیشنهاد باز دارد؛ برای ویرایش، اول پیشنهادها را پس بگیر یا با بالاترین پیشنهاد تسویه کن.
              </div>
            )}
            <Field label="قیمت پایه (تومو)" hint={'کف بازار ' + toman(FLOOR_TOMO) + ' تومو است؛ پیشنهادها از همین عدد بالا می‌روند'}>
              <input className="in" placeholder={fa(FLOOR_TOMO)} value={sellPrice}
                onChange={(e) => setSellPrice(e.target.value)} inputMode="numeric"
                disabled={active && l.bidCount > 0} />
              {sellPrice ? <div className="hint">≈ {tomanOf(tomoToNano(parseNum(sellPrice)))} تومان</div> : null}
            </Field>
            <Field label="مدت حراج" hint={'حداقل ' + fa(MIN_AUCTION_HOURS) + ' ساعت و حداکثر ' + fa(MAX_AUCTION_DAYS) + ' روز'}>
              <div className="seg glass" style={{ ['--n' as any]: 2, ['--i' as any]: unit === 'h' ? 0 : 1 }}>
                <i />
                <b className={unit === 'h' ? 'on' : ''} onClick={() => { setUnit('h'); setAmount('6'); }}>ساعتی</b>
                <b className={unit === 'd' ? 'on' : ''} onClick={() => { setUnit('d'); setAmount('1'); }}>روزانه</b>
              </div>
              <div className="cp">
                {(unit === 'h' ? [3, 6, 12] : [1, 3, 7, 14, 30]).map((v) => (
                  <b key={v} className={Math.round(parseNum(amount) || 0) === v ? 'on' : ''} onClick={() => setAmount(String(v))}>
                    {fa(v)} {unit === 'h' ? 'ساعت' : 'روز'}
                  </b>
                ))}
              </div>
              <input className="in" value={amount} inputMode="numeric" onChange={(e) => setAmount(e.target.value)} />
              {!windowOk ? <div className="hint">این مدت بیرون از بازه است؛ حداقل {fa(MIN_AUCTION_HOURS)} ساعت.</div> : null}
            </Field>
            <button className="b p" style={{ width: '100%' }}
              disabled={!!saving || !windowOk || (active && l.bidCount > 0)} onClick={submitSell}>
              {saving === 'sell' ? 'در حال ثبت…' : active ? 'به‌روزرسانی آگهی' : 'ثبت آگهی'}
            </button>
          </Card>
        </>
      )}

      {!owner && active && (
        <>
          <div className="sec">{auction ? 'قیمت' : 'خرید'}</div>
          <Card style={{ padding: 14 }}>
            <div className="fact"><span>{auction ? 'بالاترین پیشنهاد' : 'قیمت'}</span><b>{askPrice ? tomo(askPrice) + ' تومو' : '⋯'}</b></div>
            {auction && <div className="fact"><span>حداقل پیشنهاد بعدی</span><b>{toman(minBid) + ' تومو'}</b></div>}
            {auction && <div className="fact"><span>تعداد پیشنهاد</span><b>{fa(l.bidCount || 0)}</b></div>}
            {ends ? <div className="fact"><span>پایان</span><b>{ends}</b></div> : null}
            {!auction && (
              <button className="b p" style={{ width: '100%', marginTop: 10 }}
                onClick={() => setApprove({ kind: 'buy' })}>
                خرید با {tomo(l.price)} تومو
              </button>
            )}
          </Card>
        </>
      )}

      {owner && l.state === 4 && (
        <>
          <div className="sec">وصل‌کردن نام به حساب یا کانال</div>
          <Card style={{ padding: 14 }}>
            {attached ? (
              <div className="hint">این نام از قبل به یک حساب یا کانال وصل است. برای تغییر مقصد، اول از «دارایی‌های من» قطعش کن.</div>
            ) : targets === null ? (
              <Skeleton h={44} />
            ) : targets.length === 0 ? (
              <div className="hint">مقصدی برای وصل پیدا نشد. کانال باید از قبل عمومی و با یوزرنیم باشد.</div>
            ) : (
              <>
                <div className="field" style={{ marginBottom: 8 }}>
                  <label>مقصد</label>
                  <TargetSelect targets={targets} value={targetKey} onChange={setTargetKey} disabled={!!saving} />
                </div>
                <button className="b p" style={{ width: '100%' }} disabled={!!saving || !targetKey}
                  onClick={() => { const t = targetOf(targets, targetKey); if (t) attachTo(t); }}>
                  {saving === 'attach' ? 'در حال وصل…' : 'وصل‌کردن'}
                </button>
              </>
            )}
            {takeback && (
              <div className="offline" style={{ display: 'block', marginTop: 10, lineHeight: 2 }}>
                <b>این نام سابقهٔ خرید ندارد؛ هزینهٔ انتقال به زنجیره پرداخت نشده.</b>
                <div style={{ marginTop: 6 }}>
                  هزینهٔ انتقال: <b>{tomo(takeback.quote.purchasePrice)} تومو</b>
                  {takeback.quote.gasFee > 0
                    ? <><br />کارمزد شبکه: {tomo(takeback.quote.gasFee)} تومو
                      <br />جمع: <b>{tomo(takeback.quote.total)} تومو</b></>
                    : null}
                </div>
                <div className="acts half" style={{ marginTop: 10 }}>
                  <button className="b g" disabled={!!saving} onClick={() => setTakeback(null)}>انصراف</button>
                  <button className="b p" disabled={!!saving} onClick={doTakeback}>
                    {saving === 'takeback' ? 'در حال پرداخت…' : 'پرداخت و برداشتن'}
                  </button>
                </div>
              </div>
            )}
          </Card>
        </>
      )}

      {/* 4. every bid, highest first */}
      <div className="sec">پیشنهادها{l.bidCount > offers.length ? ' · ' + fa(l.bidCount) : ''}</div>
      {offers.length === 0 ? (
        <div className="empty">{auction ? 'هنوز پیشنهادی نیست' : 'این آگهی پیشنهاد ندارد'}</div>
      ) : shownOffers.map((o: any, i: number) => (
        <Card key={(o.handle || '') + ':' + String(o.amount) + ':' + i} className={'row' + (o.me ? ' mine' : '')}>
          <i className="tc">{o.me ? '★' : fa(i + 1)}</i>
          <div className="tx">
            <div className="tt" style={{ direction: 'ltr', textAlign: 'start' }}>@{o.handle}{o.me ? ' ★' : ''}</div>
            <div className="sb">{o.ago || ''}{o.me ? ' · پیشنهاد شما' : ''}</div>
          </div>
          <div className="vl">{tomo(o.amount)}<small className="sb">تومو</small></div>
        </Card>
      ))}
      {offers.length > shownOffers.length ? (
        <button className="b g" style={{ display: 'block', margin: '6px auto 0' }} onClick={() => setAllOffers(true)}>
          نمایش {fa(offers.length - shownOffers.length)} پیشنهاد دیگر
        </button>
      ) : null}

      {l.history && l.history.length > 1 && (
        <>
          <div className="sec">تغییرات قیمت</div>
          <Card style={{ padding: 12 }}>
            <PriceChart history={l.history || []} />
          </Card>
        </>
      )}

      <div className="acts">
        {positive(l.myBid) && (
          <button className="b g" onClick={withdraw}>
            پس گرفتن پیشنهاد من
          </button>
        )}
        {owner && auction && positive(l.topBid) && l.state !== 1 && (
          <button className="b p" onClick={() => setConfirmAccept(true)}>
            تسویه با بالاترین پیشنهاد ({tomo(l.topBid)} تومو)
          </button>
        )}
        {owner && l.state !== 1 && (
          <button className="b g" disabled={Number(l.bidCount) > 0}
            onClick={cancelListing}>
            {Number(l.bidCount) > 0 ? 'پیشنهاد باز دارد؛ اول تسویه' : 'برداشتن از فروش'}
          </button>
        )}
      </div>

      {confirmAccept && (
        <Card style={{ padding: 14 }}>
          <div className="sb" style={{ lineHeight: 2, whiteSpace: 'normal' }}>
            با بالاترین پیشنهاد تسویه شود؟ سایر پیشنهادها آزاد می‌شوند و آگهی بسته می‌شود.
          </div>
          <div className="acts half" style={{ marginTop: 12 }}>
            <button className="b g" onClick={() => setConfirmAccept(false)}>انصراف</button>
            <button className="b p" onClick={settle}>تایید</button>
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
          ...(shortBy > 0
            ? [{ label: 'کمبود', value: tomo(shortBy) + ' تومو', strong: true }]
            : []),
        ] : []}
        fee={null}
        warning={approve?.kind === 'buy'
          ? 'پس از تأیید، این دارایی در «دارایی‌های من» است. فروش آن یک آگهی جداست.'
          : 'پیشنهاد یک تعهد است؛ مبلغ تا تسویه یا آزادشدن رزرو می‌ماند.'}
        confirmLabel={shortBy > 0 ? 'موجودی کافی نیست' : 'تأیید و امضا'}
        onClose={() => setApprove(null)}
        onConfirm={() => {
          const a = approve;
          setApprove(null);
          if (!a) return;
          if (shortBy > 0) { toast('موجودی کیف پول برای این مبلغ کافی نیست'); return; }
          if (a.kind === 'buy') {
            once('خرید انجام شد؛ در دارایی‌های شماست', async () => {
              await buyListing(l.id);
              navigate('mystore');
            });
          } else {
            placeBid(a.amount ?? 0n);
          }
        }}
      />

      {/* 5. floating bid action, always visible */}
      {!owner && active && auction && (
        <button className="fab" aria-label="پیشنهاد" onClick={openBid}>پیشنهاد</button>
      )}

      <Sheet open={bidOpen} onClose={() => setBidOpen(false)} title="ثبت پیشنهاد">
        <div className="dl">حداقل {toman(minBid)} تومو.</div>
        <div className="field" style={{ marginTop: 12 }}>
          <label>مبلغ پیشنهاد (تومو)</label>
          <div className="bidrow">
            <button className="b" style={{ width: 54, flex: 'none' }} onClick={() => bump(-BID_STEP_TOMO)}>−</button>
            <input className="in" value={bid} inputMode="numeric" onChange={(e) => setBid(e.target.value)} />
            <button className="b" style={{ width: 54, flex: 'none' }} onClick={() => bump(BID_STEP_TOMO)}>+</button>
          </div>
          {isFinite(bidTomo) && bidTomo > 0 ? <div className="hint">≈ {tomanOf(tomoToNano(bidTomo))} تومان</div> : null}
          {bid && !bidOk ? <div className="hint">حداقل پیشنهاد {toman(minBid)} تومو است.</div> : null}
        </div>
        <div className="cp">
          {QUICK_BID_TOMO.map((v) => (
            <b key={v} onClick={() => bump(v)}>+{toman(v)}</b>
          ))}
        </div>
        <button className="b p" style={{ width: '100%', marginTop: 8 }} disabled={!bidOk}
          onClick={() => {
            setBidOpen(false);
            setApprove({ kind: 'bid', amount: tomoToNano(bidTomo) });
          }}>
          ثبت پیشنهاد
        </button>
      </Sheet>

      <div style={{ height: 20 }} />
    </div>
  );
}

/** The price the sell field starts from, read once per listing id. */
function priceSeed(id: number): string {
  const v = getListing(id);
  if (!v) return '';
  const p = v.saleMode === 1 ? (v.topBid || v.price) : v.price;
  return nanoToTomoString(p);
}
