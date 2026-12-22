/* Read-only probe for the 2026-12-04 attach/detach/takeback TL. */
const fs = require('fs');
const path = require('path');
const { createClient } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, 'session.txt');

(async () => {
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  console.log('authorized:', await client.isUserAuthorized());

  for (const [label, fn] of [
    ['myUsernames', () => client.invoke(new cat.CatGetMyUsernames())],
    ['attachTargets', () => client.invoke(new cat.CatGetAttachTargets())],
    ['takebackQuote', () => client.invoke(new cat.CatGetTakebackQuote())],
  ]) {
    try {
      const res = await fn();
      console.log(label + ':', JSON.stringify(res).slice(0, 700));
    } catch (err) {
      console.log(label + ' failed:', err.errorMessage || err.message || err);
    }
  }

  await client.disconnect();
  process.exit(0);
})().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
