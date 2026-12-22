# cat-web — local Cat web harness + React port

Two things live here:

- **`serve.cjs`** — serves the original bundled page (`TMessagesProj/src/main/assets/cat`) with a live bridge to the real Cat server, plus a browser login (phone → code → 2FA).
- **`src/`** — the React port of the same page, using the same `styles.css`, Vazir fonts and live bridge.

## Run

```bash
cd cat-web
npm install          # once

# 1) bridge + login + original page: http://localhost:5174
node serve.cjs

# 2) React app (dev): http://localhost:5175
npm run dev
```

Login at `http://localhost:5174/login`; the session is stored in `session.txt`
and reused by both the original page and the React app.

## Build into the app

```bash
npm run build:android
```

Builds a single classic IIFE bundle and copies it to
`TMessagesProj/src/main/assets/cat-react/`. `CatWebFragment` loads that page
(`file:///android_asset/cat-react/index.html`); the old bundled page stays at
`assets/cat/` for reference. `src/bridge.ts` switches to `window.CatNative`
automatically, so the same build talks to `CatApi` inside the app and to
`/rpc` in the browser. Fonts and the four Lottie animations are bundled (no
file:// XHR), and the copied `index.html` is rewritten to a classic `defer`
script because WebView blocks ESM over `file://`.

## How the bridge works

- Teleproto connects to `62.220.127.238:30001` (DC 2) with the Cat server's own
  RSA key and TL layer 229.
- `cat-tl.cjs` hand-writes the `TL_cat` constructors (market, wallet, board,
  profile, ads, services) and parses their responses into the JSON shapes
  `CatApi` uses. Both `marketListing#cb010013` and `marketListing2#cb01005a`
  are parsed, so the same build works before and after the server update.
  `cat.getMyUsernames` falls back to the account username vector when the
  server still answers `NOT_IMPLEMENTED`.
- `client-setup.cjs` also maps the layer-229 constructors that Teleproto 234
  dropped (`updates.difference#f49ca0`, `updateChannelTooLong#108d941f`,
  `channel#d49f34c6`) so the background difference loop runs cleanly.
- Theme: `CatApplyTheme` receives the app's own palette (window background,
  text, subtext, hint, accent, divider, dialog, action bar) as `--tg-*`
  variables, so the page matches the client's theme in both light and dark.
  Outside the app the browser fallbacks in `styles.css` apply.
- `/api/session` returns the current state + home config.
- `/rpc` is a WebSocket request/response channel; `src/bridge.ts` talks to it.

## Screens

- Home (wallet/score/stars, quick tiles, top-3, carousels, games)
- Market + My items, listing detail page (`#listing/<id>`) with price chart,
  buy/bid/withdraw/settle, seller cancel and sell/auction form
- Wallet (TOMO balance, address, receive/copy, transfer, filters, transaction
  detail with tx hash)
- Leaderboard (spent / stars / score), profile (surrender with source + fee),
  invite (share code and link separately, enter a friend's code once), games,
  services (catalog + checkout), ads (buy/manage),
  activity feed (`#activity`, market pushes)

## Server-driven home

The React home renders content only from `cat_home_config`: `sections`
(including `banner` and `featured` with `kind: account|auction`), `games`,
`charge`, `invite`, `premium`, `stars`. Navigation tiles are app chrome and are
always present (a server `tiles` section may reorder or hide them). Missing
content shows a skeleton and then an empty state. Only the account profile (and wallet
state) renders from account data. Full contract and a complete example:
[`../docs/CAT_WEB_SERVER_REQUIREMENTS.md`](../docs/CAT_WEB_SERVER_REQUIREMENTS.md).

Lottie icons for tomo/star/wallet/blockchain are bundled under `public/lottie`
(downloaded from cr0.ir); copy them into the Android assets when the page moves
into the app.

## Data semantics (important)

- `state.balance` is the **star balance** (`appProfile.starsBalance`), not money.
- `state.score` is the points/rating used by the leaderboard and home card.
- Wallet balances are **nanoton**; display with `tomo()` (1 TOMO = 10^9).
- UI shows **تومو (تومان)**: 1 Tomo = 1 Toman, the internal Cat blockchain unit,
  used for market, auctions and services inside Cat.
- Leaderboard kinds: `0` spent stars, `1` star balance, `2` score.
- Server gaps and repro steps: [`../docs/CAT_BACKEND_GAPS.md`](../docs/CAT_BACKEND_GAPS.md).

## Known server gaps

- `ads` with a valid slot → `INTERNAL_SERVER_ERROR`.
- `wallet.getTransactions` → `NOT_IMPLEMENTED`.
- `updates.difference#f49ca0` from layer 229 is unknown to Teleproto 234.
- `marketListing.history` is empty on the server, so the price chart shows its
  "no history" state until trades populate it.
- Avatars use MTProto `downloadProfilePhoto` in the local bridge; the Android app
  currently only forwards the user's own photo (see backend gaps #10).

## Building another mini app

`STYLE_GUIDE.md` is the design contract: theme tokens (`--tg-*`), typography,
radii, component classes, motion rules, performance tiers, bridge calls and a
starter skeleton. Reuse those classes instead of copying screens.
