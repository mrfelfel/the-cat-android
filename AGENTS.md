# AGENTS.md — The Cat Android

Project-state briefing for AI agents. `CLAUDE.md` has build mechanics and R8 rules; this file is the big picture — what's going on, what we've done, what our commits say, and what to build.

## What this is

The Cat: a censorship-resilient messenger. Telegram-Android **12.10.1** fork (upstream base `62b56a07c`), rebranded as The Cat, pinned to a **single self-hosted Cat server**. The mission is internet resilience: the client must stay reachable under DNS blocking, SNI filtering, and captive portals.

Maker: Felfel (Mohammad Javad Yahyahi). Ecosystem: Shalgham & Sefr ta Sad.

## Repos

- **Published repo** (`github.com/mrfelfel/the-cat-android`): THE public repo — a GitHub **fork of DrKLO/Telegram**, with The Cat's work as a clean patch series on top of upstream `12.10.1`. Everything is public here; the only things never committed are secrets (signing keystore and passwords, operator keys). Local remote name: **`fork`** (there is no `origin` — it was detached 2026-10-30).
- `github.com/mrfelfel/the-cat-android-archive`: the pre-fork export, renamed on 2026-10-30; its 3 old releases live there. Not updated anymore.
- `github.com/mrfelfel/thecat`: old private repo — left untouched on GitHub by user decision, but disconnected from this checkout. Do not push to it and do not delete it unless the user asks.
- `github.com/mrfelfel/the-cat-network-base` (public, open source): cloned at `network-base/`. Committing to it is fine — it can live here as a git submodule or as the primary source, either way its changes are ours to make. Public by design: everything in it is open, EXCEPT secrets (signing keys never).

## Publishing

**User directive, 2026-11-21: one repo, no worktrees, no series rebuild.** Push
straight to `fork` `main`. The only thing that must never be committed is the
private signing keystore and its passwords (already gitignored).

CI: a push to `main` only runs `version-bump.yml`. To actually produce APKs, run
`release.yml` (`gh workflow run release.yml`) or push a `v*` tag.

The series-rebuild procedure below is kept for reference only — do not follow it.

<details>
<summary>Historical: series rebuild (superseded)</summary>

Local branches here carry pre-rebrand history — **never push them to the fork**; it would poison the clean series. Publish = rebuild the series:

1. `git worktree add --detach /tmp/thecat-series 62b56a07c` (or reuse the existing one).
2. rsync the working tree into it (with `--delete`, excluding `.git`, `.claude/`, `.gradle/`, `local.properties`, `*.keystore`/`*.jks`, `network-base/`, `dist/`, `build/`, `.cxx/`, `.kotlin/`, the six third_party submodules, `tlottie`, `jlatexmath`, `TheCat-*.apk`).
3. `git add -A`, then split into the series' logical commits by path (build → fonts/Persian → rebrand → server/catnet → billing → docs → CI → catch-all); `git log` on the fork shows the existing shape.
4. `git fetch fork main`, commit on top of it, `git push fork HEAD:refs/heads/main`.
5. Signing material already lives in the fork's Actions secrets — never re-derive, never echo.

</details>

## Build priority (user directive, 2026-06-30)

1. **Direct (standalone) ARM is THE build.** `scripts/release-apk.sh --arm` → `dist/TheCat-<ver>-ARM-ZeroHub.apk`. The direct Android ARM release is what matters.
2. Bazaar (`scripts/release-apk-bazaar.sh`) only when a Bazaar build is explicitly needed.
3. Fat (all-ABIs) builds on request.
4. Dev (`scripts/release-apk.sh --dev`, ARM only) → `dist/TheCat-<ver>-DEV-Standalone-ARM-ZeroHub.apk`. ApplicationId `com.thecat.messenger.dev`, dev server, installs side by side with the store build. Never hand-run Gradle for it: the variant is `<abi>DevStandalone`, and `<abi>DevRelease` is an AGP implicit variant with no signingConfig and no standalone sourceSets — it builds an APK that installs nowhere.

## What's in the tree right now (working tree, uncommitted)

- **Toman-only money display** (`utils/TheCatMoney.java`): every fiat amount renders as whole tomans ("85,000 Toman" / "تومان") — user directive "فقط تومان", no dollars anywhere. Both formatters (`LocaleController.formatCurrencyString`, `BillingController.formatCurrency`) funnel through it; star counts (XTR) and TON stay in their own units. Rate: app-config `usd_toman_rate` (remote, default 85000 toman/USD) + rough USD cross-table for other currencies. Payment INPUT fields stay in the invoice's own currency (display converts, semantics don't).
- **Vazir everywhere**: AnimatedTextView values, all EditTexts, bulletins/toasts, popup items, spans and remaining `Typeface.SANS_SERIF`/`DEFAULT`/`setTypeface(null)` call sites now use Vazir; plain TextViews get it via theme `fontFamily` (API 26+).
- **catnet integration** (the-cat-network-base): resilient server-address discovery. `TMessagesProj/libs/catnet.aar` (gomobile, 4 ABIs) + `CatNetResolver.java` wrapper + seed-first wiring in `ApplicationLoader`/`TheCatServers`. Seed-first = hardcoded `DEFAULT_HOST:DEFAULT_PORT` stays the fallback; if discovery resolves, the endpoint swaps in at runtime; if discovery fails the app connects exactly as before — the change can only add resilience. Discovery layers: seed probe → static IPs (GitHub raw) → DoT/DoH → plain UDP DNS → DNS TXT → Apps Script relay; `servers.json` is AES-256-GCM encrypted + Ed25519 signed so no mirror or captive portal can poison addresses. **2026-12-08 — parallel bootstrap (needs a release build):** the document sources are now raced by `lib.Manager` and two operator mirrors were deployed (`http://62.220.127.235:30055`, `http://5.56.132.253:30055`); the AAR in `TMessagesProj/libs/` is already rebuilt (v1.1.0) and the Java startup path is panic-guarded. Read [`docs/CATNET-NETWORK-BOOTSTRAP.md`](docs/CATNET-NETWORK-BOOTSTRAP.md) before building — §10 is the handoff.
- **severity dimension** (`store`/`dev`) on the `TMessagesProj_AppStandalone` and `TMessagesProj_AppBazaar` flavor axes: `store` = production applicationId + `THE_CAT_DEV_SERVER=false`; `dev` = `com.thecat.messenger.dev`, dev server, no push (google-services tasks disabled for dev).
- Jalali (Shamsi) calendar for Persian UI — vendored jalaali port + FastDatePrinter hook; wire/storage stay Gregorian.
- Launcher/notification icon refresh, `TheCatChannel` channel-injection asset, `scripts/inject-channels.sh` for per-channel APKs.
- Release scripts: `prop()` falls back to `~/.gradle/gradle.properties` (signing creds live there, never in the repo).

