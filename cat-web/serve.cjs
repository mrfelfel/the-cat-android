/*
 * Local Cat web harness.
 *
 * Serves the bundled page unchanged and injects a bridge that talks to the
 * real Cat server through GramJS. Opening it outside the app shows a login
 * screen (phone → code → optional 2FA password); a successful login is stored
 * in session.txt and reused.
 */
const fs = require('fs');
const path = require('path');
const http = require('http');
const crypto = require('crypto');
const { WebSocketServer } = require('ws');
const { Api } = require('teleproto');
const { createClient, API_ID, API_HASH, marketEvents } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');
const bigInt = require('big-integer');
const AV_CACHE = new Map();
const PEER_CACHE = new Map();

const ROOT = path.resolve(__dirname, '../TMessagesProj/src/main/assets/cat');
const PORT = Number(process.env.CAT_WEB_PORT || 5174);
const SESSION_FILE = path.join(__dirname, process.env.CAT_SESSION || 'session.txt');
const BRIDGE_FILE = path.join(__dirname, 'local-bridge.js');

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.webp': 'image/webp',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
};

let client = null;
let homeConfig = null;
let state = {};
const pending = new Map(); // token -> { client, phone, phoneCodeHash, at }

function readBody(req) {
  return new Promise((resolve) => {
    let body = '';
    req.on('data', (chunk) => { body += chunk; });
    req.on('end', () => {
      try { resolve(body ? JSON.parse(body) : {}); } catch (e) { resolve({}); }
    });
  });
}

