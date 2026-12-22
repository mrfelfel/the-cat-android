# Cat Home — Server & App Technical Spec

Scope: make the Cat tab (`assets/cat`) a server-driven super-app home: every home
layout is editable from the server, username trading has a real contract, internal
links open native pages as dialogs, paid services (charge / stars / premium) run on
the app's real payment stack behind server switches, and bot mini apps drive the
games page. Brands and the server can each turn whole sections off.

Current seams this builds on:

- Page shell: `assets/cat/{index,data,ui,pages,sheet,bridge}.js` — plain scripts,
  `location.hash` router, no framework.
- App↔page bridge: `CatWebFragment.Bridge` (`CatNative.state()`, `CatNative.sheet()`)
  in; `CatSetTheme` / `CatApplyState` / `CatGoRoot` out. Back ladder:
  sheet → `webView.goBack()` → leave tab (`handleBack`).
- Server truth already arrives through `help.getAppConfig` (see
  `TheCatServers.serverSupportsPremium` — `premium_purchase_blocked`,
  `stars_purchase_blocked`, `email_signup_enabled`).
- Payments: Iran path only — Zibal/Shaparak checkout with `catroom.ir` callbacks
  (`docs/PAYMENT_BROWSER_HANDOFF.md`); Stars/Premium through the app's own
  invoice/WebView path (standalone) or Bazaar IAB (Bazaar flavor).
- Brands: `org.telegram.thecat.Brand` + `brands/<name>/brand.json` — presentation
  only; never wire identity.

Hard rules that carry over: no Telegram anything (not even `isTelegram`), links
are `cr0.ir` / `cat://` only (never `t.me`), no Stripe/Play, the page keeps its DOM
(native never rebuilds the tab), no red accent in the page theme.

---

## 1. Server-driven home config

### 1.1 Transport

One appConfig key, `cat_home_config`, a JSON document (≤ 32 KB). The app caches it
per server id in local prefs and pushes it to the page with a new bridge call.
The React client never renders bundled content when this key is missing: it
shows skeletons and then an empty state. Only the account profile is always
rendered from account state. (The legacy bundled page still has its own
`data.js` fallback and is not the target.)

`MessagesController` already re-reads appConfig on every refresh; the panel
listener re-pushes when the value changes. A page pull (`CatPull()`) may also
request a force refresh through `CatNative.refresh()`.

### 1.2 Document shape

```jsonc
{
  "v": 1,
  "sections": [                       // order = render order on home
    { "t": "wallet" },
    { "t": "tiles", "id": "qg", "items": [
        { "route": "games",    "label": "بازی‌ها", "icon": "game",   "on": true },
        { "route": "board",    "label": "برترین‌ها", "icon": "trophy", "on": true },
        { "route": "invite",   "label": "ماموریت‌ها", "icon": "gift", "on": true },
        { "route": "market",   "label": "بازار",  "icon": "shop",   "on": true },
        { "route": "premium",  "label": "پرمیوم", "icon": "crown",  "on": true },
        { "route": "stars",    "label": "استارز", "icon": "star",   "on": true },
        { "route": "charge",   "label": "شارژ",   "icon": "bolt",   "on": true }
        // apps bazaar tile is gone; do not re-add it
    ] },
    { "t": "car", "id": "groups", "title": "برترین گروه‌ها", "on": true, "items": [
        { "title": "گیمرهای ایران", "sub": "۱۲٫۴K عضو", "badge": "رتبه ۱",
          "link": "cr0.ir/irgamers" }            // resolves natively, §4
    ] },
    { "t": "car", "id": "ads", "title": "آگهی شده‌ها", "on": true, "items": [
        { "listingId": 2 }                       // market listings, §2
    ] },
    { "t": "car", "id": "hot", "title": "داغ ترین‌ها", "on": true, "items": [
        { "title": "meow", "sub": "+۲۲٪ این هفته", "badge": "۱۲ پیشنهاد تازه",
          "link": "cr0.ir/meow" }
    ] },
    { "t": "car", "id": "near", "title": "نزدیک‌ترین‌ها", "on": true, "items": [
        { "title": "کافه گلدیس", "sub": "۳۵۰ متر", "badge": "کافه و رستوران",
          "link": "cat://place/42" }
    ] }
  ],
  "features": { ... },                 // §7
  "prices": { "tomanPerPoint": 10, "pointsPerStar": 100 }   // §6.3
}
```

Section types (closed set, page renders each with its existing layout):

| `t`     | rendered by            | notes |
|---------|------------------------|-------|
| `wallet`| `wallet()`             | account state still arrives via `CatApplyState`; never from config |
| `tiles` | `qg()`                 | order and visibility fully server-set |
| `car`   | `car(title, cards)`    | card body keyed by `id` (`groups`/`ads`/`hot`/`near`) |
| `banner`| `banner()`             | image banners; `items[].image` is required (HTTPS, 16:7) |
| `featured` | `featured()`        | promoted content; `kind` is `account` or `auction` and kinds never mix |
| `list`  | row list               | optional free section for the server to push one-off lists |

