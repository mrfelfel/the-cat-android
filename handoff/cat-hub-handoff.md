# The Cat — Hub Handoff

Everything about the Cat tab as it stands: what exists, why each piece looks the
way it does, the traps this fork sets for UI work, and what is not done.

Branch `cat/rebrand` · package `com.thecat.messenger` · base Telegram Android 12.10.1
(`62b56a07c`).

The earlier document `handoff/cat-hub-source.md` is a verbatim dump of the first
five files. This one is the map; read it first.

---

## 1. What the Cat tab is

A native screen (not a WebView) that sits between Contacts and Settings in the
app's bottom bar. It is `CatHubFragment`, a `BaseFragment` implementing
`MainTabsActivity.TabFragmentDelegate`.

It renders a `UniversalRecyclerView` whose rows are custom views. That choice is
deliberate: `UItem.asCustom` rows inherit theming, RTL plumbing and the tab bar's
height accounting, and anything that later genuinely needs web rendering can be
dropped in as one more row.

Screens built so far:

| Screen | Fragment | Reached from |
| --- | --- | --- |
| Hub | `CatHubFragment` | Cat tab |
| Wheel of fortune | `CatWheelFragment` | Tapping the hub's banner |

Five feature cards (Games, Anonymous messages, Virtual city, Shop, Support) are
drawn and clickable, and all five route to `CatHubFragment.onFeatureClick`,
which currently only handles the wheel. The other four are placeholders by
design — the screens behind them do not exist yet.

---

## 2. The files

All under `TMessagesProj/src/main/java/org/telegram/`.

### Screens

| File | Lines | Role |
| --- | --- | --- |
| `ui/CatHubFragment.java` | 346 | The tab. Owns row heights, the sky, the staggered entrance. |
| `ui/CatWheelFragment.java` | 210 | The wheel screen. Owns confetti and the spin button. |

### Components — `ui/Components/glass/`

| File | Lines | Role |
| --- | --- | --- |
| `CatDirection.java` | 28 | The RTL answer for this fork. Read it before any layout work. |
| `CatFx.java` | 49 | Shared clock, `lerp`, `clamp01`, `alpha`, `mix`, `chamfer`. |
| `CatFogSky.java` | 199 | The animated backdrop: gradient, five fog blobs, light pool, 40 stars. |
| `CatLightRays.java` | 69 | Light-ray fan baked once into a 256px bitmap, drawn rotated. |
| `CatGlassPainter.java` | 146 | The frosted sheen layer shared by the feature cards. |
| `CatFeatureCard.java` | 450 | One grid tile: chamfered body, icon halo, label, chevron. |
| `CatScoreCard.java` | 497 | The hero card: mascot, big score, level pill, progress bar. |
| `CatWheelBanner.java` | 321 | The banner that opens the wheel screen: full-width art, text band below. |
| `CatWheelView.java` | 493 | The disc: 8 sectors, 24 chasing bulbs, pointer, `spinTo(index)`. |
| `CatConfettiView.java` | 106 | 120-particle win burst; touch-transparent overlay. |
| `CatCodeTilesView.java` | 125 | Invite code as one glowing tile per character. **Not wired to any screen.** |
| `CatNightSky.java` | 125 | Superseded by `CatFogSky`. Safe to delete once nothing imports it. |

`GlassTabView.java` (747) and `GlassTabsView.java` (67) are the pre-existing
bottom-bar glass work, not part of this feature.

### Strings

Added to both `res/values/strings.xml` and `res/values-fa/strings.xml`:

`CatTab`, `CatHubYourScore`, `CatHubNoScore`, `CatHubLevel`, `CatHubToNextLevel`,
`CatHubMaxLevel`, `CatHubGames`(+`Sub`), `CatHubAnon`(+`Sub`), `CatHubCity`(+`Sub`),
`CatHubShop`(+`Sub`), `CatHubSupport`(+`Sub`), `CatHubWheelTitle`,
`CatHubWheelSub`, `CatHubWheelSpin`, `CatHubWheelWon`, `CatHubWheelEmpty`.

Persian values: گردونه شانس / بچرخون و جایزه بگیر / بچرخون / `%1$s` ستاره بردی /
این بار جایزه‌ای نبود.

