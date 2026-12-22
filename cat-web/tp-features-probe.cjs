/* Exercise every read-only Cat method with the stored session. */
const fs = require('fs');
const path = require('path');
const { createClient } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, 'session.txt');
const brief = (v) => JSON.stringify(v).slice(0, 260);

(async () => {
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  const calls = [
    ['wallet', () => client.invoke(new cat.CatGetWallet())],
    ['appProfile', () => client.invoke(new cat.CatGetAppProfile({ userId: 0 }))],
    ['leaderboard', () => client.invoke(new cat.CatGetLeaderboard({ kind: 0, limit: 5 }))],
    ['marketList', () => client.invoke(new cat.CatGetMarketList({ offset: 0, limit: 5, kind: 0, sort: 0 }))],
    ['myItems', () => client.invoke(new cat.CatGetMyMarketItems({ offset: 0, limit: 5 }))],
    ['servicesCatalog', () => client.invoke(new cat.CatGetServicesCatalog())],
    ['ads', () => client.invoke(new cat.CatGetAds({ slot: 'home_ads', offset: 0, limit: 5 }))],
    ['myAds', () => client.invoke(new cat.CatGetMyAds())],
    ['myUsernames', () => cat.myUsernames(client)],
  ];
  for (const [name, fn] of calls) {
    try {
      const out = await fn();
      console.log('OK  ', name, brief(out));
    } catch (err) {
      console.log('FAIL', name, err.errorMessage || err.message || String(err));
    }
  }
  await client.disconnect();
  process.exit(0);
})().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