Unknown `t` is ignored (forward compatible). Banner and featured shapes are in
[`CAT_WEB_SERVER_REQUIREMENTS.md`](CAT_WEB_SERVER_REQUIREMENTS.md) §1–§2. `"on": false` removes the item or
section without deleting its block, so toggling is a data edit only.

### 1.3 App side

- `CatHomeConfig` (new, `org.telegram.thecat`): parse/validate/cache the document,
  resolve `features` with the brand layer (§7), expose `toString()` for the bridge.
- `CatWebFragment` pushes it on `onPageFinished` and whenever appConfig changes:
  `CatApplyConfig(<json>)`.
- Page: `bridge.js` stores it in `HOMECFG` and re-runs `show()`; `pages.js` home
  becomes a pure function of `HOMECFG`; the React client has no bundled content fallback (skeletons + empty state only).

### 1.4 What stays out of the server

Wallet numbers, avatar, score/level — they are account state and continue through
`CatApplyState`. The server must never invent a balance.

---

## 2. Username market — buy/sell contract and display

The traded asset is a **username handle** (and later collectible usernames). There
is no "listing object" on the client beyond what the server returns.

### 2.1 Listing model (server → page)

```jsonc
{
  "id": 2,
  "handle": "meow",            // the username itself, ASCII
  "kind": "username",          // username | collectible | number
  "state": "sale",             // sale | auction | sold | mine | relisted
  "price": 12000,              // points; 0 on "mine"/"sold" rows
  "currency": "point",
  "owner": "zeytoon",          // owner handle, never a display name
  "ownerId": 9001,
  "tier": 0,                   // rarity bucket, server-computed (see 2.3)
  "history": [ ... 14 ints ... ],
  "offers": [ { "handle": "mina", "amount": 11500, "ago": "۲ روز پیش", "me": false } ],
  "myBid": 0
}
```

REST/TL endpoints the app talks to (through the Cat server, not Telegram APIs):

- `market.list {q,kind,sort,offset}` → listings
- `market.listing {id}` → one listing + offers + history
- `market.buy {id}` → escrowed purchase against the wallet
- `market.bid {id,amount}` / `market.withdraw {id}`
- `market.sell {handle,price}` / `market.relist` / `market.cancel`
- `market.my` → the account's own listings

Purchase is two-step in the UI (button → confirm) but one call on the wire; the
wallet is debited only by the server, and the client re-reads balance afterwards
(`StarsController` refresh / `CatApplyState`).

### 2.2 Display rules

- Every identity on the page is a **handle**: `@meow`. Owner rows, offer rows,
  board rows, friend rows — all handles.
- **No Persian names anywhere in market/identity surfaces.** Persian strings stay
  UI chrome only (section titles, buttons, empty states).
- Card anatomy (current `adCards()` / `mrow()`): avatar placeholder (first letter
  of handle, tier color), `@handle`, `آگهی @owner`, price in تومان with strikethrough
  reference, tier chip (`افسانه‌ای`…`معمولی`) only in the sheet.
- The sheet keeps the existing order: value → chart → **actions** → facts → offers.
- A listing without a live price still shows its last traded value (`est`), so an
  owned asset never looks blank.

### 2.3 Rarity

`tier = f(len, charset, kind)` — keep the current `len()` ladder (≤3 legendary …
≥8 common) but let the server send `tier` in the listing so branding can change
the curve without shipping an app. Page trusts the server value when present.

### 2.4 Listing page routes

`#market` (was `#shop`) is the market browser; `#mine` is "دارایی‌های من". The
sheet opens for any listing id from any card (`op(id)`), including home strips.

---

## 3. Identity: handles only

System-wide rule that this panel makes visible:

- Usernames: ASCII `[a-z0-9_]`, 5–32 chars (collectibles may include `+`/digits).
- A user or group is addressed by **handle + numeric id**. Never by a localized
  or Persian display name.
- Internal pages (profile, group) title with the handle; the app's native profile
  can still show the account's own display name, but every link, share and market
  surface uses the handle.
- Share links are `https://cr0.ir/<handle>`. Invite sharing is code-based: the
  code and the link are sent as separate strings and the code is entered in the
  app; the client does not parse `?start=` for attribution.

---

## 4. Internal links — `cr0.ir` / `cat://` into native dialogs

### 4.1 Grammar

Same one the app already parses in `LaunchActivity` / `ChatActivity`:

