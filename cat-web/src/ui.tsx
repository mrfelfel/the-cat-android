import React, { useEffect, useRef, useState } from 'react';
import { markSheet, setSheetCloser, rpc } from './bridge';
import { tomo, fa } from './data';
import Icon from './Icon';

export async function copyText(value: string): Promise<boolean> {
  if (!value) return false;
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(value);
      return true;
    }
  } catch { /* fall through */ }
  try {
    const area = document.createElement('textarea');
    area.value = value;
    area.setAttribute('readonly', '');
    area.style.position = 'fixed';
    area.style.opacity = '0';
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand('copy');
    document.body.removeChild(area);
    return ok;
  } catch {
    return false;
  }
}

export function CopyButton({ value, toast, label = 'کپی' }: { value: string; toast: (m: string) => void; label?: string }) {
  return (
    <button
      className="b g" style={{ padding: '6px 12px', fontSize: 12, width: 'auto' }}
      onClick={async () => {
        const ok = await copyText(value);
        toast(ok ? 'کپی شد' : 'کپی نشد؛ دستی انتخاب کنید');
      }}
    >
      {label}
    </button>
  );
}

export function ErrorBox({ error, onRetry }: { error: any; onRetry?: () => void }) {
  // Failed sections stay out of the page: an error banner at the bottom reads
  // as a broken page. The section simply renders nothing until its next
  // successful load; the retry callback is kept for callers that still pass it.
  return null;
}

export function Empty({ children, action, onAction }: { children: React.ReactNode; action?: string; onAction?: () => void }) {
  return (
    <div className="empty">
      <div>{children}</div>
      {action && onAction ? (
        <button className="b g" style={{ display: 'block', margin: '12px auto 0' }} onClick={onAction}>{action}</button>
      ) : null}
    </div>
  );
}

/* ── layout atoms ───────────────────────────────────────────────────── */

export function Card({ children, className = '', style, ...rest }: any) {
  return <div className={'glass ' + className} style={style} {...rest}>{children}</div>;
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

export function Skeleton({ h = 72, style }: { h?: number; style?: React.CSSProperties }) {
  return <div className="shimmer" style={{ height: h, ...style }} />;
}

/** Renders rows in chunks as the sentinel nears the viewport, so a 100-row
 * list never builds 100 DOM subtrees before the first paint. */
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

const AV_CACHE = new Map<number, string | null>();

/** Where a name can be attached: the account first, then channels and groups.
 *  One picker instead of a button per target: an account can own a hundred. */
export function TargetSelect({ targets, value, onChange, disabled }: {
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

export function targetOf(targets: any[], key: string): any {
  return targets.find((t) => t.kind + ':' + t.id === key) || null;
}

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

/* ── progress ───────────────────────────────────────────────────────── */

/**
 * The strip a write shows while it is in flight.
 *
 * A chain action takes seconds, and the old flow left the user staring at an
 * unchanged screen with the sheet already dismissed — no way to tell whether
 * the tap registered. The bar is drawn from a module-level counter, so it
 * survives the route change that follows a successful write instead of
 * belonging to the screen that started it.
 */
export function BusyBar({ label, count, elapsed }: { label: string; count: number; elapsed?: number }) {
  if (count <= 0) return null;
  return (
    <div className="busybar" role="status" aria-live="polite">
      <i />
      <span>{label}{count === 1 && elapsed && elapsed >= 4 ? ' · ' + fa(elapsed) + ' ثانیه' : ''}</span>
      {count > 1 ? <b>{fa(count)}</b> : null}
    </div>
  );
}

/* ── sheets ─────────────────────────────────────────────────────────── */

export type TxRow = { label: string; value: React.ReactNode; strong?: boolean };

/** One approval surface for every chain action: transfer, transfer-to-chain,
 *  attach/detach, takeback, buy and bid all end in the same signed step. */
export function ConfirmTx({ open, title, intro, rows, fee, total, warning, busy, confirmLabel = 'تأیید و امضا', onClose, onConfirm }: {
  open: boolean;
  title: string;
  intro?: React.ReactNode;
  rows: TxRow[];
  fee?: number | null;
  total?: number | null;
  warning?: React.ReactNode;
  busy?: boolean;
  confirmLabel?: string;
  onClose: () => void;
  onConfirm: () => void;
}) {
  return (
    <Sheet open={open} onClose={onClose} title={title}>
      {intro ? <div className="dl">{intro}</div> : null}
      <div className="card" style={{ marginTop: 0 }}>
        {rows.map((r) => (
          <div className="detail" key={r.label}>
            <span>{r.label}</span>
            <b style={r.strong ? { color: 'var(--ac2)' } : undefined}>{r.value}</b>
          </div>
        ))}
        <div className="detail">
          <span>کارمزد شبکه</span>
          <b>{fee === null || fee === undefined ? 'طبق شبکه، پس از امضا' : fee === 0 ? 'رایگان' : tomo(fee) + ' تومو'}</b>
        </div>
        {total !== null && total !== undefined ? (
          <div className="detail">
            <span>مجموع کسر از کیف پول</span>
            <b>{tomo(total) + ' تومو'}</b>
          </div>
        ) : null}
      </div>
      {warning ? <div className="note">{warning}</div> : null}
      <div className="acts">
        <button className="b p" disabled={busy} onClick={onConfirm}>{busy ? 'در حال امضا…' : confirmLabel}</button>
        <button className="b g" disabled={busy} onClick={onClose}>انصراف</button>
      </div>
    </Sheet>
  );
}

export function Sheet({ open, onClose, title, children }: {
  open: boolean;
  onClose: () => void;
  title?: React.ReactNode;
  children: React.ReactNode;
}) {
  // Keep the sheet mounted through its closing animation instead of dropping
  // it on the same frame; the bar stays hidden until the panel is gone.
  const [render, setRender] = useState(open);
  const [leaving, setLeaving] = useState(false);

  useEffect(() => {
    if (open) {
      setRender(true);
      setLeaving(false);
      return;
    }
    if (render) {
      setLeaving(true);
      const t = window.setTimeout(() => { setRender(false); setLeaving(false); }, 220);
      return () => window.clearTimeout(t);
    }
  }, [open, render]);

  useEffect(() => {
    markSheet(render);
    setSheetCloser(open ? () => { onClose(); return true; } : null);
    return () => { markSheet(false); setSheetCloser(null); };
  }, [open, render]);

  if (!render) return null;
  return (
    <div id="ov" className={leaving ? 's out' : 's'} onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div id="sheet">
        <button className="ib glass x" aria-label="بستن" onClick={onClose}><Icon name="back" /></button>
        {title ? <div className="h2 sheet-title">{title}</div> : null}
        {children}
      </div>
    </div>
  );
}
