/*
 * Hand-written TL for the Cat server's custom constructor range, built for
 * Teleproto. Requests serialize themselves; responses are parsed into the
 * same JSON shapes CatApi produces for the bundled page.
 */
const bigInt = require('big-integer');
const { Api } = require('teleproto');

const TL_VECTOR = 0x1cb5c415;
const JSON_BOOL = 0xc7345e6a;
const JSON_NULL = 0x3f6d7b68;
const JSON_STRING = 0xb71e767a;
const JSON_ARRAY = 0xf7444763;
const JSON_OBJECT = 0x99c1d49d;
const JSON_OBJECT_VALUE = 0xc0de1bd9;
const JSON_NUMBER = 0x2be0dfa4;

/* ── writing ─────────────────────────────────────────────────────────── */

function i32(v) {
  const b = Buffer.alloc(4);
  b.writeInt32LE(v | 0, 0);
  return b;
}
function u32(v) {
  const b = Buffer.alloc(4);
  b.writeUInt32LE(v >>> 0, 0);
  return b;
}
function i64(v) {
  const b = Buffer.alloc(8);
  b.writeBigInt64LE(BigInt(v || 0), 0);
  return b;
}
// TL strings use the compact header: one byte for lengths up to 253, or 254
// followed by a 3-byte little-endian length. The 4-byte form is not TL and the
// server's admission scan rejects the trailing bytes.
function tlHeader(length) {
  if (length <= 253) return Buffer.from([length]);
  const h = Buffer.alloc(4);
  h[0] = 254;
  h[1] = length & 255;
  h[2] = (length >> 8) & 255;
  h[3] = (length >> 16) & 255;
  return h;
}

function str(s) {
  const d = Buffer.from(s == null ? '' : String(s), 'utf8');
  const head = tlHeader(d.length);
  const pad = Buffer.alloc((4 - ((head.length + d.length) % 4)) % 4);
  return Buffer.concat([head, d, pad]);
}
function bool(v) {
  return i32(v ? 1 : 0);
}
function double(v) {
  const b = Buffer.alloc(8);
  b.writeDoubleLE(Number(v) || 0, 0);
  return b;
}
function vec(items) {
  return Buffer.concat([u32(TL_VECTOR), i32(items.length), ...items]);
}
function writeJson(v) {
  if (v === null || v === undefined) return u32(JSON_NULL);
  if (typeof v === 'boolean') return Buffer.concat([u32(JSON_BOOL), bool(v)]);
  if (typeof v === 'number') return Buffer.concat([u32(JSON_NUMBER), double(v)]);
  if (typeof v === 'string') return Buffer.concat([u32(JSON_STRING), str(v)]);
  if (Array.isArray(v)) return Buffer.concat([u32(JSON_ARRAY), vec(v.map(writeJson))]);
  const entries = Object.keys(v).map((k) =>
    Buffer.concat([u32(JSON_OBJECT_VALUE), str(k), writeJson(v[k])]));
  return Buffer.concat([u32(JSON_OBJECT), vec(entries)]);
}

/* ── reading ─────────────────────────────────────────────────────────── */

function num(v) {
  if (typeof v === 'bigint') return Number(v);
  if (v && typeof v.toString === 'function') return Number(v.toString());
  return Number(v);
}

function readJson(r) {
  const ctor = r.readInt() >>> 0;
  switch (ctor) {
    case JSON_NULL:
      return null;
    case JSON_BOOL:
      return r.readInt() !== 0;
    case JSON_STRING:
      return r.tgReadString();
    case JSON_NUMBER:
      return r.readDouble();
    case JSON_ARRAY: {
      const v = r.readInt() >>> 0;
      if (v !== TL_VECTOR) throw new Error('bad array vector 0x' + v.toString(16));
      const n = r.readInt();
      const out = [];
      for (let i = 0; i < n; i++) out.push(readJson(r));
      return out;
    }
    case JSON_OBJECT: {
      const v = r.readInt() >>> 0;
      if (v !== TL_VECTOR) throw new Error('bad object vector 0x' + v.toString(16));
      const n = r.readInt();
      const out = {};
      for (let i = 0; i < n; i++) {
        const c = r.readInt() >>> 0;
        if (c !== JSON_OBJECT_VALUE) throw new Error('bad json object value 0x' + c.toString(16));
        out[r.tgReadString()] = readJson(r);
      }
      return out;
    }
    default:
      throw new Error('unknown json constructor 0x' + ctor.toString(16));
  }
}