### Artwork

`res/drawable-xxhdpi/cat_wheel.webp` — 640×384. Cropped from the uploaded
artwork with `-crop 1237x742+0+0 -trim +repage -resize 640x`, which cuts off the
plate of baked-in Persian lettering starting at y≈750. That is why the banner
draws its own text: the image no longer carries any.

Existing sprites the hub uses: `cat_ic_cat_cloak`, `cat_ic_crown`,
`cat_ic_gamepad`, `cat_ic_lock`, `cat_ic_map_pin`, `cat_ic_chest`,
`cat_ic_chat_bubble`.

---

## 3. Design system

### Colour

The world is a violet night sky with one hot red used sparingly.

| Token | Value | Use |
| --- | --- | --- |
| Sky top | `0xFF1A0E3D` | Card-top of the backdrop gradient |
| Sky mid | `0xFF120C2E` | — |
| Sky bottom | `0xFF0A0620` | — |
| Pink | `0xFFF02BD8` / `0xFFFF4FD8` | Rim light, rays, active bulbs |
| Violet | `0xFF6C1BD9` | Secondary glow |
| Hot red | `0xFFFF2D55` | The live dot, progress end. One per card, at most. |
| Gold | `0xFFE5A223` / `0xFFFFF3A8` | Level pill, banner title, prize sectors |
| Deep | `0xFF1A0722` | Disc rim, hub, button ink |

Each feature card owns an accent and keeps it everywhere — body gradient, rim,
sheen, icon halo:

Games `0xFF3D8BFF` · Anonymous `0xFF9B5CFF` · City `0xFF00E5A0` ·
Shop `0xFFFFA426` · Support `0xFF3FC8FF`.

Cards are **not** translucent glass. An earlier pass tried replacing the coloured
bodies with frosted glass and the grid lost all identity. The compromise that
shipped: keep the coloured body, then draw `CatGlassPainter.drawSheen()` on top
so the drifting sky reads through the tile.

### Type

Titles 15sp medium, subtitles 12sp regular, banner title 25sp medium, score 38sp
medium (24sp in the empty state), level 12.5sp medium. All from
`fonts/rmedium.ttf` where bold.

### Depth

Every card is drawn **inset inside its own bounds** — `BODY_INSET_DP = 5` — and
the freed margin holds a `BlurMaskFilter` drop shadow. This is not stylistic. A
blurred shadow drawn on the view boundary gets severed by the view's clip rect
and reads as a grey band down one edge. Same trick in `CatScoreCard`,
`CatFeatureCard` and `CatWheelBanner`.

---

## 4. The RTL problem, and the fix

**This fork forces `LocaleController.isRTL` to `false` for Persian** (around line
2829 of `LocaleController.java`), and every manifest declares
`android:supportsRtl="false"`. So for a Persian user the whole app reports LTR
while the text is genuinely right-to-left. Every `LocaleController.isRTL` call
site in the Cat screens therefore read `false` and laid Persian out left-aligned.

`CatDirection` works around it at the feature level rather than editing the fork's
locale controller:

```java
public static boolean isRtl() {
    final Locale locale = LocaleController.getInstance().getCurrentLocale();
    final String lang = locale == null ? null : locale.getLanguage();
    if (lang == null) return false;
    return lang.equals("fa") || lang.equals("ar") || lang.equals("he") || lang.equals("iw");
}
```

All 14 call sites across the four layout classes now use it.

### The second half of that bug

Fixing gravity alone was not enough. `View.setGravity` positions **the view**;
it does not align the text inside it. A `TextView` given `Gravity.RIGHT` and a
`WRAP_CONTENT` width looks identical to a left-aligned one. Both are needed:

```java
view.setGravity(align | Gravity.CENTER_VERTICAL);
view.setTextAlignment(align == Gravity.RIGHT
        ? View.TEXT_ALIGNMENT_VIEW_END : View.TEXT_ALIGNMENT_VIEW_START);
```

And the structural rule that matters more than either: **put related elements on
opposite sides.** Labels align right, icons go left. Two things that both anchor
right will eventually collide — that is exactly what put the banner title on top
of the cat, twice:

1. The banner's text column was anchored `BOTTOM` with the art full-bleed, so
   the subtitle landed on the cat's head.