function sendJson(res, code, obj) {
  res.writeHead(code, { 'content-type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(obj));
}

function usernameOf(me) {
  if (me && me.username) return me.username;
  const list = (me && me.usernames) || [];
  const active = list.find((u) => u && u.username && u.active !== false) || list.find((u) => u && u.username);
  return (active && active.username) || '';
}

function errText(err) {
  return (err && (err.errorMessage || err.message)) || 'خطای ناشناخته';
}

async function loadHomeAndState() {
  try {
    const home = await client.invoke(new cat.CatGetHomeConfig());
    homeConfig = home.config || null;
  } catch (e) {
    homeConfig = null;
    console.log('home config failed:', errText(e));
  }
  try {
    const p = await client.invoke(new cat.CatGetAppProfile({ userId: 0 }));
    state.score = p.score;
    state.wins = p.wins;
    state.starsBalance = p.starsBalance;
    state.balance = p.starsBalance;
  } catch (e) {
    console.log('app profile failed:', errText(e));
  }
  try {
    const w = await client.invoke(new cat.CatGetWallet());
    state.walletBalance = w.balance;
    state.walletHeld = w.held;
    state.walletAddress = w.address;
  } catch (e) {
    console.log('wallet failed:', errText(e));
  }
}

async function finishLogin(session, me) {
  fs.writeFileSync(SESSION_FILE, session, 'utf8');
  state = {
    id: Number(me.id),
    name: [me.firstName, me.lastName].filter(Boolean).join(' ') || me.username || 'Cat',
    username: usernameOf(me),
    balance: 0,
    score: 0,
  };
  await loadHomeAndState();
  console.log('logged in as', state.name, state.username ? '@' + state.username : '');
}

async function bootFromSession() {
  if (!fs.existsSync(SESSION_FILE)) return;
  const session = fs.readFileSync(SESSION_FILE, 'utf8').trim();
  if (!session) return;
  const c = createClient(session);
  await c.connect();
  if (!(await c.isUserAuthorized())) {
    console.log('stored session is not authorized — login required');
    await c.disconnect();
    return;
  }
  client = c;
  const me = await c.getMe();
  state = {
    id: Number(me.id),
    name: [me.firstName, me.lastName].filter(Boolean).join(' ') || me.username || 'Cat',
    username: usernameOf(me),
    balance: 0,
    score: 0,
  };
  await loadHomeAndState();
  console.log('restored session as', state.name);
}

const LOGIN_HTML = `<!DOCTYPE html>
<html lang="fa" dir="rtl" data-t="dark">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>ورود به کت</title>
<style>
  :root { --bg:#07060c; --fg:#f4f2ff; --mu:#9b95b4; --ac:#8b5cf6; --err:#ff6b8a; --ok:#4ade80; }
  * { box-sizing:border-box; }
  body { margin:0; min-height:100vh; display:flex; align-items:center; justify-content:center;
         background:radial-gradient(1200px 600px at 20% 0%, #1a1033 0%, var(--bg) 60%);
         color:var(--fg); font-family:system-ui,-apple-system,"Vazirmatn",sans-serif; padding:24px; }
  .card { width:100%; max-width:380px; background:rgba(255,255,255,.04); border:1px solid rgba(255,255,255,.09);
          border-radius:24px; padding:26px; backdrop-filter:blur(20px); }
  h1 { font-size:20px; margin:0 0 4px; }
  p.sub { color:var(--mu); font-size:13px; margin:0 0 20px; line-height:1.8; }
  label { display:block; font-size:12px; color:var(--mu); margin:14px 0 6px; }
  input { width:100%; padding:13px 14px; border-radius:14px; border:1px solid rgba(255,255,255,.12);
          background:rgba(255,255,255,.05); color:var(--fg); font-size:15px; outline:none; direction:ltr; }
  input:focus { border-color:var(--ac); }
  button { width:100%; margin-top:18px; padding:14px; border:0; border-radius:14px;
           background:var(--ac); color:#fff; font-size:15px; font-weight:600; cursor:pointer; }
  button:disabled { opacity:.5; }
  .hint { font-size:11.5px; color:var(--mu); margin:6px 2px 0; line-height:1.7; }
  .status { min-height:20px; margin-top:12px; font-size:12.5px; color:var(--mu); line-height:1.8; }
  .status.err { color:var(--err); }
  .status.ok { color:var(--ok); }
  .step { display:none; }
  .step.on { display:block; }
</style>
</head>
<body>
<div class="card">
  <h1>ورود به کت</h1>
  <p class="sub">این نسخهٔ توسعه مستقیم به سرور واقعی کت وصل می‌شود. شماره، کد تایید و در صورت نیاز رمز دو مرحله‌ای را وارد کن.</p>

  <div id="s1" class="step on">
    <label for="phone">شماره موبایل</label>
    <input id="phone" placeholder="+98912..." autocomplete="tel" inputmode="tel">
    <div class="hint">با کد کشور وارد کن؛ همین شماره باید در کت حساب داشته باشد.</div>
    <button id="b1">ارسال کد</button>
  </div>

  <div id="s2" class="step">
    <label for="code">کد تایید</label>
    <input id="code" placeholder="12345" inputmode="numeric" autocomplete="one-time-code">
    <div class="hint">کدی که در تلگرام یا پیامک برایت آمده است.</div>
    <button id="b2">ورود</button>
  </div>

  <div id="s3" class="step">
    <label for="password">رمز دو مرحله‌ای</label>
    <input id="password" type="password" placeholder="••••••••">
    <div class="hint">فقط اگر روی حسابت رمز دو مرحله‌ای فعال است.</div>
    <button id="b3">تایید رمز</button>
  </div>

  <div id="status" class="status"></div>
</div>
<script>
let token = null, phone = null;
const $ = (id) => document.getElementById(id);
const status = (text, cls) => { $('status').textContent = text || ''; $('status').className = 'status' + (cls ? ' ' + cls : ''); };
const step = (n) => { ['s1','s2','s3'].forEach((s,i) => $(s).classList.toggle('on', i === n-1)); };
const post = async (url, body) => {
  const r = await fetch(url, { method:'POST', headers:{'content-type':'application/json'}, body:JSON.stringify(body) });
  return r.json();
};
$('b1').onclick = async () => {
  phone = $('phone').value.trim();
  if (!phone) { status('شماره را وارد کن', 'err'); return; }
  $('b1').disabled = true; status('در حال ارسال کد...');
  const r = await post('/login/send', { phone });
  $('b1').disabled = false;
  if (!r.ok) { status(r.message || 'ارسال کد نشد', 'err'); return; }
  token = r.token;
  step(2); status('کد را وارد کن');
};
$('b2').onclick = async () => {
  const code = $('code').value.trim();
  if (!code) { status('کد را وارد کن', 'err'); return; }
  $('b2').disabled = true; status('در حال بررسی...');
  const r = await post('/login/verify', { token, phone, code });
  $('b2').disabled = false;
  if (r.ok) { status('ورود موفق', 'ok'); location.href = '/'; return; }
  if (r.needPassword) { step(3); status('رمز دو مرحله‌ای را وارد کن'); return; }
  status(r.message || 'کد پذیرفته نشد', 'err');
};
$('b3').onclick = async () => {
  const password = $('password').value;
  if (!password) { status('رمز را وارد کن', 'err'); return; }
  $('b3').disabled = true; status('در حال بررسی رمز...');
  const r = await post('/login/password', { token, password });
  $('b3').disabled = false;
  if (r.ok) { status('ورود موفق', 'ok'); location.href = '/'; return; }
  status(r.message || 'رمز پذیرفته نشد', 'err');
};
</script>
</body>
</html>`;

function injectBridge(html) {
  const cfgString = homeConfig ? JSON.stringify(homeConfig) : '';
  const head = `<script>window.__CAT_STATE__=${JSON.stringify(state)};window.__CAT_CONFIG__=${JSON.stringify(cfgString)};</script>` +
    '<script src="/local-bridge.js"></script>';
  return html.replace('<script src="data.js"></script>', head + '\n<script src="data.js"></script>');
}

function peerJson(u) {
  const username = u.username
    || ((u.usernames || []).find((x) => x && x.username && x.active !== false) || {}).username
    || '';
  return {
    id: Number(u.id.toString()),
    name: [u.firstName, u.lastName].filter(Boolean).join(' ') || username || '',
    username,
    photo: !!u.photo,
    kind: 'user',
  };
}

async function searchPeers(args) {
  if (!client) throw { code: 'AUTH_REQUIRED', message: 'اول وارد شوید' };
  const q = String(args.q || '').replace('@', '').trim();
  const limit = Math.max(1, Math.min(50, Number(args.limit) || 20));
  if (q.length < 3) return { items: [] };
  const items = [];
  try {
    const res = await client.invoke(new Api.contacts.Search({ q, limit }));
    for (const u of res.users || []) {
      PEER_CACHE.set(Number(u.id.toString()), u);
      items.push(peerJson(u));
    }
  } catch (e) { /* username fallback below */ }
  if (!items.length && /^[a-zA-Z][a-zA-Z0-9_]{2,}$/.test(q)) {
    try {
      const res = await client.invoke(new Api.contacts.ResolveUsername({ username: q }));
      for (const u of res.users || []) {
        PEER_CACHE.set(Number(u.id.toString()), u);
        items.push(peerJson(u));
      }
    } catch (e) { /* nothing found */ }
  }
  return { items };
}

async function callMethod(method, args) {  if (!client) throw { code: 'AUTH_REQUIRED', message: 'اول وارد شوید' };
  switch (method) {
    case 'homeConfig': return homeConfig || {};
    case 'marketList': return client.invoke(new cat.CatGetMarketList(args));
    case 'marketListing': return client.invoke(new cat.CatGetMarketListing(args));
    case 'sell': return client.invoke(new cat.CatSellMarketItem(args));
    case 'cancelListing': return client.invoke(new cat.CatCancelMarketItem(args));
    case 'buy': return client.invoke(new cat.CatBuyMarketItem(args));
    case 'bid': return client.invoke(new cat.CatBidMarketItem(args));
    case 'withdraw': return client.invoke(new cat.CatWithdrawBid(args));
    case 'acceptBid': return client.invoke(new cat.CatAcceptBid(args));
    case 'attachUsername': return client.invoke(new cat.CatAttachUsername(args));
    case 'attachTargets': return client.invoke(new cat.CatGetAttachTargets());
    case 'detachUsername': return client.invoke(new cat.CatDetachUsername(args));
    case 'takebackQuote': return client.invoke(new cat.CatGetTakebackQuote());
    case 'takeback': return client.invoke(new cat.CatTakebackUsername(args));
    case 'myItems': return client.invoke(new cat.CatGetMyMarketItems(args));
    case 'surrender': return client.invoke(new cat.CatSurrenderUsername(args));
    case 'wallet': return client.invoke(new cat.CatGetWallet());
    case 'transactions': return client.invoke(new cat.CatGetTransactions(args));
    case 'transfer': {
      const a = { ...args };
      const uid = Number(a.toUserId || 0);
      if (uid && PEER_CACHE.has(uid)) {
        const u = PEER_CACHE.get(uid);
        if (!a.accessHash && u.accessHash != null) a.accessHash = Number(u.accessHash.toString());
        if (!a.toUsername && u.username) a.toUsername = u.username;
      }
      return cat.transfer(client, a);
    }
    case 'leaderboard': return client.invoke(new cat.CatGetLeaderboard(args));
    case 'appProfile': return client.invoke(new cat.CatGetAppProfile(args));
    case 'ads': return client.invoke(new cat.CatGetAds(args));
    case 'myAds': return client.invoke(new cat.CatGetMyAds());
    case 'buyAd': return client.invoke(new cat.CatBuyAd(args));
    case 'cancelAd': return client.invoke(new cat.CatCancelAd(args));
    case 'servicesCatalog': return client.invoke(new cat.CatGetServicesCatalog());
    case 'createCheckout': return client.invoke(new cat.CatCreateCheckout(args));
    case 'callService': return client.invoke(new cat.CatCallService(args));
    case 'getUsers': return cat.getUsers(client, args);
    case 'resolveUser': return cat.resolveUser(client, args);
    case 'searchPeers': return searchPeers(args);
    case 'myUsernames': return cat.myUsernames(client);
    case 'avatar': {
      const uid = Number(args.userId || 0);
      if (AV_CACHE.has(uid)) return AV_CACHE.get(uid);
      let entity = PEER_CACHE.get(uid) || null;
      try {
        if (!entity && !uid) entity = await client.getMe();
        else if (!entity) {
          const res = await client.invoke(new Api.users.GetUsers({
            id: [new Api.InputUser({ userId: bigInt(uid), accessHash: bigInt(0) })],
          }));
          entity = (res || [])[0];
        }
      } catch (e) {}
      let out = { dataUrl: '' };
      try {
        if (entity && entity.photo) {
          const buf = await client.downloadProfilePhoto(entity, { isBig: false });
          if (buf && buf.length) out = { dataUrl: 'data:image/jpeg;base64,' + Buffer.from(buf).toString('base64') };
        }
      } catch (e) {
        console.log('avatar failed', uid, errText(e));
      }
      AV_CACHE.set(uid, out);
      return out;
    }
    default:
      throw { code: 'METHOD_NOT_IMPLEMENTED', message: 'این متد هنوز در پل محلی پیاده نشده: ' + method };
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  let pathname = decodeURIComponent(url.pathname);

  if (req.method === 'POST') {
    const body = await readBody(req);

    if (pathname === '/login/send') {
      const phone = String(body.phone || '').trim();
      if (!phone) return sendJson(res, 400, { ok: false, message: 'شماره خالی است' });
      let c;
      try {
        c = createClient('');
        await c.connect();
        const sent = await c.invoke(new Api.auth.SendCode({
          phoneNumber: phone,
          apiId: API_ID,
          apiHash: API_HASH,
          settings: new Api.CodeSettings({}),
        }));
        const token = crypto.randomBytes(12).toString('hex');
        pending.set(token, { client: c, phone, phoneCodeHash: sent.phoneCodeHash, at: Date.now() });
        return sendJson(res, 200, { ok: true, token, isCodeViaApp: !!sent.isCodeViaApp });
      } catch (err) {
        if (c) { try { await c.disconnect(); } catch (e) {} }
        return sendJson(res, 200, { ok: false, message: errText(err) });
      }
    }

    if (pathname === '/login/verify') {
      const p = pending.get(String(body.token || ''));
      if (!p) return sendJson(res, 200, { ok: false, message: 'نشست منقضی شده؛ دوباره کد بگیر' });
      try {
        const result = await p.client.invoke(new Api.auth.SignIn({
          phoneNumber: p.phone,
          phoneCodeHash: p.phoneCodeHash,
          phoneCode: String(body.code || ''),
        }));
        client = p.client;
        await finishLogin(client.session.save(), result.user);
        pending.delete(String(body.token));
        return sendJson(res, 200, { ok: true });
      } catch (err) {
        if ((err.errorMessage || '').includes('SESSION_PASSWORD_NEEDED')) {
          return sendJson(res, 200, { ok: false, needPassword: true });
        }
        return sendJson(res, 200, { ok: false, message: errText(err) });
      }
    }

    if (pathname === '/login/password') {
      const p = pending.get(String(body.token || ''));
      if (!p) return sendJson(res, 200, { ok: false, message: 'نشست منقضی شده؛ دوباره تلاش کن' });
      let lastError = null;
      try {
        const user = await p.client.signInWithPassword(
          { apiId: API_ID, apiHash: API_HASH },
          { password: async () => String(body.password || ''), onError: async (err) => { lastError = err; return true; } },
        );
        client = p.client;
        await finishLogin(client.session.save(), user);
        pending.delete(String(body.token));
        return sendJson(res, 200, { ok: true });
      } catch (err) {
        return sendJson(res, 200, { ok: false, message: errText(lastError || err) });
      }
    }

    return sendJson(res, 404, { ok: false, message: 'not found' });
  }

  if (pathname === '/login') {
    res.writeHead(200, { 'content-type': MIME['.html'] });
    res.end(LOGIN_HTML);
    return;
  }

  if (pathname === '/api/session') {
    return sendJson(res, 200, { authed: !!client, state, config: homeConfig });
  }

  if (!client && pathname !== '/login') {
    res.writeHead(302, { location: '/login' });
    res.end();
    return;
  }

  if (pathname === '/local-bridge.js') {
    fs.readFile(BRIDGE_FILE, (err, data) => {
      if (err) { res.writeHead(404); res.end('not found'); return; }
      res.writeHead(200, { 'content-type': MIME['.js'] });
      res.end(data);
    });
    return;
  }

  if (pathname === '/') pathname = '/index.html';
  const file = path.join(ROOT, pathname);
  if (!file.startsWith(ROOT)) { res.writeHead(403); res.end(); return; }

  fs.readFile(file, (err, data) => {
    if (err) { res.writeHead(404); res.end('not found'); return; }
    if (pathname === '/index.html') {
      res.writeHead(200, { 'content-type': MIME['.html'] });
      res.end(injectBridge(data.toString('utf8')));
      return;
    }
    res.writeHead(200, { 'content-type': MIME[path.extname(file)] || 'application/octet-stream' });
    res.end(data);
  });
});

const wss = new WebSocketServer({ server, path: '/rpc' });
wss.on('connection', (ws) => {
  ws.on('message', async (raw) => {    let msg;
    try { msg = JSON.parse(raw.toString()); } catch (e) { return; }
    const id = msg.id;
    let args = {};
    try { args = msg.args ? JSON.parse(msg.args) : {}; } catch (e) {}
    try {
      const data = await callMethod(msg.method, args);
      ws.send(JSON.stringify({ id, ok: true, json: JSON.stringify(data) }));
    } catch (err) {
      const payload = {
        code: (err && (err.errorMessage || (typeof err.code === 'string' ? err.code : null))) || 'INTERNAL',
        message: (err && (err.errorMessage || err.message)) || 'خطای پل محلی',
      };
      ws.send(JSON.stringify({ id, ok: false, json: JSON.stringify(payload) }));
    }
  });
});

// cat.marketUpdate arrives live or through difference; fan it out to every
// open panel so the activity feed and lists update without polling.
marketEvents.on('market', (update) => {
  const payload = JSON.stringify({ push: 'market', data: update });
  for (const ws of wss.clients) {
    if (ws.readyState === 1) {
      try { ws.send(payload); } catch (e) {}
    }
  }
});

bootFromSession()
  .catch((err) => console.error('session restore failed:', errText(err)))
  .finally(() => {
    server.listen(PORT, () => {
      console.log(`Cat web harness: http://localhost:${PORT} (${client ? 'live' : 'login required'})`);
    });
  });
