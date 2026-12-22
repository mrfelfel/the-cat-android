/* Read-only probe of every cat.* surface the client depends on.
   Run: node tp-contract-probe.cjs            (store server, 30001)
        CAT_PORT=30098 node tp-contract-probe.cjs  (dev server) */
const fs = require('fs');
const path = require('path');
const { createClient } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, process.env.CAT_SESSION || 'session.txt');

function brief(v) {
  try { return JSON.stringify(v).slice(0, 420); } catch { return String(v); }
}

(async () => {
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  const authed = await client.isUserAuthorized();
  console.log('port:', process.env.CAT_PORT || 30001, 'authorized:', authed);
  if (!authed) { process.exit(0); }

  const calls = [
    ['getHomeConfig', () => client.invoke(new cat.CatGetHomeConfig())],
    ['getWallet', () => client.invoke(new cat.CatGetWallet())],
    ['getMyUsernames', () => client.invoke(new cat.CatGetMyUsernames())],
    ['getAttachTargets', () => client.invoke(new cat.CatGetAttachTargets())],
    ['getTakebackQuote', () => client.invoke(new cat.CatGetTakebackQuote())],
    ['getMarketList', () => client.invoke(new cat.CatGetMarketList({ kind: 0, sort: 0, offset: 0, limit: 3 }))],
    ['getMyMarketItems', () => client.invoke(new cat.CatGetMyMarketItems({ offset: 0, limit: 5 }))],
    ['getTransactions', () => client.invoke(new cat.CatGetTransactions({ inbound: true, outbound: true, offset: '', limit: 3 }))],
    ['getAds', () => client.invoke(new cat.CatGetAds({ slot: 'home_ads' }))],
    ['getMyAds', () => client.invoke(new cat.CatGetMyAds())],
    ['getServicesCatalog', () => client.invoke(new cat.CatGetServicesCatalog())],
    ['getLeaderboard', () => client.invoke(new cat.CatGetLeaderboard({ kind: 2, limit: 3 }))],
    ['getAppProfile', () => client.invoke(new cat.CatGetAppProfile({ userId: 0 }))],
  ];

  for (const [name, fn] of calls) {
    try {
      const res = await fn();
      console.log(name + ': OK ' + brief(res));
    } catch (err) {
      console.log(name + ': ERR ' + (err.errorMessage || err.message || err));
    }
  }

  await client.disconnect();
  process.exit(0);
})().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