## What we've done recently (2026-06)

- Everything project-side is published in the fork (docs included); the boundary is only secrets: signing keystore, passwords, operator keys. `google-services.json` stays (public by nature).
- One public repo only — no export/replication flow; changes land in the fork as patch commits.
- Implemented **catnet**: built the AAR (pinned x/mobile under disk pressure), wrote the seed-first wrapper, wired it into startup, verified on the built APK (`libgojni.so` + `org.telegram.thecat.catnet.mobile.**` + `go.Seq` survive R8).
- Rebranded client UI strings to The Cat; pinned chat-list header name; header star opens the status dialog directly.
- Removed the multi-server surface and scoped-cache layer (user decision: single Cat server, stock loaders). The 13.0.2 upstream merge was tried and **reverted** (2026-10-15) — stay on 12.10.1.
- Cafe Bazaar IAB (Poolakey) for premium/stars/gifts with offline queue + pending-purchases UI. Standalone flavor keeps the invoice/WebView payment path.
- **canalyze** (2026-11-12): install analytics + client diagnostics, wired into `TMessagesProj` so all five flavors get it. Crashes, ANRs, MTProto failures (with DC and network), slow requests and retry loops are folded client-side and shipped to `https://canalyze.cr0.ir`. Carries two app keys so a rotation never 401s the fleet. **Full details, R8 verification commands and the device checklist: [`docs/CANALYZE_INTEGRATION.md`](docs/CANALYZE_INTEGRATION.md).**

## Ported upstream changes

Selective cherry-picks from upstream 13.x (glass engine, download scheduler, handshake hardening, download speed estimator, captcha/deserialize fixes) plus the fork-local `CatTransport` extraction. Exact upstream versions and commits, touched files, verification status and the items deliberately left out are in [`docs/UPSTREAM_PORTS.md`](docs/UPSTREAM_PORTS.md). This is not an upstream merge — the base stays 12.10.1.

## Commit history

The published history is a rebuilt patch series: official Telegram `12.10.1` (`62b56a07c`) followed by The Cat's own commits (build setup, rebrand, fonts/Persian, single server + catnet, Bazaar billing, docs, CI). Nothing from before the rebrand exists in it.

## Hard rules (never break these)

- **App signing keystore** (`TMessagesProj/config/release.keystore`) and its passwords must NEVER enter a published repo. Credentials live only in `~/.gradle/gradle.properties` and the GitHub Actions secrets.
- **Zero traces of the pre-rebrand identity** in anything published.
- network-base: never commit `signing-*.key`; operator keys live in `~/.catnet-keys/` mode 0600.
- Do NOT remove the `~/.gradle` → `/Volumes/SADDISK/gradle-home` symlink (internal disk fills up).
- Library-side R8 keep rules in `TMessagesProj/proguard-rules.pro` must not be moved or deleted (the billing chain has been constant-folded to null when they were missing).
- Do not re-add per-server scoped filenames or multi-server UI — that layer was reverted on purpose.

## CI (GitHub Actions — in this repo)

`release.yml` (manual run or `v*` tag) builds the direct ARM APK (priority), direct all-ABIs APK, direct and Bazaar AABs; signs them with the release keystore; verifies catnet (`libgojni.so` + `catnet/mobile` dex classes) in each artifact; publishes a GitHub Release. `version-bump.yml` bumps `APP_VERSION_CODE` on every push to its `main` as a dedicated bot commit (`chore: bump versionCode to N [skip ci]`), since stores reject any submission whose versionCode is not new. Native builds need `submodules: recursive` (ffmpeg, dav1d, libvpx, libyuv, openh264, xiph, tlottie, jlatexmath).

Signing material lives in this repo's Actions secrets (created via `gh secret set`): `KEYSTORE_B64` (base64 of `release.keystore`), `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, `RELEASE_STORE_PASSWORD`. These are the ONLY confidential values in the whole project — never echo them, never put them in code. To ship a release: push to `main` or run the workflow / push a `v*` tag.

## Build mechanics

See `CLAUDE.md`. Key quirks: JDK 17–23 only (Android Studio JBR works; Homebrew JDK 27 breaks Gradle 8.11 `:buildSrc`), NDK 27.2.12479018, build-tools 36.0.0, `RELEASE_JAVA_HOME` honored by the release scripts. After heavy builds, stop the Gradle daemon (`./gradlew --stop`) and kill `KotlinCompileDaemon` — together they hold ~5 GB and fill swap on this 8 GB machine.