function readVector(r, readItem) {
  // The server omits the 0x1cb5c415 vector constructor on method-level
  // vectors; accept both forms.
  let n = r.readInt();
  if ((n >>> 0) === TL_VECTOR) n = r.readInt();
  if (n < 0 || n > 100000) throw new Error('bad vector count ' + n);
  const out = [];
  for (let i = 0; i < n; i++) out.push(readItem(r));
  return out;
}

function readMarketOffer(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010015) throw new Error('bad offer ctor 0x' + ctor.toString(16));
  return {
    handle: r.tgReadString(),
    amount: num(r.readLong()),
    ago: r.tgReadString(),
    me: r.readInt() !== 0,
  };
}

function readMarketListingRaw(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010013 && ctor !== 0xcb01005a) {
    throw new Error('bad listing ctor 0x' + ctor.toString(16));
  }
  const out = {
    id: num(r.readLong()),
    handle: r.tgReadString(),
    kind: r.readInt(),
    state: r.readInt(),
    price: num(r.readLong()),
    owner: r.tgReadString(),
    ownerId: num(r.readLong()),
    tier: r.readInt(),
    history: readVector(r, (rr) => num(rr.readLong())),
    offers: readVector(r, readMarketOffer),
    myBid: num(r.readLong()),
    saleMode: r.readInt(),
    endsAt: r.readInt(),
    topBid: num(r.readLong()),
    bidCount: r.readInt(),
  };
  if (ctor === 0xcb01005a) {
    out.feePercent = r.readInt();
    out.source = r.tgReadString();
    out.originPeerId = num(r.readLong());
    out.originTitle = r.tgReadString();
    out.netAmount = num(r.readLong());
  }
  return out;
}

function readListings(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010012) throw new Error('bad listings ctor 0x' + ctor.toString(16));
  return { items: readVector(r, readMarketListingRaw), total: r.readInt() };
}

function readWallet(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010046) throw new Error('bad wallet ctor 0x' + ctor.toString(16));
  return { address: r.tgReadString(), balance: num(r.readLong()), held: num(r.readLong()) };
}

function readLeaderboard(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010043) throw new Error('bad leaderboard ctor 0x' + ctor.toString(16));
  const kind = r.readInt();
  const entries = readVector(r, (rr) => {
    const c = rr.readInt() >>> 0;
    if (c !== 0xcb010042) throw new Error('bad board entry 0x' + c.toString(16));
    return { rank: rr.readInt(), userId: num(rr.readLong()), value: num(rr.readLong()) };
  });
  return { kind, entries };
}

function readAppProfile(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010044) throw new Error('bad profile ctor 0x' + ctor.toString(16));
  return {
    userId: num(r.readLong()),
    starsBalance: num(r.readLong()),
    score: r.readInt(),
    wins: r.readInt(),
  };
}

function readAdRaw(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010047) throw new Error('bad ad ctor 0x' + ctor.toString(16));
  return {
    adId: num(r.readLong()),
    kind: r.readInt(),
    ownerId: num(r.readLong()),
    handle: r.tgReadString(),
    link: r.tgReadString(),
    slot: r.tgReadString(),
    endsAt: r.readInt(),
    spendTomo: num(r.readLong()),
  };
}

function readAds(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010048) throw new Error('bad ads ctor 0x' + ctor.toString(16));
  return {
    slot: r.tgReadString(),
    items: readVector(r, readAdRaw),
    total: r.readInt(),
  };
}

function readServices(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010032) throw new Error('bad catalog ctor 0x' + ctor.toString(16));
  return {
    items: readVector(r, (rr) => {
      const c = rr.readInt() >>> 0;
      if (c !== 0xcb010035) throw new Error('bad service item 0x' + c.toString(16));
      return {
        id: rr.tgReadString(),
        title: rr.tgReadString(),
        sub: rr.tgReadString(),
        method: rr.tgReadString(),
        catalog: rr.tgReadString(),
        icon: rr.tgReadString(),
        on: rr.readInt() !== 0,
      };
    }),
  };
}

