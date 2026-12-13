# The Cat page: dialogs, boot data and the gift/transfer surfaces

Handoff for the Cat tab's web page (`org.telegram.ui.CatWebFragment`). It
covers what the page is, how a dialog is opened, how the safe area is counted,
how boot data survives a late server push, and how recipient lookup and gift
resale work. Written after the 2026-12-12/13 round that made the wallet page
render real rows and unified every sheet.

## What the page is

- `TMessagesProj/src/main/assets/cat-react/index.html` — the shell. Loads
  `assets/gift-card.js` first, then the built bundle `assets/index-*.js`.
- `assets/index-BSCo9Cfk.js` — the **built** React app. Its source is not in
  this repository; edits are surgical string patches into the minified file.
  Always run `node --check` after a patch and test in a browser harness.
- `assets/gift-card.js` — **our** module. It owns everything new: the shared
  sheet, the transaction/gift detail sheet, the gift manager, the Tomo
  transfer/receive dialogs, the layout guard, and the boot cache.
- `assets/cat/data.js` — the bundled fallback document (used only when the
  server never answered). Keep its bot handles in sync with what the server
  sends (`mycat`, not the retired `catgamesbot`).
- Java side: `org.telegram.thecat.CatApi` (bridge actions) and
  `org.telegram.ui.CatWebFragment` (the WebView host, bridge, insets, theme).

The page talks to Java only through `window.CatNative` (`catCall(id, method,
json)`, `state()`, `sheet(open)`, `openMiniApp(bot, payload)`, …) and receives
answers on `window.CatResult(id, ok, json)`.

## Dialogs: one component

`gift-card.js` exposes `window.catSheet({title, render, onClose})` and returns
the body element. Everything user-facing is built on it:

| Surface | Entry point |
|---|---|
| Wallet row detail | `window.catOpenTx(row)` — amount in its own unit, date, peer, note, id, hash; a gift row loads its card and a "sell gift" action |
| Gift manager | `window.catOpenGifts()` — the account's saved gifts, resale price in Stars |
| Tomo transfer | `window.catTransfer()` — recipient lookup, amount, note, submit |
| Tomo receive | `window.catReceive()` — address, copy |

Rules the component enforces, by construction:

- It renders above the WebView (`position:fixed; z-index:99999`) and calls
  `CatNative.sheet(true)` while open, `sheet(false)` on close. That is what
  steps the native floating bar aside; without it the sheet appeared behind
  the bar (the "dialog does not come" report).
- The panel's bottom padding is `20px + var(--san)`. Do not use
  `env(safe-area-inset-bottom)` for this: the WebView reports it
  inconsistently.
- Every value that may be missing goes through `asText()` / `asNumber()`.
- Every bridge call goes through `bridgeCall()`, which wraps the reply id and
  restores the previous `window.CatResult`, and rejects with the server's own
  message/code so the dialog can print it.

The React bundle's own sheet (`Ot`, element ids `#ov`/`#sheet`) still backs the
page's built-in flows (transfer was replaced, others remain). It was given a
hook that also calls `CatNative.sheet(open)`, so every React sheet steps the
bar aside too. The global layout guard (`cat-layout-fix`) wins the cascade and
counts the navigation inset once:

```
html body          { padding-bottom: calc(96px + var(--san)) }
html body #ov      { padding-bottom: var(--san) }
html body #sheet   { margin-bottom: 0; padding-bottom: calc(30px + var(--san)) }
html body .sheet   { padding-bottom: calc(30px + var(--san)) }
```

## Safe area variables

`CatWebFragment.pushInsets()` pushes three CSS variables on
`document.documentElement` (values in CSS px, i.e. divided by density):

- `--sat` — top inset after the pager's own offset.
- `--sab` — bottom inset **plus** the floating bar height while the bar is
  visible. Use it for page content that must clear the bar.
- `--san` — the navigation bar alone. Use it for anything that sits at the
  bottom while the bar is hidden (sheets).

`CatNative.sheet(true)` flips `sheetOpen`, which re-pushes the insets, so a
sheet opens against `--san`, not `--sab`. Counting both was the "buttons under
the phone" bug.

## Boot data: last-good cache

The profile (`CatApplyState`) and the home document (`CatApplyConfig`) are
pushed by Java when they are ready, which can be after the page painted. The
page therefore keeps every good answer in `localStorage` and replays it:

