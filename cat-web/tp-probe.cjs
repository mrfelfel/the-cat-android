/* Teleproto probe: custom DC/key, layer 234, same Cat server. */
const crypto = require('crypto');
const bigInt = require('big-integer');
const { TelegramClient, Api } = require('teleproto');
const { StringSession } = require('teleproto/sessions');
const { ConnectionTCPObfuscated } = require('teleproto/network');
const RSA = require('teleproto/crypto/RSA');
const Registry = require('teleproto/tl/runtime/Registry');
Registry.LAYER = 229;

const HOST = '62.220.127.238';
const PORT = 30001;
const DC_ID = 2;
const API_ID = 3893395;
const API_HASH = 'e2adbe11ee0f092ced6043c4e051fdda';
const PEM = `-----BEGIN RSA PUBLIC KEY-----
MIIBCgKCAQEA2LnOaBr+GoK84cDv4c0h3cLZ2EAJsnI+syy7L7VdFV9JkHQ3ODA8
ydSND5DfmDp7ZMG5AQWu+ca9jrRNqgiHtmTdLcZfLM/2XXEqYznNfikpmelv0qA3
UvNdDTD24PVwXpMwe86j+On45NgZcvS464DUGcM2wPDY0zOIFInVL+R3u+XmIJ8E
FxdZxR+4ktDx6Pb+OoxmpH4Y9KHbLNwQ7MmFSW9Luw7z02D2ySD3edQIrdeXI6pW
aNOZhRIKfL94qJbdG0+7fUp0M7d2WjKKoyZ2Vb1Yt6BDUqr+pG/6/lJOL4p4EKEg
MwitjfUc+a9fPtKx25osD33c0L5889yVkQIDAQAB
-----END RSA PUBLIC KEY-----`;

function keyMaterial() {
  const key = crypto.createPublicKey({ key: PEM, format: 'pem', type: 'pkcs1' });
  const jwk = key.export({ format: 'jwk' });
  return {
    n: bigInt(Buffer.from(jwk.n, 'base64url').toString('hex'), 16),
    e: bigInt(Buffer.from(jwk.e, 'base64url').toString('hex'), 16),
  };
}

async function main() {
  const { n, e } = keyMaterial();
  const originalGet = RSA._serverKeys.get.bind(RSA._serverKeys);
  RSA._serverKeys.get = (fingerprint) => originalGet(fingerprint) ?? { n, e };

  const session = new StringSession('');
  const client = new TelegramClient(session, API_ID, API_HASH, {
    connection: ConnectionTCPObfuscated,
    useWSS: false,
    useIPV6: false,
    connectionRetries: 2,
    requestRetries: 2,
    timeout: 15,
  });
  client.setLogLevel('info');
  session.setDC(DC_ID, HOST, PORT);

  console.log('connecting (layer', require('teleproto/tl/runtime/Registry').LAYER + ')');
  const ok = await client.connect();
  console.log('connect returned', ok, 'layer now', require('teleproto/tl/runtime/Registry').LAYER);
  if (!ok) process.exit(2);

  try {
    const sent = await client.invoke(new Api.auth.SendCode({
      phoneNumber: '+99999999999',
      apiId: API_ID,
      apiHash: API_HASH,
      settings: new Api.CodeSettings({}),
    }));
    console.log('sendCode ok:', sent.phoneCodeHash ? 'hash received' : sent);
  } catch (err) {
    console.log('sendCode failed:', err.errorMessage || err.message || String(err));
  }
  try { await client.disconnect(); } catch (e) {}
  process.exit(0);
}

main().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  process.exit(1);
});