2. Moving the column to `TOP` helped, but both art and text still occupied the
   same rectangle. A side-by-side split does not work either: the art is
   1.667:1 and already fills the banner's width at that ratio, so any horizontal
   share either crops the wheel or leaves a dead gap. The shipped fix stacks
   them — the art takes the full width at its own aspect (`inner / ART_RATIO`),
   and the text gets its own `TEXT_BAND_DP = 58` band below it, positioned in
   `onMeasure`. Nothing can overlap now, in any language, at any width. The
   banner row in `CatHubFragment` is that art height **plus** the band, which is
   why `WHEEL_HEIGHT_MAX_DP` is 300 rather than the art's own ~203dp.

The score card had the identical bug in a different form: mascot at
`MASCOT_SHARE = 0.86` of the height, text column `MATCH_PARENT` width. The big
score printed straight across the cat. Fixed by reserving the mascot's band —
`column.leftMargin` (or `rightMargin` in RTL) starts after `mascot + gutter`.

---

## 5. Sizing — the measurement contract

Row heights are **derived from the measured screen width**, never fixed in dp.
This is the single rule the whole layout obeys.

```java
scoreRowDp   = clamp(screen * 0.42f,              132, 178)
wheelRowDp   = clamp((screen - 2*14dp)/(640/384) + 58dp, 132, 300)  // art + text band
gridRowDp    = clamp(((screen - 2*14dp - 8dp)/2) * 0.86f, 96, 132)
supportRowDp = clamp(screen * 0.29f,                84, 116)
```

`resolveRowHeights` runs once per `fillItems`, and `clampHeight` takes pixels and
returns **dp** — the rows are fed to `UItem.asCustomShadow(view, heightDp)`, which
expects dp. Getting that conversion wrong makes every row 2.75× too tall on a
density-450 device.

Each card then derives its internals from **its own measured size**, in
`onMeasure`, not from the screen:

- icon box = `clamp(width * 0.30, 38dp, 54dp)`
- mascot = `clamp(height * 0.78, 108dp, 168dp)`
- card padding = `clamp(width * 0.055, 18dp, 24dp)`

### The three traps

1. **RecyclerView measures children `AT_MOST`, not `UNSPECIFIED`.** A card whose
   `onMeasure` only handles `UNSPECIFIED` collapses to its content height — 78dp
   in a 170dp row, which is the "cards are tiny" bug. Handle both modes, and
   honour the parent's number:

   ```java
   } else if (mode == MeasureSpec.AT_MOST) {
       heightMeasureSpec = MeasureSpec.makeMeasureSpec(
               MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY);
   }
   ```

2. **Never exceed the parent's `AT_MOST`.** The first fix for trap 1 did
   `Math.max(dp(158), cap)` — bigger than the 146dp row — and the card drew past
   its row. The row and the card must be derived from the same width-based source.

3. **`UItem.asCustomShadow(int id, View)` sets `MATCH_PARENT`** and collapses to
   zero. Use `asCustomShadow(view, heightDp)` with an explicit dp height.

### Tested widths

320 / 360 / 393 / 412 / 600 dp all resolve inside the clamp ranges. On the test
device (1080×2340, density 450 → 1dp = 2.75px) the grid row is 132dp and the
card padding 24dp.

---

## 6. The effects

### `CatFogSky` — the backdrop

Built once in `onSizeChanged`: one vertical `LinearGradient`, five fog blobs as
`RadialGradient`s, one light pool, 40 stars in fixed positions from a seeded
`Random(20251125L)` so they do not jump between builds.

Per frame the fog blobs move by rewriting each shader's **local matrix** — the
shaders themselves are built once, so a frame allocates nothing. Blob travel is
`FOG_DRIFT_X/Y` at 0.16/0.11 of the view, with speeds 0.26–0.55 rad/s.

Star twinkle: `0.45 + 0.55 * sin(clock * 1.6 + phase)`.

