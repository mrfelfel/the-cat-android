/*
 * Probe: can GramJS handshake with the Cat server's custom DC and RSA key?
 * Run: node probe.cjs
 */
const crypto = require('crypto');
const bigInt = require('big-integer');
const { TelegramClient, Api } = require('telegram');
const { MemorySession } = require('telegram/sessions');
const { ConnectionTCPObfuscated } = require('telegram/network');
const RSA = require('telegram/crypto/RSA');
const { CatGetHomeConfig } = require('./cat-tl.cjs');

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

function tlBytes(buf) {
  const pad = (4 - (buf.length % 4)) % 4;
  const len = Buffer.alloc(4);
  len.writeUInt32LE(buf.length, 0);
  return Buffer.concat([len, buf, Buffer.alloc(pad)]);
}

function fingerprintOf(pem) {
  const key = crypto.createPublicKey({ key: pem, format: 'pem', type: 'pkcs1' });
  const jwk = key.export({ format: 'jwk' });
  const n = Buffer.from(jwk.n, 'base64url');
  const e = Buffer.from(jwk.e, 'base64url');
  const sha = crypto.createHash('sha1').update(Buffer.concat([tlBytes(n), tlBytes(e)])).digest();
  let fp = 0n;
  for (let i = 0; i < 8; i++) fp |= BigInt(sha[12 + i]) << BigInt(8 * i);
  if (fp >= 1n << 63n) fp -= 1n << 64n;
  return { fp, n: bigInt(n.toString('hex'), 16), e: bigInt(e.toString('hex'), 16) };
}

async function main() {
  const { fp, n, e } = fingerprintOf(PEM);
  RSA._serverKeys.set(fp.toString(), { n, e });
  const offered = [];
  global.__offeredFingerprints = offered;
  const originalGet = RSA._serverKeys.get.bind(RSA._serverKeys);
  RSA._serverKeys.get = (key) => {
    offered.push(String(key));
    const found = originalGet(key);
    if (found !== undefined) {
      return found;
    }
    // The server's real fingerprint is not derivable by our helper here; the
    // key material is what matters, so answer any offered fingerprint with it.
    console.log('mapping offered fingerprint', String(key), '-> compiled Cat key');
    return { n, e };
  };
  console.log('custom key fingerprint:', fp.toString(), '(0x' + BigInt.asUintN(64, fp).toString(16) + ')');

  try {
  require('telegram/tl/AllTLObjects').LAYER = 229;
  console.log('patched gramjs layer to', require('telegram/tl/AllTLObjects').LAYER);
} catch (e) {
  console.log('layer patch failed:', e.message);
}

const session = new MemorySession();

// TelegramClient.connect() hardcodes the connection port (80/443), so the
// custom DC port has to be forced here.
class CatConnection extends ConnectionTCPObfuscated {
  constructor(opts) {
    super({ ...opts, port: PORT });
  }
}

const client = new TelegramClient(session, API_ID, API_HASH, {
  connection: CatConnection,
  useWSS: false,
  useIPV6: false,
  connectionRetries: 3,
  retryDelay: 500,
  autoReconnect: false,
  timeout: 10,
  requestRetries: 5,
});
client.setLogLevel('debug');
client.session.setDC(DC_ID, HOST, PORT);

  console.log(`connecting to dc${DC_ID} ${HOST}:${PORT} ...`);
  const started = Date.now();
  const ok = await client.connect();
  console.log(`connect returned ${ok} in ${Date.now() - started} ms; offered [${offered.join(', ')}]`);
  if (!ok) {
    process.exit(2);
  }

  try {
    const home = await client.invoke(new CatGetHomeConfig());
    console.log('homeConfig ok, keys =', Object.keys(home.config || {}).join(','));
  } catch (err) {
    console.log('homeConfig failed:', err.errorMessage || err.message || String(err));
  }

  try {
    const phone = process.argv[2] || '+99999999999';
    console.log('auth.sendCode for', phone);
    const req = new Api.auth.SendCode({
      phoneNumber: phone,
      apiId: API_ID,
      apiHash: API_HASH,
      settings: new Api.CodeSettings({}),
    });
    const sent = await client.invoke(req);
    console.log('sendCode ok:', sent && sent.phoneCodeHash ? 'hash received' : sent);
  } catch (err) {
    console.log('sendCode failed:', err.errorMessage || err.message || String(err), '| code', err.code);
  }

  try {
    await client.disconnect();
  } catch (e) {}
  process.exit(0);
}

main().catch((err) => {
  console.error('probe failed:', err.errorMessage || err.message || err);
  console.error('offered fingerprints:', (global.__offeredFingerprints || []).join(', '));
  process.exit(1);
});
