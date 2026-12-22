/* Dev smoke probe for quick attach: reads the caller's names/wallet, then
 * optionally invokes cat.attachUsername on a plain username. */
const fs = require('fs');
const path = require('path');
const { createClient } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, 'session-dev.txt');
const handle = process.argv.includes('--attach')
  ? process.argv[process.argv.indexOf('--attach') + 1]
  : '';

(async () => {
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  console.log('authorized:', await client.isUserAuthorized());
  for (const [label, fn] of [
    ['myUsernames', () => client.invoke(new cat.CatGetMyUsernames())],
    ['wallet', () => client.invoke(new cat.CatGetWallet())],
  ]) {
    try {
      console.log(label + ':', JSON.stringify(await fn()).slice(0, 1200));
    } catch (err) {
      console.log(label + ' failed:', err.errorMessage || err.message || err);
    }
  }
  if (handle) {
    try {
      const res = await client.invoke(new cat.CatAttachUsername({ username: handle, target: 0 }));
      console.log('attach:', JSON.stringify(res));
    } catch (err) {
      console.log('attach failed:', err.errorMessage || err.message || err);
    }
  }
  await client.disconnect();
  process.exit(0);
})().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