The loop is `postDelayed(tick, 33)` from `onDraw`, gated on `active` (driven by
the fragment's `onResume`/`onPause`), on `isAttachedToWindow`, and on
`PowerManager.isPowerSaveMode()`.

An earlier version used speeds of 0.04–0.09 rad/s and unit-scale drift — a period
of over a minute. Technically it animated; visually it was a still image, and that
was reported as "nothing moves". **Any drift slower than a few seconds per cycle
will read as frozen — tune for what the eye sees, not for what the math does.**

### `CatWheelView` — the disc

Eight sectors, values `{50, 100, 0, 200, PRIZE_BOX, 500, 150, 25}`, thirty-degree
wedges centred on 12 o'clock. One `wedgePath` rotated per slot rather than eight
paths. A fixed lighting pass (`discShade` then `discLight`) is drawn over the
rotating disc, which is what makes it read as a physical object rather than a
flat pie chart.

24 rim bulbs chase with `cos(2π(clock * 1.1 − i/24))`.

`spinTo(int index)` **only animates** — it takes 4.2 s, five turns, eases with
`CubicBezierInterpolator(0.12, 0.62, 0.08, 1.0)`, ticks the pointer and fires
`CLOCK_TICK` haptics as each boundary crosses. The winning index is expected from
the server. There is no spin endpoint yet, so `CatWheelFragment.spin()` picks one
locally with a comment marking the replacement point.

The idle frame loop was missing entirely on first delivery — the bulbs and rays
were frozen. It now has the same `postDelayed` loop as the sky, with its own
`setActive()`. `lastFrame` is reset in `onAttachedToWindow` so the first frame
after returning to the screen does not integrate a huge `dt`.

### `CatLightRays`

A `SweepGradient` of 24 alternating rays, faded toward the centre by a
`RadialGradient` in `DST_IN`, baked once into a 256px bitmap. Each frame is one
`drawBitmap` with a rotation. Rebuilt in `onSizeChanged`, recycled in
`onDetachedFromWindow`.

### `CatConfettiView`

120 particles, gravity `dp(900)`, 2.4 s life, 0.8 s fade at the end. Reads as a
transparent overlay; `sink()` hands the wheel a `Sink` so it can report a win
without knowing this class exists.

### `CatGlassPainter`

`resize(w, h, accent)` builds the chamfer path and three shaders. `drawSheen()`
is the additive frosted pass used by `CatFeatureCard`; `draw()` is the full glass
body, kept for a surface that wants the whole treatment.

### `CatCodeTilesView`

One glowing tile per character, staggered 0.28 s apart, first three characters
gold. Forced `LAYOUT_DIRECTION_LTR` because invite codes are Latin and must read
left-to-right even in the Persian UI. **Not wired to any screen** — there is no
invite-code surface yet.

---

## 7. Performance rules

Every `onDraw` in these classes allocates nothing. Verified by grep:
no `new Paint|Path|RectF|Matrix|*Shader|BlurMaskFilter` inside any `onDraw`.

The patterns that make that possible:

- Shaders are built in `onSizeChanged` / `resize()` and moved with
  `setLocalMatrix`, never rebuilt per frame.
- `new Path()` in `drawStar` / `drawPointer` was hoisted to fields
  `starPath` / `pointerPath`.
- `CatLightRays` bakes its gradient fan into a bitmap once.
- `postInvalidateOnAnimation()` for the confetti so it rides the vsync.

One known violation remains, in `CatScoreCard.onDraw`: it builds several
`LinearGradient`/`RadialGradient` per frame, plus `new BlurMaskFilter` calls, and
two `new RectF` for the progress bar. This predates the effects pass and is
tolerable because the card only redraws while its progress animates, but it is
the first thing to fix if jank appears on a low-end device.

---

## 8. Build and install

```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-19.jdk/Contents/Home
./gradlew :TMessagesProj_AppStandalone:assembleAarmStoreDebug
adb install -r TMessagesProj_AppStandalone/build/outputs/apk/aarmStore/debug/app.apk
```

- **`JAVA_HOME` must be JDK 19.** Homebrew `java` is JDK 27, which Gradle 8.11.1's
  bundled Kotlin cannot parse; the failure is the useless
  `A problem occurred configuring project ':buildSrc'. > 27`.
- **`aarmStoreDebug` is the variant that installs as `com.thecat.messenger`.**
  `aarmDevStandalone` is a *different* package, `com.thecat.messenger.dev`, and
  installing it leaves the app the user actually opens untouched. This cost two
  wrong installs. `aarmDevRelease` has no `signingConfig` at all.
- Debug builds and installing on the phone are the accepted UI loop for this
  work. **Release builds stay in CI** — never build a release APK locally.
- `~/.gradle` is a symlink to `/Volumes/SADDISK/gradle-home`. Never remove it or
  recreate it as a real directory.

---

## 9. What is not done

1. **No spin endpoint.** `CatWheelFragment.spin()` picks a random index locally.
   `CatWheelView.spinTo(int)` is ready to take the server's answer.
2. **Four of the five feature cards go nowhere.** Only the wheel is routed.
3. **`CatCodeTilesView` is unused.**
4. **`CatNightSky.java` is superseded** by `CatFogSky` and can be deleted once
   nothing imports it.
5. **`CatScoreCard.onDraw` allocates** (section 7).
6. **`CatScoreCard` reads `Tl_starsRating`** from the account's `UserFull`. With
   no rating it renders an explicit empty state rather than inventing numbers —
   that is intentional, not a bug.
7. ~~Animation is tuned, not judged.~~ Fixed in the build installed on 2026-11-25:
   the wheel got its missing frame loop, the fog speeds went up 5×, and the banner
   and score card stopped printing text over the artwork. The user confirmed it
   reads well on the device.

---

## 10. Working agreement

- Persian conversation. The user reads the screen far better than these tools do —
  image reads inside this session return empty, so the user's own screenshots are
  the reliable visual feedback, not captures taken here.
- Do not run verification scripts unprompted. The user explains what is wrong;
  act on that.
- No artificial timers for builds. Run them as background tasks that report on
  completion, or loop on `BUILD (SUCCESSFUL|FAILED)`.
- Screenshots taken from this session are unreliable for judgment. State that
  plainly instead of claiming success from them.

---

## 11. Where this stands

State as of **2026-11-25**, branch `cat/rebrand`.

**Working, seen on a real phone:** the Cat tab renders; the night sky drifts and
twinkles; the cards carry the frosted sheen; the staggered entrance plays; the
wheel banner opens `CatWheelFragment`, where the disc spins with chasing bulbs,
haptics and confetti.

**Files changed/added in this feature:**

```
new  TMessagesProj/src/main/java/org/telegram/ui/CatHubFragment.java
new  TMessagesProj/src/main/java/org/telegram/ui/CatWheelFragment.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatDirection.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatFx.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatFogSky.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatLightRays.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatGlassPainter.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatFeatureCard.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatScoreCard.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatWheelBanner.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatWheelView.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatConfettiView.java
new  TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatCodeTilesView.java
new  TMessagesProj/src/main/res/drawable-xxhdpi/cat_wheel.webp
mod  TMessagesProj/src/main/res/values/strings.xml
mod  TMessagesProj/src/main/res/values-fa/strings.xml
mod  TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java   // POSITION_CAT → CatHubFragment
```

The tab itself is registered by `MainTabsActivity.createBaseFragmentAt`, which
returns `new CatHubFragment(args)` with `hasMainTabs = true` for `POSITION_CAT`.
That flag is what suppresses the hub's back button — without it the first tab
would show a back arrow into nothing.

Nothing is committed. `CatHubFragment` and `CatWheelFragment` are untracked; the
two `strings.xml` files and `MainTabsActivity` carry uncommitted edits.

**Before any of this ships, the two R8-sensitive areas must still be verified on
a release APK** (see `CLAUDE.md`): the Bazaar billing bridge and the canalyze SDK
keep rules in the library's `proguard-rules.pro`. The Cat feature does not touch
either, but a release cut does.

### The three bugs that made this look broken, in one line each

1. `CatWheelView` had no frame loop — bulbs and rays frozen. Fixed with the same
   `postDelayed` pattern the sky uses.
2. Fog drift was 0.04–0.09 rad/s, a 70–150 s period — invisible. Raised 5×.
3. Banner art full-bleed under a text column, and the score card's mascot at 86%
   of the height under a full-width column. Both printed text over the cat. Fixed
   by giving the artwork its own measured band in each. Vertical for the banner
   (the art is 1.667:1 and already fills the width), horizontal for the score card.
