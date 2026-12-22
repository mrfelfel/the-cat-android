/* Injected into the bundled Cat page by serve.cjs. Implements the native
   bridge surface the page already expects, backed by the local GramJS server. */
(() => {
  const state = window.__CAT_STATE__ || {};
  const config = window.__CAT_CONFIG__ || '';
  let ws = null;
  let queue = [];

  function connect() {
    if (ws && (ws.readyState === 0 || ws.readyState === 1)) return ws;
    const proto = location.protocol === 'https:' ? 'wss' : 'ws';
    ws = new WebSocket(proto + '://' + location.host + '/rpc');
    ws.onopen = () => {
      const pending = queue;
      queue = [];
      pending.forEach((msg) => ws.send(msg));
    };
    ws.onclose = () => { setTimeout(() => { ws = null; }, 1000); };
    ws.onmessage = (event) => {
      let msg;
      try { msg = JSON.parse(event.data); } catch (e) { return; }
      if (window.CatResult) window.CatResult(msg.id, msg.ok, msg.json);
    };
    return ws;
  }

  function send(msg) {
    const socket = connect();
    const raw = JSON.stringify(msg);
    if (socket.readyState === 1) socket.send(raw);
    else queue.push(raw);
  }

  window.CatNative = {
    state: () => JSON.stringify(state),
    config: () => config,
    catCall: (id, method, args) => send({ id, method, args }),
    sheet: () => {},
    openLink: (url) => {
      if (!url || url.indexOf('cat://') === 0) return;
      window.open(url, '_blank', 'noopener');
    },
    buyStars: () => { window.open('https://cr0.ir/stars', '_blank', 'noopener'); },
    buyPremium: () => { window.open('https://cr0.ir/premium', '_blank', 'noopener'); },
    openCheckout: () => { window.open('https://cr0.ir/checkout', '_blank', 'noopener'); },
  };
})();
