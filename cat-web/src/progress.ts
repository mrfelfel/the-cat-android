/* One write in flight, and what the page shows while it runs.
 *
 * A chain action is a round trip to the server and then to the chain: seconds,
 * not milliseconds. The screens used to answer that with a `busy` flag that
 * only disabled the button, so the user tapped "ثبت پیشنهاد", the sheet
 * closed, and the screen looked exactly as it had before — no way to tell the
 * tap had landed, and every reason to tap again.
 *
 * The fix is optimistic, and it lives here at module scope for one reason: a
 * successful write usually ends by navigating (buy → «دارایی‌های من»), which
 * unmounts the component that started it. A counter owned by a component would
 * disappear with it, and the strip would blink out mid-transaction.
 *
 * The optimistic half belongs to the data layer (trade.ts applies it to the
 * stores), so a remounted screen already shows the new state. This module only
 * carries the progress line and the failure that has to undo it.
 */

type Listener = () => void;
const listeners = new Set<Listener>();
function emit() {
  for (const l of listeners) l();
}

type Job = { label: string; startedAt: number };

const jobs = new Map<number, Job>();
let seq = 0;
/** The last failure, so a screen the write navigated away from can still say what went wrong. */
let failure: { code: string; message: string; at: number } | null = null;

export type Progress = {
  count: number;
  label: string;
  /** Seconds the oldest job has been running; drives the "still working" hint. */
  elapsed: number;
  failure: typeof failure;
};

let snapshot: Progress = { count: 0, label: '', elapsed: 0, failure: null };

function recompute() {
  let oldest = Infinity;
  let label = '';
  for (const j of jobs.values()) {
    if (j.startedAt < oldest) {
      oldest = j.startedAt;
      label = j.label;
    }
  }
  snapshot = {
    count: jobs.size,
    label,
    elapsed: jobs.size ? Math.floor((Date.now() - oldest) / 1000) : 0,
    failure,
  };
  emit();
}

export function subscribeProgress(l: Listener): () => void {
  listeners.add(l);
  return () => { listeners.delete(l); };
}

export const progressSnapshot = (): Progress => snapshot;

/**
 * Runs one write as a tracked job.
 *
 * The caller's own optimistic mutation has already been applied; `onFail` is
 * how it is taken back, and it only runs when the write actually failed. A
 * success keeps the optimistic state and the refresh that follows settles it.
 */
export async function tracked<T>(label: string, run: () => Promise<T>, onFail?: (e: any) => void): Promise<T> {
  const id = ++seq;
  failure = null;
  jobs.set(id, { label, startedAt: Date.now() });
  recompute();
  // The strip shows seconds once the write is slow enough to be worth a
  // number; a ticker keeps that figure honest without a render per frame.
  const ticker = window.setInterval(() => {
    if (jobs.has(id)) recompute();
  }, 1000);
  try {
    const value = await run();
    return value;
  } catch (e: any) {
    try {
      onFail?.(e);
    } catch { /* a rollback that throws must not mask the original error */ }
    failure = {
      code: String(e?.code || e?.message || ''),
      message: String(e?.message || ''),
      at: Date.now(),
    };
    throw e;
  } finally {
    window.clearInterval(ticker);
    jobs.delete(id);
    recompute();
  }
}

export function clearFailure() {
  if (!failure) return;
  failure = null;
  recompute();
}