| URL | opens |
|-----|-------|
| `cr0.ir/<handle>` | user profile (`ProfileActivity`) |
| `cr0.ir/<chat>/<msg>` | chat at message |
| `cr0.ir/g/<handle>` / `cat://group/<id>` | group page |
| `cat://user/<id>` | user profile by id |
| `cat://place/<id>` | venue/place profile |
| `cat://miniapp/<bot>?startapp=<payload>` | bot mini app (§8) |
| `cat://route/<page>` | page router (`games`, `board`, …) |

Anything else goes to the system browser (`cr0.ir` web), never a Telegram path.

### 4.2 Page → app call

```js
CatNative.openLink('cr0.ir/zeytoon')   // any card/row/name tap
```

Java side (`CatWebFragment.Bridge.openLink`): parse with the existing `LaunchActivity`
matcher, then **present the target as a dialog over the Cat tab** —
`ProfileActivity` / chat / `BotWebViewSheet` pushed onto the fragment stack, not a
full task switch. The WebView and its history stay alive underneath.

### 4.3 Back contract

Back from the dialog pops the dialog only (`handleBack` ladder already does this:
sheet → page history → leave tab; a native dialog on top is consumed by the app's
own fragment back first). So tapping a name and pressing back always lands on the
same page position the user left — no reload, no route change.

In-page UI: every tappable name gets a `data-link="cr0.ir/..."` and the page calls
`CatNative.openLink`; in the browser preview (no `CatNative`) it falls back to
`location.hash` profile stubs so the harness still works.

---

## 5. User & group pages

Two layers, deliberately:

1. **Native dialog** (primary): tapping a handle opens the real `ProfileActivity`
   or group chat — messaging, members, actions all keep working for free.
2. **In-page stub** (secondary, server-editable): `#u/<handle>` and `#g/<handle>`
   render a compact card (avatar, handle, stats, buttons «پیام» / «مشاهدهٔ پروفایل»)
   for surfaces that must stay inside the panel (e.g. a market counterparty).
   «مشاهدهٔ پروفایل» then calls `CatNative.openLink`.

Group cards on home (`sections[id=groups].items`) always deep-link natively (4.1);
the in-page stub is only for in-sheet/in-market contexts.

---

## 6. Charge, Stars, Premium — real payments behind switches

### 6.1 Charge / bills / insurance (§6 of the ask)

`#charge` lists operator products from the server:

```jsonc
{ "t": "charge", "on": true, "items": [
    { "id": "mci",  "title": "خرید شارژ", "sub": "همراه اول · ایرانسل · رایتل",
      "method": "zibal", "catalog": "charge", "on": true },
    { "id": "bill", "title": "پرداخت قبض", "sub": "برق · گاز · آب",
      "method": "zibal", "catalog": "bill", "on": true }
] }
```

Flow: pick product → native checkout handoff (`docs/PAYMENT_BROWSER_HANDOFF.md`:
system browser to Zibal/Shaparak, `catroom.ir` callback, `webauth://` return) →
result sheet back on the panel. Whole catalog can be disabled (`features.charge`)
or per item (`on`).

### 6.2 Stars & Premium (§7)

Page purchase buttons stop toasting and call native:

```js
CatNative.buyStars(500)     // → StarsIntroActivity.StarsOptionsSheet / invoice path
CatNative.buyPremium('y')   // → PremiumPreviewFragment
```

The app uses the same payment stack the rest of the client already uses (Bazaar IAB
on the Bazaar flavor, invoice/WebView on standalone). Prices shown in the panel are
**read from that system** (`BuyStars` product prices / `PremiumPreview` products)
through `CatApplyState`, not hardcoded `PREM`/`STARP` rows in `data.js` — the server
may only re-order/enable them, not override the numbers.

`TheCatServers.serverSupportsPremium` (appConfig `premium_purchase_blocked` /
`stars_purchase_blocked`) is the master kill switch: when locked, the tiles hide
and the routes show a locked empty state.

### 6.3 Points ↔ Toman ↔ Stars

`prices.tomanPerPoint` / `prices.pointsPerStar` in the home config replace the
`data.js` constants. Stars balance itself always comes from `StarsController`
through `CatApplyState` — never from config.

---

## 7. Feature switches (server + brand)

`features` block in `cat_home_config`, each key one of `true` / `false` /
`{"byBrand": {"TheCat": true, "other": false}}`:

| key | controls |
|-----|----------|
| `market`   | market tile, `#market`/`#mine`, ads strip |
| `charge`   | charge tile + route |
| `games`    | games tile + route + mini apps |
| `premium`  | premium tile/route (also gated by `serverSupportsPremium`) |
| `stars`    | stars tile/route (also gated by `starsLocked`) |
| `invite`   | invite/mission tile + route |
| `board`    | leaderboard tile + route |
| `groups`   | home groups strip |
| `near`     | home near strip |
| `appsBazaar` | must stay **false** (§9) |

