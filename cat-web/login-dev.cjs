/*
 * Two-step login against the dev server (CAT_PORT=30098 by default), keeping
 * the store session untouched by saving to session-dev.txt.
 *
 *   node login-dev.cjs --send [--phone 8881000]
 *   node login-dev.cjs --code 12345 [--password '2fa']
 *
 * The pending auth key + phoneCodeHash live in .login-dev.json between steps.
 */
const fs = require('fs');
const path = require('path');
const { Api } = require('teleproto');
const setup = require('./client-setup.cjs');

const PENDING = path.join(__dirname, '.login-dev.json');
const SESSION_FILE = path.join(__dirname, 'session-dev.txt');

function arg(name, fallback) {
  const i = process.argv.indexOf('--' + name);
  return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback;
}

function fail(err) {
  console.error('login failed:', err.errorMessage || err.message || err);
  process.exit(1);
}

(async () => {
  const step = process.argv[2];
  if (step === '--send') {
    const client = setup.createClient('');
    await client.connect();
    const phone = String(arg('phone', '8881000')).trim();
    const { phoneCodeHash } = await client.invoke(new Api.auth.SendCode({
      phoneNumber: phone,
      apiId: setup.API_ID,
      apiHash: setup.API_HASH,
      settings: new Api.CodeSettings({}),
    }));
    fs.writeFileSync(PENDING, JSON.stringify({
      session: client.session.save(), phone, phoneCodeHash,
    }), 'utf8');
    console.log('code requested for', phone, 'on port', setup.PORT);
    await client.disconnect();
    process.exit(0);
  }

  if (step === '--code') {
    if (!fs.existsSync(PENDING)) fail(new Error('run --send first'));
    const p = JSON.parse(fs.readFileSync(PENDING, 'utf8'));
    const client = setup.createClient(p.session);
    await client.connect();
    const code = String(arg('code', '')).trim();
    try {
      await client.invoke(new Api.auth.SignIn({
        phoneNumber: p.phone, phoneCodeHash: p.phoneCodeHash, phoneCode: code,
      }));
    } catch (err) {
      const msg = err.errorMessage || '';
      if (msg.includes('SESSION_PASSWORD_NEEDED')) {
        const password = String(arg('password', ''));
        if (!password) fail(new Error('2FA required: pass --password'));
        await client.signInWithPassword(
          { apiId: setup.API_ID, apiHash: setup.API_HASH },
          { password: async () => password, onError: async () => true },
        );
      } else if (msg.includes('PHONE_CODE_EXPIRED') || msg.includes('PHONE_CODE_INVALID')) {
        fail(new Error(msg + ' — run --send again'));
      } else {
        throw err;
      }
    }
    const me = await client.getMe();
    console.log('logged in as', me.firstName || '', me.username ? '@' + me.username : '', String(me.id));
    fs.writeFileSync(SESSION_FILE, client.session.save(), 'utf8');
    fs.unlinkSync(PENDING);
    console.log('session saved to', path.basename(SESSION_FILE));
    await client.disconnect();
    process.exit(0);
  }

  console.error('usage: --send | --code <code> [--password <2fa>]');
  process.exit(1);
})().catch(fail);
