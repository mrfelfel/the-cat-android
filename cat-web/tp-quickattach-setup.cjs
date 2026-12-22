const fs = require('fs');
const path = require('path');
const { Api } = require('teleproto');
const { createClient } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, 'session-dev.txt');
const name = process.argv[2] || 'qaquick0912';

(async () => {
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  console.log('authorized:', await client.isUserAuthorized());
  const me = await client.getMe();
  console.log('me:', String(me.id), me.username || '');
  const updated = await client.invoke(new Api.account.UpdateUsername({ username: name }));
  console.log('username:', updated.username || '');
  console.log('wallet:', JSON.stringify(await client.invoke(new cat.CatGetWallet())));
  console.log('names:', JSON.stringify(await client.invoke(new cat.CatGetMyUsernames())).slice(0, 400));
  await client.disconnect();
  process.exit(0);
})().catch((err) => { console.error('setup failed:', err.errorMessage || err.message || err); process.exit(1); });
