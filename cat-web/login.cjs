/*
 * Interactive login against the Cat server; saves session.txt for serve.cjs.
 * Run from cat-web:  node login.cjs
 */
const fs = require('fs');
const path = require('path');
const readline = require('readline/promises');
const { stdin, stdout } = require('process');
const { Api } = require('teleproto');
const { createClient } = require('./client-setup.cjs');

const SESSION_FILE = path.join(__dirname, 'session.txt');

async function main() {
  const rl = readline.createInterface({ input: stdin, output: stdout });
  const client = createClient('');
  await client.connect();

  const phone = (await rl.question('Phone (+98...): ')).trim();
  const { phoneCodeHash } = await client.invoke(new Api.auth.SendCode({
    phoneNumber: phone,
    apiId: require('./client-setup.cjs').API_ID,
    apiHash: require('./client-setup.cjs').API_HASH,
    settings: new Api.CodeSettings({}),
  }));
  console.log('Code requested. If it does not arrive, wait for the retry timer and run again.');

  const code = (await rl.question('Code: ')).trim();
  try {
    await client.invoke(new Api.auth.SignIn({ phoneNumber: phone, phoneCodeHash, phoneCode: code }));
  } catch (err) {
    if ((err.errorMessage || '').includes('SESSION_PASSWORD_NEEDED')) {
      const password = await rl.question('2FA password: ');
      await client.signInWithPassword(
        { apiId: require('./client-setup.cjs').API_ID, apiHash: require('./client-setup.cjs').API_HASH },
        { password: async () => password, onError: async () => true },
      );
    } else {
      throw err;
    }
  }

  const me = await client.getMe();
  console.log('logged in as', me.firstName || '', me.username ? '@' + me.username : '', String(me.id));
  fs.writeFileSync(SESSION_FILE, client.session.save(), 'utf8');
  console.log('session saved to', SESSION_FILE);
  await client.disconnect();
  rl.close();
  process.exit(0);
}

main().catch((err) => {
  console.error('login failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