Effective value = `server && brand && flavor` — any side can turn a feature off,
never on. The **flavor** term is fixed by the build:

- `market` is forced **off** in every store build (Bazaar/Play/Huawei) by
  `CatHomeConfig.marketAllowed()` — the client injects `features.market=false`
  into the pushed document and never calls market endpoints there. Store builds
  must not offer the market at all: its trades bypass store billing and get an
  app pulled. Only the direct (standalone) build can show it.

Business rules behind this (from the product discussion):

- **Stars are a soft coin, not money.** No cash-out/withdrawal endpoint exists;
  nothing in the UI promises star→Toman redemption.
- Real-value settlement runs on **TON through the web fragment** (cr0.ir), not
  in-app billing; store commissions (30% + 10% VAT; Play ≈43%) would otherwise
  eat a marketplace alive.
- Toman figures in the market UI are **estimates for orientation only**.


against the other. Brand input comes from `brands/<name>/brand.json`
(`"catFeatures": {...}`), read once via `Brand`; the server wins on ties when it
explicitly sets a key to `false`.

---

## 8. Games page → bot mini apps

Games cards stop being fake rows and open **bot mini apps** with a
server-controlled deep link:

```jsonc
{ "t": "games", "items": [
    { "id": "dots", "title": "نقطه‌خط", "sub": "دو نفره یا مقابل ربات",
      "players": "۲ نفر", "reward": 40, "tier": 3, "icon": "game", "badge": "داغ",
      "link": "cat://miniapp/catgamesbot?startapp=dots", "on": true },
    { "id": "word", "title": "حدس کلمه", "link": "cat://miniapp/wordbot",
      "fallback": "cr0.ir/wordbot", "on": true }
] }
```

- `CatNative.openLink` (§4) routes `cat://miniapp/...` to `BotWebViewSheet` via
  `WebViewRequestProps.of(...)` — the same path `LaunchActivity` already uses for
  attach-menu bots (`WebViewRequestProps` + `BotWebViewSheet`, `startapp` payload
  preserved).
- `fallback` opens when the bot/mini app cannot run (old app, bot missing) —
  usually a `cr0.ir` page.
- Order, titles, rewards, enable flags and the `link` itself are all server data;
  the page never hardcodes a bot name.

---

## 9. Apps bazaar — removed

The "بازارچه" (other apps) tile, `#bazaar` route and `APPS`/`SRV` app rows leave the
page in this pass. Server `appsBazaar` exists only so a future build can re-enable
an empty scaffold deliberately; default and shipped value is `false`, and the
bundled default config does not include the tile.

---

## 10. Bridge additions (summary)

| call | direction | purpose |
|------|-----------|---------|
| `CatApplyConfig(json)` | app → page | home config + features + prices |
| `CatApplyState(json)` | app → page | account (unchanged; + optional product prices) |
| `CatNative.openLink(url)` | page → app | internal link → native dialog |
| `CatNative.buyStars(n)` / `CatNative.buyPremium(plan)` | page → app | real purchase UI |
| `CatNative.refresh()` | page → app | force appConfig/balance re-fetch |
| `CatNative.sheet(bool)` | page → app | unchanged |
| `CatNative.state()` | page → app | unchanged |

---

## 11. Implementation plan (phases)

Each phase is shippable alone; the page keeps rendering from the bundled default
config until the server sends one.

**P1 — config substrate.** `home.default.json` extraction, `CatHomeConfig`,
`CatApplyConfig`, home as a pure function of config. Server key `cat_home_config`.
No visual change.

**P2 — links & dialogs.** `CatNative.openLink`, native present-as-dialog, back
contract, name taps across market/home/board. In-page profile stubs.

**P3 — identity & market contract.** Handles-only display sweep (drop Persian
names from market/identity surfaces), server listing model, market endpoints,
two-step buy wired to server debit + balance refresh.

**P4 — paid services.** `buyStars`/`buyPremium` native handoff, charge catalog +
Zibal flow, `prices` from config, kill-switches (`premiumLocked`/`starsLocked`/`features`).

**P5 — games mini apps & bazaar removal.** Games items from config into
`BotWebViewSheet`, remove apps-bazaar tile/route.

**P6 — brand layer.** `brand.json` `catFeatures`, effective-feature resolution,
per-brand home overrides.

### Test harness (existing pattern)

Headless Chrome CDP (:9333) + the `/tmp/cattest*.mjs` scripts grow one file per
phase: config overrides applied through `CatApplyConfig`, link grammar, feature
off removes tile/route, sheet order regression, focus/back ladder regressions.
Native dialog presentation and payment handoff are verified on-device.

### Out of scope

Rewriting the page in a framework; server-side rendering; collectible-username
minting; any Telegram URL or `isTelegram` code path; app-store billing for the
direct (standalone) flavor.