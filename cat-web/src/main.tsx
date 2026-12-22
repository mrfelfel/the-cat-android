import React from 'react';
import { createRoot } from 'react-dom/client';
import './styles.css';
import { initPerf } from './perf';
import App from './App';

// Sets data-perf before the first render so no rich effect is ever painted and
// then taken away on a weak device.
initPerf();

// A click handler that throws would otherwise be a dead tap: no toast, no
// visible change, only a console line nobody reads. Every screen funnels its
// user-facing failures through toast(errorText(e)); this is the last-resort
// net for the ones that escape, and it never swallows the error silently.
function reportFatal(err: any) {
  // Rejections carry a plain object (`{code, message}`) as often as an Error;
  // `String(err)` would print "[object Object]" in that case.
  const msg = err && typeof err === 'object' ? (err.message || err.code || '') : err;
  try { window.toast?.('خطای غیرمنتظره' + (msg ? ': ' + msg : '')); } catch { /* pre-mount */ }
  if (typeof console !== 'undefined' && console.error) console.error('cat-page', err);
}
window.addEventListener('error', (e) => reportFatal(e.error || e.message));
window.addEventListener('unhandledrejection', (e) => reportFatal(e.reason));

createRoot(document.getElementById('root')!).render(<App />);
