const fs = require('fs');
const path = require('path');
const { createClient } = require('./client-setup.cjs');
const cat = require('./cat-tl.cjs');

const SESSION_FILE = path.join(__dirname, 'session-dev.txt');
const toUserId = Number(process.argv[2] || 0);
const amount = Number(process.argv[3] || 0);

(async () => {
  const client = createClient(fs.readFileSync(SESSION_FILE, 'utf8').trim());
  await client.connect();
  console.log('authorized:', await client.isUserAuthorized());
  const res = await cat.transfer(client, { toUserId, amount, comment: 'quick attach smoke funding' });
  console.log('transfer:', JSON.stringify(res));
  await client.disconnect();
  process.exit(0);
})().catch((err) => { console.error('fund failed:', err.errorMessage || err.message || err); process.exit(1); });
