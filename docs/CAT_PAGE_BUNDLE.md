# Updating the Cat tab's page without a new APK

The Cat tab draws a React page shipped inside the APK
(`TMessagesProj/src/main/assets/cat-react`). `CatWebFragment` serves it from RAM
over a virtual `https://cat.local` origin, so the page is fast and offline — but
it also means every copy edit, every menu entry and every new screen used to
require a new build and a new install.

`CatPageBundle` removes that: the server publishes the same tree as a zip, the
app polls a manifest, downloads only when the archive changed, verifies it, and
serves it over the APK's own assets. The next open draws the new page.

---

## 1. The server's three routes

| route | answer |
|---|---|
| `GET /catpage/api/bundle` | manifest: `source`, `digest`, `size`, `url`, `built_at` |
| `GET /catpage/bundle.zip` | the archive, plus `X-Bundle-Digest` |
| `GET /catpage/…` | the page, so it can be opened in a browser too |

Server side: `internal/web/catpage` in the cat-server repository, documented in
`docs/cat-page-bundle.md` there. The upload directory is
`TELESRV_PUBLIC_CAT_PAGE_BUNDLE_DIR`; an empty setting means nothing is
published and every client keeps the page it shipped with.

## 2. What happens in the app, in order

1. **Boot / tab open** — `CatPageBundle.loadInstalled` reads
   `files/cat_page_bundle/cat-page.zip` if it exists and unpacks it into RAM.
   `PageAssets.get` answers from that map first and falls through to the APK's
   own assets, so an installed bundle is a shadow, not a replacement. A download
   therefore survives a restart, and a deploy cannot undo the last upload.
2. **After the first load** — `CatPageBundle.refresh` polls the manifest. If its
   `digest` equals the one stored, nothing happens: an unchanged page costs one
   small JSON per open, not a 740 KB transfer.
3. **When it differs** — the archive is fetched, `sha256` is compared against
   the manifest's digest, and only a match is unpacked and installed. A
   truncated or wrong body is logged and ignored; the page keeps working.
4. **After an install** — the WebView reloads once into the new page, so a menu
   change is visible in the same open rather than the next one.

## 3. Why this cannot brick the tab

Three properties, each deliberate:

- **The shell is required.** `unpack` returns null unless `index.html` is
  present — the same rule the server applies to an upload — and a refused
  archive never replaces what is serving.
- **The APK bundle is always recoverable.** The installed archive lives beside
  the app's data and is deleted by `CatPageBundle.clear(context)`, reachable
  from the page as `CatNative.resetPageBundle()`. Removing it returns the tab to
  the build it shipped with.
- **A failed download is silent.** No network, a 503 (nothing published) or a
  digest mismatch all leave the current page alone. The update path is never a
  reason for the tab to show nothing.

## 4. What the page reports about itself

`CatNative.pageBundle()` answers the digest, source and upload time of the
running bundle, or nothing when it is the APK's. It is there so an about screen
(or a probe) can tell "the upload landed" from "the upload silently did not".

## 5. A latent bug this exposed

`PageAssets.prime` pre-read the page's scripts by **hard-coded** filename
(`assets/index-BSCo9Cfk.js`). Vite renames that file on every build, so the copy
in Java was already stale: the shell referenced a script the list did not name,
and that script was read off disk on the load path instead of from RAM. `prime`
now reads the hashed name out of `index.html`, which is the only place it is
authoritative.

The stale script was also removed from the assets: the page never referenced it.

## 6. The menu specifically

The home menu is already server-driven. `screens.tsx` draws `NAV_TILES` only
when the home config carries no `sections` entry of type `tiles`, and the server
sends `config.sections` on `help.getAppConfig`. So adding or removing a menu
entry is a **config edit**, not a new bundle:

```jsonc
{ "sections": [ { "t": "tiles", "on": true, "items": [
  { "route": "market", "label": "بازار", "icon": "shop" },
  { "route": "games",  "label": "بازی‌ها", "icon": "game", "on": false }
] } ] }
```

The bundle path is for code — a new screen, a layout change. The menu is the
cheap one, and it needs no build at all.

## 7. The scroll floor

The page's last row used to end flush against the bottom edge, where the app's
floating bar then covered it and it read as "missing". `styles.css` now reserves
the bar's strip plus a real gutter:

```css
body { --fgut: 96px; padding: 0 16px calc(var(--fgut) + var(--sab)); }
```

`--fgut` is a plain length rather than a `max()`, so a device that reports no
safe-area inset still gets the full gutter.