- `cat.state` — the last state with `authed: true`.
- `cat.homeConfig` — the last non-empty home document.

`gift-card.js` wraps both apply functions (after the bundle defines them) to
remember good answers, and on load replays them **only** when the live state
is not authenticated or no config has arrived. A live push always overwrites
the cache. Java's `CatHomeConfig` also persists the document, so
`CatApi.homeConfig` has its own fallback.

## Recipient lookup

`CatApi.searchPeers` answers in two stages:

1. **Local first** (`localPeerMatches`): an exact numeric id via
   `MessagesController.getUser(id)`, a cached username, then a substring match
   (case-insensitive) over `ContactsController.contacts` names and usernames.
   Two characters are enough here; no network call is made if the query is not
   alphanumeric or is shorter than three characters and local already matched.
2. **Server**: `contacts.search`, merged and de-duplicated by user id. An
   empty server answer still falls back to `contacts.resolveUsername`.

Each item carries `id`, `name`, `username`, `photo` and `kind`. The page
renders the name as "name (@username)" and loads the avatar with the
`avatar` action (cached data URI) for every item with `photo: true`.

`resolveUser` stays available for an exact id or username and is used when the
input is purely numeric.

## Gifts

Bridge actions (`CatApi`):

- `myGifts` — `payments.getSavedStarGifts` for self, projected to
  `{savedId, msgId, date, canResell, canExport, canTransfer, giftId, title,
  stars, convertStars}`.
- `setGiftPrice` — `payments.updateStarGiftPrice` with an
  `inputSavedStarGiftUser{msg_id}` reference and a `StarsAmount`; a price of 0
  delists.

The gift manager shows one row per saved gift, with a price input and a
"فروش" button when `canResell > 0`; anything not yet unlocked says so.

The transaction detail sheet loads the public card
(`https://<webBase>/_public/gift/<row>.json`, served by telesrv) which returns
the model image, name, price, traits, unique number, NFT slug, owner address
and a rendered HTML block. `webBase` comes from `state().webBase`.

## Transfer and receive

`catTransfer` is a small state machine: validate (recipient present, amount
≥ 0.001 Tomo i.e. 10^6 nano, note ≤ 128 characters) → busy → success/error.
The amount parser accepts Persian digits and one to nine decimals. The
recipient is resolved while typing; picking a match fills the input and shows
"goes to name (@username)". The bridge call is `transfer` with
`{toUserId|toUsername, amount (nano), comment}`.

`catReceive` reads `wallet` and shows the custodial address with a copy
button; a missing wallet is a message, not an empty sheet.

## Working on the bundle

The page's assets are inside the APK; there is no dev server. Practical loop:

1. Copy `cat-react` into a scratch directory and serve it with a static
   server; stub `window.CatNative` (`catCall`, `state`) and `CatResult`.
2. Patch either file with exact-string replacements, then `node --check`.
3. Bump the `?v=` query on the script tags when the browser caches a file.
4. Verify by reading `document.body.innerText` for the expected rows/values.
5. Rebuild the APK with `scripts/release-apk.sh --arm` and install.

Gotchas that cost time before:

- **Scope.** `gift-card.js` is several IIFEs. A function appended after a
  closing `})();` cannot see `el()` or `bridgeCall()`; check which block a new
  function lands in.
- **`CatResult` ownership.** The bundle assigns `window.CatResult` once. Wrap
  it at call time, route by your own call id, and restore the previous
  handler.
- **Java escapes.** Python replacements can collapse `\\d` to `\d` inside a
  Java string literal; the build fails with "illegal escape character".
- **Imports.** `TL_stars` lives in `org.telegram.tgnet.tl`; `CatApi` needs the
  explicit import.
- **Minified names collide** (`Vt`, `Ot`, `Kt` exist in both React internals
  and the app). Anchor replacements on a longer surrounding string.

## Open items

- The React bundle's source is not in this repository. If it ever returns,
  move `gift-card.js` into real components; until then keep the patches small
  and documented here.
- The native coin screen (`TONIntroActivity`) reads
  `payments.getStarsStatus` for its first page; the server now fills that
  page, so no client change is needed there.
- `data.js` (offline fallback) must mirror the server's home document when a
  card changes; it is only a last resort.