function readCheckout(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010034) throw new Error('bad checkout ctor 0x' + ctor.toString(16));
  return { url: r.tgReadString(), returnUrl: r.tgReadString(), ref: r.tgReadString() };
}

function readMyUsernameEntry(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb01005c && ctor !== 0xcb010060) throw new Error('bad myUsernameEntry ctor 0x' + ctor.toString(16));
  const flags = r.readInt();
  const entry = {
    username: r.tgReadString(),
    source: r.tgReadString(),
    peerId: num(r.readLong()),
    title: r.tgReadString(),
    feePercent: r.readInt(),
    canSurrender: r.readInt() !== 0,
    collectible: false,
    reason: '',
  };
  if (ctor === 0xcb010060) entry.collectible = r.readInt() !== 0;
  if (flags & 1) entry.reason = r.tgReadString();
  return entry;
}

function readAttachTargets(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010062) throw new Error('bad attachTargets ctor 0x' + ctor.toString(16));
  return {
    items: readVector(r, (rr) => {
      const c = rr.readInt() >>> 0;
      if (c !== 0xcb010061) throw new Error('bad attachTarget ctor 0x' + c.toString(16));
      const flags = rr.readInt();
      return {
        kind: rr.readInt(),
        id: num(rr.readLong()),
        title: rr.tgReadString(),
        username: (flags & 1) ? rr.tgReadString() : '',
      };
    }),
  };
}

function readTakebackQuote(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb010065) throw new Error('bad takebackQuote ctor 0x' + ctor.toString(16));
  const purchasePrice = num(r.readLong());
  const gasFee = num(r.readLong());
  return { purchasePrice, gasFee, total: purchasePrice + gasFee };
}

function readMyUsernames(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0xcb01005d) throw new Error('bad myUsernames ctor 0x' + ctor.toString(16));
  return {
    usernames: readVector(r, (rr) => rr.tgReadString()),
    entries: readVector(r, readMyUsernameEntry),
  };
}

/* ── request base and constructors ──────────────────────────────────── */

class CatRequest {
  constructor(id, className, args) {
    this.CONSTRUCTOR_ID = id;
    this.constructorId = id;
    this.className = className;
    this.classType = 'request';
    this.args = args || {};
  }
  async resolve() {}
  argsBytes() { return Buffer.alloc(0); }
  getBytes() {
    return Buffer.concat([u32(this.CONSTRUCTOR_ID), this.argsBytes()]);
  }
  readResult() {
    throw new Error('readResult not implemented for ' + this.className);
  }
  toJSON() { return this.className; }
}

class CatGetHomeConfig extends CatRequest {
  constructor() { super(0xcb010001, 'TL_cat_getHomeConfig'); }
  readResult(r) {
    const ctor = r.readInt() >>> 0;
    if (ctor !== 0xcb010002) throw new Error('unexpected homeConfig constructor 0x' + ctor.toString(16));
    return { className: 'TL_cat_homeConfig', CONSTRUCTOR_ID: ctor, config: readJson(r) };
  }
}

class CatGetMarketList extends CatRequest {
  constructor(a) { super(0xcb010011, 'TL_cat_getMarketList', a); }
  argsBytes() {
    const a = this.args;
    const flags = (a.q ? 1 : 0) | (a.sellerId ? 2 : 0);
    const parts = [i32(flags)];
    if (a.q) parts.push(str(a.q));
    parts.push(i32(a.kind || 0), i32(a.sort || 0), i32(a.offset || 0), i32(a.limit || 50));
    if (a.sellerId) parts.push(i64(a.sellerId));
    return Buffer.concat(parts);
  }
  readResult(r) { return toListingsJson(readListings(r)); }
}

