import React, { useEffect, useState } from 'react';
import { markSheet, setSheetCloser } from './bridge';
import { tomo } from './data';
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
