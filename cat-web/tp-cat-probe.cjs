/* Invoke cat.getHomeConfig with the stored session through Teleproto. */
const fs = require('fs');
const path = require('path');
const { createClient } = require('./client-setup.cjs');
const { CatGetHomeConfig } = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, 'session.txt');

(async () => {
  if (!fs.existsSync(SESSION_FILE)) {
    console.log('no session.txt — log in through the browser first');
    process.exit(1);
  }
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  console.log('authorized:', await client.isUserAuthorized());
  const me = await client.getMe();
  console.log('me:', me.firstName, me.username ? '@' + me.username : '', String(me.id));
  try {
    const home = await client.invoke(new CatGetHomeConfig());
    console.log('home keys:', Object.keys(home.config || {}).join(','));
    console.log(JSON.stringify(home.config).slice(0, 600));
  } catch (err) {
    console.log('home failed:', err.errorMessage || err.message || err);
  }
  await client.disconnect();
  process.exit(0);
})().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
