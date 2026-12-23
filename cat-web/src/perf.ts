/* Device-capability tier. The page ships one bundle but renders at three
   levels: lite (weak phone), mid (default WebView) and full (strong device).
   Native may pass hard numbers in CatApplyState.perf; they are remembered so
   the next launch starts already calibrated. */

export type Tier = 'lite' | 'mid' | 'full';

export type PerfHint = {
  lowRam?: boolean;
  cores?: number;
  memMb?: number;
};

const KEY = 'cat.perf.v1';

let current: Tier = 'mid';

function readHint(): PerfHint | null {
  try {
    const raw = localStorage.getItem(KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

function chromeMajor(): number {
  const m = /Chrome\/(\d+)/.exec(navigator.userAgent || '');
  return m ? Number(m[1]) : 0;
}

function compute(hint: PerfHint | null): Tier {
  const cores = hint?.cores || (navigator as any).hardwareConcurrency || 0;
  // deviceMemory is reported in GB by Chromium; absent on most WebViews.
  const memGb = (navigator as any).deviceMemory || 0;
  if (hint?.lowRam) return 'lite';
  // memMb is Android's own memory class: the Java heap this app was given,
  // which is a better proxy for "what the renderer can actually hold" than
  // the device's installed RAM. 192 or less is a budget phone; 256 is a
  // mid-range one that still cannot afford full-screen blur.
  if (hint?.memMb) {
    if (hint.memMb <= 192) return 'lite';
    if (hint.memMb <= 256) return 'mid';
  }
  if (cores && cores <= 4) return 'lite';
  if (memGb && memGb <= 2) return 'lite';
  if (cores && cores <= 6) return 'mid';
  // Eight cores and 3 GB is the common Iranian Android: enough to scroll, not
  // enough for a blur pass under every card. It used to land on `full`.
  if (memGb && memGb <= 3) return 'mid';
  if (chromeMajor() && chromeMajor() < 100) return 'mid';
  return 'full';
}

function apply(tier: Tier) {
  current = tier;
  document.documentElement.dataset.perf = tier;
}

/** Called once before React mounts. */
export function initPerf() {
  apply(compute(readHint()));
  if (typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches) {
    document.documentElement.dataset.motion = 'off';
  }
}

/** Native hint (RAM/cores): upgrades or downgrades the live page. */
export function absorbPerfHint(hint: PerfHint | null | undefined) {
  if (!hint || typeof hint !== 'object') return;
  try { localStorage.setItem(KEY, JSON.stringify(hint)); } catch { /* quota */ }
  const next = compute(hint);
  if (next !== current) apply(next);
}

export function tier(): Tier {
  return current;
}

/** How the Lottie icons behave in this tier. */
export function animationPolicy(): 'off' | 'visible' | 'always' {
  if (document.documentElement.dataset.motion === 'off') return 'off';
  if (current === 'lite') return 'off';
  if (current === 'mid') return 'visible';
  return 'always';
}

/** Blur strength the tier can afford; CSS mirrors these numbers. */
export function supportsBlur(): boolean {
  return typeof CSS !== 'undefined' && CSS.supports
    && (CSS.supports('backdrop-filter', 'blur(1px)') || CSS.supports('-webkit-backdrop-filter', 'blur(1px)'));
}
