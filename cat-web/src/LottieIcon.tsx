import { useEffect, useRef } from 'react';
/* Canvas renderer without the expression engine, with its frame maths pushed to
   a blob worker: no per-frame DOM mutation, so a looping icon never competes
   with scrolling for the main thread. */
import lottie from 'lottie-web/build/player/lottie_light_canvas';
import tomo from './lottie/tomo.json';
import wallet from './lottie/wallet.json';
import blockchain from './lottie/blockchain.json';
import { animationPolicy } from './perf';

/* The canvas renderer's worker path is unusable after bundling: lottie
   serialises its worker with Function.toString(), and the minifier renames
   closure variables it then references (ReferenceError inside the blob worker,
   animation never renders). Canvas on the main thread still removes the
   per-frame DOM work, which was the expensive part; a hand-written worker can
   be added later without touching this API. */
(lottie as any).useWebWorker(false);

type Name = 'tomo' | 'star' | 'wallet' | 'blockchain';

/* Bundled, not fetched: the app page runs from file:// where XHR is blocked.
   The 290 KB star animation stays out of the initial bundle and arrives as a
   plain script (public/assets/star-data.js) when the icon first gets close. */
const DATA: Partial<Record<Name, any>> = { tomo, wallet, blockchain };

declare global {
  interface Window { __catStar?: any }
}

let starPromise: Promise<any> | null = null;

function loadStar(): Promise<any> {
  if (window.__catStar) return Promise.resolve(window.__catStar);
  if (!starPromise) {
    starPromise = new Promise((resolve, reject) => {
      const el = document.createElement('script');
      el.src = './assets/star-data.js';
      el.onload = () => (window.__catStar ? resolve(window.__catStar) : reject(new Error('star data missing')));
      el.onerror = () => reject(new Error('star data failed'));
      document.head.appendChild(el);
    });
  }
  return starPromise;
}

/** The four Cat-specific Lottie icons; the rest stay line icons.
 *  Load policy: data arrives only when the icon nears the viewport, and the
 *  animation runs only while it is visible (and only in mid/full tiers). */
export default function LottieIcon({ name, size = 20 }: { name: Name; size?: number }) {
  const ref = useRef<HTMLSpanElement>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    let dead = false;
    let anim: any = null;
    let near = false;
    let observer: IntersectionObserver | null = null;

    const policy = () => animationPolicy();
    const canPlay = () => policy() === 'always' || (policy() === 'visible' && near) || false;

    const mount = (data: any) => {
      if (dead || !ref.current || !data || anim) return;
      anim = lottie.loadAnimation({
        container: ref.current,
        renderer: 'canvas',
        loop: true,
        autoplay: false,
        animationData: data,
        rendererSettings: { clearCanvas: true, preserveAspectRatio: 'xMidYMid meet' },
      });
      // Render on the animation's own frames (usually 30) instead of doubling
      // the DOM work to 60; the scroll itself still runs at full rate.
      anim.setSubframe(false);
      if (canPlay() && !document.hidden) anim.play();
      else anim.goToAndStop(0, true);
    };

    const ensureData = () => {
      const ready = DATA[name];
      if (ready) mount(ready);
      else loadStar().then(mount).catch(() => {});
    };

    if (typeof IntersectionObserver === 'function') {
      observer = new IntersectionObserver((entries) => {
        near = entries.some((e) => e.isIntersecting);
        if (near) ensureData();
        if (!anim) return;
        if (canPlay() && !document.hidden) anim.play();
        else anim.pause();
      }, { rootMargin: '160px' });
      observer.observe(el);
    } else {
      near = true;
      ensureData();
    }

    const onVis = () => {
      if (!anim) return;
      if (document.hidden) anim.pause();
      else if (canPlay()) anim.play();
    };
    document.addEventListener('visibilitychange', onVis);

    return () => {
      dead = true;
      document.removeEventListener('visibilitychange', onVis);
      if (observer) observer.disconnect();
      if (anim) anim.destroy();
    };
  }, [name]);

  return <span ref={ref} aria-hidden="true" style={{ width: size, height: size, display: 'inline-block', flex: 'none' }} />;
}
