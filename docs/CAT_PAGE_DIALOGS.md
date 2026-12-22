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
`CatApi.homeConfig` has its own fallback. On top of that, `CatApi` keeps an
in-memory snapshot of the four boot reads and prefetches them when the tab
opens — see "Boot reads: snapshot + prefetch" below. The page's
`localStorage` cache covers a re-open; the Java snapshot covers a cold call
inside one process and the first paint's wallet figures.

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

## Performance in the Android WebView

The page's design uses glass (`.glass`, `header:before`, `#ov`, the sheets),
and the bundle sizes its blur from a "perf tier". On Android that tier is
almost always `full`: it only drops to `mid` below 100 Chrome major versions
and to `lite` below 5 cores, so an ordinary 8-core phone runs `blur(20px)` on
every glass card, `blur(14px)` on the sticky header and `blur(40px)` on
sheets. A backdrop blur re-executes against the page content on every frame
the content behind it moves, so scrolling re-blurred a full-width header and
every visible card each frame — the reported single-digit fps and the device
heating up.

Rules that keep the tab in line with the native screens (`gift-card.js`, the
two IIFEs after the boot cache):

- **No backdrop blur, ever, in the WebView.** A `#cat-perf` stylesheet sets
  `backdrop-filter:none!important` on `.glass`, `header:before`, `#ov` and
  both sheet forms. The translucent fills stay; only the per-frame framebuffer
  readback is gone. On this design the backdrop is a flat, already-dark page,
  so blur was almost invisible anyway. Do not re-enable blur for a "full"
  tier — it is what made the page heavy.
- **No decorative shadows.** `.glass` uses a hairline inset ring instead of
  its two shadows, and the icon tiles (`.pl`/`.tc`/`.tl`), the segmented
  control, rows and cards drop `--hs`/shadow entirely.
- **Buttons wear the client's own shape.** 14 dp corners, 44 dp height, bold
  14.5, flat `--tg-accent` fill for `.b.p`, flat accent text for `.b.g`, press
  feedback by opacity (a native ripple stand-in). Our dialogs in
  `gift-card.js` use the same variables and geometry, so a Cat sheet button
  and a Java dialog button read as one family.
- **The shimmer skeleton is static** (`animation:none`, `var(--f2)` fill); it
  was an endless `background-position` animation.
- **The market feed caches its date formatter.** `Intl.DateTimeFormat` is
  wrapped with a per-(locales, options) memo in `gift-card.js`, because the
  feed built one formatter per row per render and a market push re-renders it.
- **`Intl` wrap scope.** The memo replaces `window.Intl.DateTimeFormat` for
  the page only; it returns real formatter instances and keeps
  `supportedLocalesOf`. It is also why the feed's per-row format calls are
  cheap now.

The animation policy in the bundle (`function O()`) was patched: a `full` tier
now means "animate only while intersecting", the same as `mid`, instead of
"always" — the Lottie icons in `StarIcon` (`ct`) otherwise kept their canvas
loop running off-screen. That is the one string patch in
`index-BSCo9Cfk.js`; keep it when rebuilding the asset.

Native side (`CatWebFragment`):

- `setCacheMode(LOAD_DEFAULT)`, not `LOAD_NO_CACHE`: local assets come from
  the APK anyway, the URL carries a page version and the cache is dropped
  once per install, so the no-cache mode only cost remote images and the gift
  cards (`fetch(..., {cache:'force-cache'})`) their HTTP cache. The page
  version mixes the version code with the APK install time, because the
  version code alone repeats across local debug builds.
- No `setLayerType(LAYER_TYPE_HARDWARE)`: the WebView is already hardware
  accelerated and the explicit layer kept a screen-sized buffer resident.
- Renderer priority is `IMPORTANT` while the tab is live and `BOUND` in
  `onPause()`, so a parked tab does not compete with the chats UI for CPU or
  keep its renderer alive under memory pressure.
- **Assets come from RAM.** `PageAssets` reads `index.html`, `gift-card.js`,
  the built bundle and `star-data.js` out of the APK once per process and
  `shouldInterceptRequest` answers every `file:///android_asset/cat-react/`
  request from that byte array with `Cache-Control: immutable`. The callback
  runs on WebView's IO thread. They change only with an app build, which
  restarts the process, so no invalidation is needed.
- **Market pushes are buffered, not rendered while parked.** A `cat.marketUpdate`
  that arrives while the fragment is paused goes into a bounded list and is
  replayed in one JS evaluation on resume; a burst while visible is also
  coalesced into one evaluation, so React renders the batch once.

## Thread model

Where the work runs, so a new feature can be placed correctly:

- Page JS (React render, Lottie, DOM) runs in the **WebView renderer process**,
  never on the app's UI thread. It cannot block the chats UI; a frozen chat
  list would mean GPU/CPU saturation or memory pressure, not JS.
- Bridge calls (`CatNative.catCall`) run on the **JavaBridge thread**; `CatApi`
  does its network on `ConnectionsManager` threads and builds JSON in their
  callbacks; only the final `CatResult` is posted to the UI thread.
- `PageAssets` reads and all `shouldInterceptRequest` work run on the
  **WebView IO thread**.
- No `Worker` was added: the page has no compute job big enough to pay for
  message passing. The heavy items were blur, offscreen Lottie loops and
  per-row `Intl` construction, all removed above. If a future feature needs
  real compute (image processing, large sorting), put it in a `Worker` rather
  than in a render pass.

## Boot reads: snapshot + prefetch

The page's first screen asks for `homeConfig`, `wallet`, `appProfile` and
`leaderboard` at once. `CatApi` keeps the last answer to each (keyed by
account and arguments) and answers from it immediately; if the entry is older
than its TTL it also refreshes in the background for the next caller:

| Key | TTL |
|---|---|
| `homeConfig` | 5 min |
| `wallet` | 10 s |
| `appProfile:<userId>` | 60 s |
| `leaderboard:<kind>:<limit>` | 45 s |

`CatApi.prefetchBoot(whenReady)` fires those four reads when the tab first
becomes visible, on the network threads and in parallel with the WebView boot,
so a cold open usually finds them already cached. `whenReady` runs on the UI
thread after all four answered; `CatWebFragment` re-pushes `CatApplyState`
there, which carries the prefetched `walletBalance`/`walletHeld` so the first
paint shows the real balance instead of a placeholder. Any money/user action
(`transfer`, `sell`, `buy`, `bid`, `withdraw`, `acceptBid`, `cancelListing`,
`setGiftPrice`, `callService`, `createCheckout`, `attachUsername`,
`detachUsername`, `surrender`) invalidates the snapshots before and after it
runs, so a stale balance can never outlive the action that changed it.
`CatHomeConfig.store()` drops the `homeConfig` snapshot, so a document pushed
by `appConfigUpdated` is never overwritten by an older cached copy.
Snapshots are scoped by `UserConfig.selectedAccount`, so switching accounts
cannot serve one account's data to another.

The page's `homeConfig` failure toast was patched out of the bundle
(`b` in the home component): a failed or empty config now keeps the bundled
default silently instead of surfacing "چیدمان هنوز از سرور نیامده" on a cold
or flaky start.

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
