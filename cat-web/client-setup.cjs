/*
 * Shared Teleproto setup for talking to the Cat server.
 *
 * The server expects TL layer 229, its own RSA key, DC 2 and port 30001.
 * Teleproto ships a newer schema (234), whose parsers understand the server's
 * 229 objects; only the layer number has to be forced back to 229.
 */
const crypto = require('crypto');
const { EventEmitter } = require('events');
const bigInt = require('big-integer');
const { TelegramClient } = require('teleproto');
const { StringSession } = require('teleproto/sessions');
const { ConnectionTCPObfuscated } = require('teleproto/network');
const RSA = require('teleproto/crypto/RSA');
const Registry = require('teleproto/tl/runtime/Registry');

const HOST = '62.220.127.238';
const PORT = Number(process.env.CAT_PORT || 30001);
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

/** cat.* updates that Teleproto's layer does not know about. */
const marketEvents = new EventEmitter();

let patched = false;
function patchLibrary() {
  if (patched) return;
  patched = true;
  // Teleproto reads the layer from the registry at send time.
  Registry.LAYER = 229;

  const { n, e } = keyMaterial();
  const originalGet = RSA._serverKeys.get.bind(RSA._serverKeys);
  RSA._serverKeys.get = (fingerprint) => {
    const known = originalGet(fingerprint);
    if (known !== undefined) return known;
    return { n, e };
  };

  // The server speaks layer 229 and sends two constructors that layer 234
  // dropped: updates.difference#f49ca0 (no flags word) and
  // updateChannelTooLong#108d941f. Map both onto the closest current classes
  // so the background difference loop can consume them.
  const { Api } = require('teleproto');
  const { registry } = Registry;
  const DifferenceNoFlags = {
    fromReader(r) {
      const newMessages = r.tgReadVector();
      const newEncryptedMessages = r.tgReadVector();
      const otherUpdates = r.tgReadVector();
      const chats = r.tgReadVector();
      const users = r.tgReadVector();
      const state = r.tgReadObject();
      return new Api.updates.Difference({ newMessages, newEncryptedMessages, otherUpdates, chats, users, state });
    },
  };
  const ChannelTooLong229 = {
    fromReader(r) {
      const flags = r.readInt();
      const channelId = r.readLong();
      const pts = (flags & 1) ? r.readInt() : 0;
      return new Api.UpdateChannelTooLong({ flags, channelId, pts });
    },
  };
  const originalReaderFor = registry.readerFor.bind(registry);
  const readOldChannel = {
    fromReader(r) {
      const flags = r.readInt();
      const flags2 = r.readInt();
      const id = r.readLong();
      const accessHash = (flags & (1 << 13)) ? r.readLong() : bigInt.zero;
      const title = r.tgReadString();
      const username = (flags & (1 << 6)) ? r.tgReadString() : '';
      const photo = r.tgReadObject();
      const date = r.readInt();
      const restrictionReason = (flags & (1 << 9)) ? r.tgReadVector() : [];
      const adminRights = (flags & (1 << 14)) ? r.tgReadObject() : undefined;
      const bannedRights = (flags & (1 << 15)) ? r.tgReadObject() : undefined;
      const defaultBannedRights = (flags & (1 << 18)) ? r.tgReadObject() : undefined;
      const participantsCount = (flags & (1 << 17)) ? r.readInt() : 0;
      const usernames = (flags2 & 1) ? r.tgReadVector() : [];
      const storiesMaxId = (flags2 & (1 << 4)) ? r.tgReadObject() : undefined;
      const color = (flags2 & (1 << 7)) ? r.tgReadObject() : undefined;
      const profileColor = (flags2 & (1 << 8)) ? r.tgReadObject() : undefined;
      const emojiStatus = (flags2 & (1 << 9)) ? r.tgReadObject() : undefined;
      const level = (flags2 & (1 << 10)) ? r.readInt() : 0;
      const subscriptionUntilDate = (flags2 & (1 << 11)) ? r.readInt() : 0;
      const botVerificationIcon = (flags2 & (1 << 13)) ? r.readLong() : bigInt.zero;
      const sendPaidMessagesStars = (flags2 & (1 << 14)) ? r.readLong() : bigInt.zero;
      const linkedMonoforumId = (flags2 & (1 << 18)) ? r.readLong() : bigInt.zero;
      const linkedCommunityId = (flags2 & (1 << 20)) ? r.readLong() : bigInt.zero;
      return new Api.Channel({
        flags, flags2, id, accessHash, title, username, photo, date: new Date(date * 1000),
        restrictionReason, adminRights, bannedRights, defaultBannedRights, participantsCount,
        usernames, storiesMaxId, color, profileColor, emojiStatus, level,
        subscriptionUntilDate, botVerificationIcon, sendPaidMessagesStars,
        linkedMonoforumId, linkedCommunityId,
      });
    },
  };
  const MarketUpdate229 = {
    fromReader(r) {
      const type = r.readInt();
      const handle = r.tgReadString();
      const listingId = Number(r.readLong());
      const amount = Number(r.readLong());
      const peerId = Number(r.readLong());
      const event = { _: 'cat.marketUpdate', type, handle, listingId, amount, peerId };
      marketEvents.emit('market', event);
      return event;
    },
  };
  registry.readerFor = (constructorId) => {
    const id = constructorId >>> 0;
    if (id === 0xf49ca0) return DifferenceNoFlags;
    if (id === 0x108d941f) return ChannelTooLong229;
    if (id === 0xd49f34c6) return readOldChannel;
    if (id === 0xcb010049) return MarketUpdate229;
    return originalReaderFor(constructorId);
  };
}

function createClient(sessionString = '') {
  patchLibrary();
  const client = new TelegramClient(new StringSession(sessionString), API_ID, API_HASH, {
    connection: ConnectionTCPObfuscated,
    useWSS: false,
    useIPV6: false,
    connectionRetries: 3,
    retryDelay: 500,
    requestRetries: 5,
    timeout: 15,
  });
  client.setLogLevel('info');
  client.session.setDC(DC_ID, HOST, PORT);
  return client;
}

module.exports = { createClient, HOST, PORT, DC_ID, API_ID, API_HASH, marketEvents };