class CatGetMarketListing extends CatRequest {
  constructor(a) { super(0xcb010014, 'TL_cat_getMarketListing', a); }
  argsBytes() { return i64(this.args.id); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatBuyMarketItem extends CatRequest {
  constructor(a) { super(0xcb010021, 'TL_cat_buyMarketItem', a); }
  argsBytes() { return i64(this.args.id); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatBidMarketItem extends CatRequest {
  constructor(a) { super(0xcb010022, 'TL_cat_bidMarketItem', a); }
  argsBytes() { return Buffer.concat([i64(this.args.id), i64(this.args.amount)]); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatWithdrawBid extends CatRequest {
  constructor(a) { super(0xcb010023, 'TL_cat_withdrawBid', a); }
  argsBytes() { return i64(this.args.id); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatSellMarketItem extends CatRequest {
  constructor(a) { super(0xcb010024, 'TL_cat_sellMarketItem', a); }
  argsBytes() {
    const a = this.args;
    const flags = (a.saleMode ? 1 : 0) | (a.endsAt ? 2 : 0);
    const parts = [i32(flags), i64(a.id), i64(a.price)];
    if (a.saleMode) parts.push(i32(a.saleMode));
    if (a.endsAt) parts.push(i32(a.endsAt));
    return Buffer.concat(parts);
  }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatCancelMarketItem extends CatRequest {
  constructor(a) { super(0xcb010025, 'TL_cat_cancelMarketItem', a); }
  argsBytes() { return i64(this.args.id); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatGetMyMarketItems extends CatRequest {
  constructor(a) { super(0xcb010026, 'TL_cat_getMyMarketItems', a); }
  argsBytes() { return Buffer.concat([i32(this.args.offset || 0), i32(this.args.limit || 50)]); }
  readResult(r) { return toListingsJson(readListings(r)); }
}

class CatSurrenderUsername extends CatRequest {
  constructor(a) { super(0xcb010054, 'TL_cat_surrenderUsername', a); }
  argsBytes() { return Buffer.concat([str(this.args.username), i64(this.args.price)]); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatAcceptBid extends CatRequest {
  constructor(a) { super(0xcb01005b, 'TL_cat_acceptBid', a); }
  argsBytes() { return i64(this.args.id); }
  readResult(r) { return toListingJson(readMarketListingRaw(r)); }
}

class CatGetMyUsernames extends CatRequest {
  constructor() { super(0xcb01005e, 'TL_cat_getMyUsernames'); }
  readResult(r) { return readMyUsernames(r); }
}

class CatAttachUsername extends CatRequest {
  constructor(a) { super(0xcb01005f, 'TL_cat_attachUsername', a); }
  argsBytes() {
    const a = this.args;
    const target = Number(a.target || 0);
    const flags = target === 1 && a.channelId ? 1 : 0;
    const parts = [i32(flags), str(a.username || ''), i32(target)];
    if (flags) parts.push(i64(a.channelId));
    return Buffer.concat(parts);
  }
  readResult(r) {
    const ctor = r.readInt() >>> 0;
    return { ok: ctor === 0x997275b5 };
  }
}

function readBoolResult(r) {
  const ctor = r.readInt() >>> 0;
  return { ok: ctor === 0x997275b5 };
}

class CatGetAttachTargets extends CatRequest {
  constructor() { super(0xcb010063, 'TL_cat_getAttachTargets'); }
  readResult(r) { return readAttachTargets(r); }
}

class CatDetachUsername extends CatRequest {
  constructor(a) { super(0xcb010064, 'TL_cat_detachUsername', a); }
  argsBytes() { return str(this.args.username || ''); }
  readResult(r) { return readBoolResult(r); }
}

class CatGetTakebackQuote extends CatRequest {
  constructor() { super(0xcb010066, 'TL_cat_getTakebackQuote'); }
  readResult(r) { return readTakebackQuote(r); }
}

class CatTakebackUsername extends CatRequest {
  constructor(a) { super(0xcb010067, 'TL_cat_takebackUsername', a); }
  argsBytes() { return str(this.args.username || ''); }
  readResult(r) { return readBoolResult(r); }
}

class CatGetWallet extends CatRequest {
  constructor() { super(0xcb010055, 'TL_cat_getWallet'); }
  readResult(r) { return readWallet(r); }
}

class CatGetLeaderboard extends CatRequest {
  constructor(a) { super(0xcb010051, 'TL_cat_getLeaderboard', a); }
  argsBytes() { return Buffer.concat([i32(this.args.kind || 0), i32(this.args.limit || 50)]); }
  readResult(r) { return readLeaderboard(r); }
}

class CatGetAppProfile extends CatRequest {
  constructor(a) { super(0xcb010052, 'TL_cat_getAppProfile', a); }
  argsBytes() { return i64(this.args.userId || 0); }
  readResult(r) { return readAppProfile(r); }
}

class CatGetAds extends CatRequest {
  constructor(a) { super(0xcb010056, 'TL_cat_getAds', a); }
  argsBytes() {
    return Buffer.concat([str(this.args.slot || 'home_ads'), i32(this.args.offset || 0), i32(this.args.limit || 20)]);
  }
  readResult(r) { return readAds(r); }
}

class CatGetMyAds extends CatRequest {
  constructor() { super(0xcb010057, 'TL_cat_getMyAds'); }
  readResult(r) { return readAds(r); }
}

class CatBuyAd extends CatRequest {
  constructor(a) { super(0xcb010058, 'TL_cat_buyAd', a); }
  argsBytes() {
    const a = this.args;
    return Buffer.concat([i32(a.kind || 0), str(a.handle || ''), i64(a.listingId || 0), i32(a.days || 1)]);
  }
  readResult(r) { return readAdRaw(r); }
}

class CatCancelAd extends CatRequest {
  constructor(a) { super(0xcb010059, 'TL_cat_cancelAd', a); }
  argsBytes() { return i64(this.args.adId || 0); }
  readResult(r) { return readAdRaw(r); }
}

class CatGetServicesCatalog extends CatRequest {
  constructor() { super(0xcb010031, 'TL_cat_getServicesCatalog'); }
  readResult(r) { return readServices(r); }
}

class CatCreateCheckout extends CatRequest {
  constructor(a) { super(0xcb010033, 'TL_cat_createCheckout', a); }
  argsBytes() {
    const a = this.args;
    return Buffer.concat([str(a.serviceId || ''), str(a.product || ''), i64(a.amount || 0)]);
  }
  readResult(r) { return readCheckout(r); }
}

class CatCallService extends CatRequest {
  constructor(a) { super(0xcb010053, 'TL_cat_callService', a); }
  argsBytes() {
    const a = this.args;
    return Buffer.concat([str(a.service || ''), str(a.method || ''), writeJson(a.payload ?? null)]);
  }
  readResult(r) {
    const ctor = r.readInt() >>> 0;
    if (ctor !== 0xcb010045) throw new Error('bad serviceCall ctor 0x' + ctor.toString(16));
    return { payload: readJson(r) };
  }
}

/* ── JSON shapes matching CatApi ────────────────────────────────────── */

function toListingJson(l) {
  return {
    id: l.id,
    handle: l.handle || '',
    kind: l.kind,
    state: l.state,
    price: l.price,
    owner: l.owner || '',
    ownerId: l.ownerId,
    tier: l.tier,
    history: l.history || [],
    offers: l.offers || [],
    myBid: l.myBid || 0,
    saleMode: l.saleMode || 0,
    endsAt: l.endsAt || 0,
    topBid: l.topBid || 0,
    bidCount: l.bidCount || 0,
    feePercent: l.feePercent ?? 0,
    source: l.source || '',
    originPeerId: l.originPeerId || 0,
    originTitle: l.originTitle || '',
    netAmount: l.netAmount || 0,
  };
}

function toListingsJson(list) {
  return { items: (list.items || []).map(toListingJson), total: list.total || 0 };
}

/* ── standard-TL helpers (users) ────────────────────────────────────── */

async function getUsers(client, args) {
  const ids = Array.isArray(args.ids) ? args.ids.filter((x) => x) : [];
  if (!ids.length) return { users: [] };
  const input = ids.map((id) => new Api.InputUser({ userId: bigInt(id), accessHash: bigInt(0) }));
  const res = await client.invoke(new Api.users.GetUsers({ id: input }));
  return {
    users: (res || []).map((u) => ({
      id: num(u.id),
      name: [u.firstName, u.lastName].filter(Boolean).join(' ') || u.username || '',
      username: u.username || '',
    })),
  };
}

async function resolveUser(client, args) {
  let id = args.userId || 0;
  let username = String(args.username || '').replace(/^@/, '');
  if (!id && username) {
    const res = await client.invoke(new Api.contacts.ResolveUsername({ username }));
    const user = (res.users || [])[0];
    if (!user) throw { code: 'PEER_ID_INVALID', message: 'کاربر پیدا نشد' };
    id = num(user.id);
    return { id, name: [user.firstName, user.lastName].filter(Boolean).join(' ') || user.username || '', username: user.username || '' };
  }
  const r = await getUsers(client, { ids: [id] });
  const u = r.users[0];
  if (!u) throw { code: 'PEER_ID_INVALID', message: 'کاربر پیدا نشد' };
  return u;
}

async function myUsernames(client) {
  try {
    const res = await client.invoke(new CatGetMyUsernames());
    if (res && res.entries && res.entries.length) return res;
    if (res && (res.entries || res.usernames)) {
      const me = await client.getMe();
      const list = (me.usernames || []).filter((u) => u.active !== false).map((u) => u.username).filter(Boolean);
      if (!list.length && me.username) list.push(me.username);
      return { usernames: res.usernames.length ? res.usernames : list, entries: res.entries || [] };
    }
  } catch (e) {
    // Server without cat.getMyUsernames yet — fall back to the account vector.
  }
  const me = await client.getMe();
  const list = (me.usernames || []).filter((u) => u.active !== false).map((u) => u.username).filter(Boolean);
  if (!list.length && me.username) list.push(me.username);
  return { usernames: list, entries: [] };
}


/* ── wallet transactions ────────────────────────────────────────────── */

function readTxPeer(r) {
  const ctor = r.readInt() >>> 0;
  switch (ctor) {
    case 0xd4ea706d: {
      const flags = r.readInt();
      const userId = num(r.readLong());
      const address = r.tgReadString();
      return { type: 'user', userId, address };
    }
    case 0x062cc1bc: {
      const flags = r.readInt();
      const address = r.tgReadString();
      return { type: 'address', address };
    }
    case 0xe595186e: {
      const flags = r.readInt();
      const address = r.tgReadString();
      return { type: 'onramp', address, provider: r.tgReadString() };
    }
    case 0x728bed5a:
      return { type: 'unsupported' };
    case 0x54e70c31: {
      const flags = r.readInt();
      const channelId = num(r.readLong());
      const address = r.tgReadString();
      return { type: 'channel', channelId, address };
    }
    case 0xf4729499: {
      r.readInt();
      return { type: 'gift' };
    }
    default:
      throw new Error('unknown tx peer 0x' + ctor.toString(16));
  }
}

function readTransaction(r) {
  const ctor = r.readInt() >>> 0;
  if (ctor !== 0x952dc143) throw new Error('bad transaction ctor 0x' + ctor.toString(16));
  const flags = r.readInt();
  const incoming = (flags & 1) !== 0;
  const gasless = (flags & 2) !== 0;
  const failed = (flags & 4) !== 0;
  const id = r.tgReadString();
  const amount = num(r.readLong());
  const fee = num(r.readLong());
  const date = r.readInt();
  const peer = readTxPeer(r);
  const comment = (flags & 8) ? r.tgReadString() : '';
  const txHash = (flags & 16) ? r.tgReadString() : '';
  if (flags & 128) throw new Error('nft transaction not supported by the local bridge');
  return { id, incoming, gasless, failed, amount, fee, date, peer, comment, txHash };
}

class CatGetTransactions extends CatRequest {
  constructor(a) { super(0xa8830a83, 'TL_wallet_getTransactions', a); }
  argsBytes() {
    const a = this.args;
    const flags = (a.inbound ? 1 : 0) | (a.outbound ? 2 : 0);
    return Buffer.concat([i32(flags), str(a.offset || ''), i32(a.limit || 50)]);
  }
  readResult(r) {
    const ctor = r.readInt() >>> 0;
    if (ctor !== 0x4322d5a5) throw new Error('bad transactions ctor 0x' + ctor.toString(16));
    const flags = r.readInt();
    const balance = num(r.readLong());
    const txs = readVector(r, readTransaction);
    const nextOffset = (flags & 1) ? r.tgReadString() : '';
    const chats = readVector(r, (rr) => rr.tgReadObject());
    const users = readVector(r, (rr) => rr.tgReadObject());
    const userMap = new Map();
    for (const u of users || []) userMap.set(num(u.id), u);
    const chatMap = new Map();
    for (const c of chats || []) chatMap.set(num(c.id), c);
    const items = txs.map((tx) => {
      let peerId = 0;
      let peerName = '';
      let peerUsername = '';
      let address = '';
      if (tx.peer.type === 'user') {
        peerId = tx.peer.userId;
        address = tx.peer.address;
        const u = userMap.get(peerId);
        if (u) {
          peerName = [u.firstName, u.lastName].filter(Boolean).join(' ') || u.username || '';
          peerUsername = u.username || '';
        }
      } else if (tx.peer.type === 'address') {
        address = tx.peer.address;
      } else if (tx.peer.type === 'onramp') {
        address = tx.peer.address;
        peerName = tx.peer.provider;
      } else if (tx.peer.type === 'channel') {
        peerId = tx.peer.channelId;
        address = tx.peer.address;
        const c = chatMap.get(peerId);
        if (c) peerName = c.title || '';
      } else if (tx.peer.type === 'gift') {
        peerName = 'هدیه';
      }
      return {
        id: tx.id, incoming: tx.incoming, gasless: tx.gasless, failed: tx.failed,
        amount: tx.amount, fee: tx.fee, date: tx.date, comment: tx.comment,
        txHash: tx.txHash, peerId, peerName, peerUsername, address,
      };
    });
    return { balance, nextOffset, items };
  }
}

function bytesTl(buf) {
  const head = tlHeader(buf.length);
  const pad = Buffer.alloc((4 - ((head.length + buf.length) % 4)) % 4);
  return Buffer.concat([head, buf, pad]);
}

class CatSendTransfer extends CatRequest {
  constructor(a) { super(0xd9e5d9e2, 'TL_wallet_sendTransfer', a); }
  argsBytes() {
    const a = this.args;
    const payload = Buffer.concat([u32(0xcb010041), i64(a.amount || 0), str(a.comment || '')]);
    const inputUser = new Api.InputUser({ userId: bigInt(a.userId), accessHash: bigInt(a.accessHash || 0) }).getBytes();
    return Buffer.concat([i32(0), bytesTl(payload), inputUser, i64(a.randomId)]);
  }
  readResult() { return { ok: true }; }
}

async function transfer(client, args) {
  let userId = Number(args.toUserId || 0);
  let accessHash = 0;
  let username = String(args.toUsername || '').replace(/^@/, '');
  if (!userId && username) {
    const res = await client.invoke(new Api.contacts.ResolveUsername({ username }));
    const user = (res.users || [])[0];
    if (!user) throw { code: 'PEER_ID_INVALID', message: 'کاربر پیدا نشد' };
    userId = num(user.id);
    accessHash = num(user.accessHash || 0);
  } else if (userId) {
    if (args.accessHash) {
      accessHash = Number(args.accessHash);
    } else {
      const res = await client.invoke(new Api.users.GetUsers({
        id: [new Api.InputUser({ userId: bigInt(userId), accessHash: bigInt(0) })],
      }));
      const user = (res || [])[0];
      if (user) accessHash = num(user.accessHash || 0);
    }
  }
  if (!userId) throw { code: 'PEER_ID_INVALID', message: 'کاربر پیدا نشد' };
  const randomId = BigInt.asIntN(64, BigInt('0x' + require('crypto').randomBytes(8).toString('hex')));
  await client.invoke(new CatSendTransfer({
    userId, accessHash,
    amount: Number(args.amount || 0),
    comment: String(args.comment || ''),
    randomId,
  }));
  return { ok: true };
}

module.exports = {
  CatGetHomeConfig,
  CatGetMarketList,
  CatGetMarketListing,
  CatBuyMarketItem,
  CatBidMarketItem,
  CatWithdrawBid,
  CatSellMarketItem,
  CatCancelMarketItem,
  CatGetMyMarketItems,
  CatSurrenderUsername,
  CatAcceptBid,
  CatGetMyUsernames,
  CatAttachUsername,
  CatGetAttachTargets,
  CatDetachUsername,
  CatGetTakebackQuote,
  CatTakebackUsername,
  CatGetWallet,
  CatGetLeaderboard,
  CatGetAppProfile,
  CatGetAds,
  CatGetMyAds,
  CatBuyAd,
  CatCancelAd,
  CatGetServicesCatalog,
  CatCreateCheckout,
  CatCallService,
  CatGetTransactions,
  transfer,
  getUsers,
  resolveUser,
  myUsernames,
  readJson,
};
