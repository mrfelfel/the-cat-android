# The Cat — Hub Pages Spec

The authoritative brief for the Cat hub and every page behind it. Written from
the product owner's description, then implemented. Code follows this document;
when the two disagree, this document is the intent and the code is the bug.

Branch `cat/rebrand` · package `com.thecat.messenger` · Telegram Android 12.10.1
(`62b56a07c`).

---

## 0. User story

A Cat user opens the app. Between Contacts and Settings there is a **Cat** tab.

The hub has one job: **push the user toward Vibe Market** — The Cat's
collectible marketplace, built on a blockchain ledger. Everything else on the
hub (score, games, balance) is either an on-ramp to it or a reason to come back
to it.

Balance in the app is expressed in **Tomo** (تومو), the app's display name for
TON/Gram. Stars are the app's existing Telegram-style currency and stay
separate: Stars are spent inside the app, Tomo is what the market prices in.

---

## 1. The hub's content

Top to bottom:

1. **Score card** — the user's stars rating, level, progress to the next level.
2. **Mission card** — the one push toward Vibe Market. Not a tile among tiles:
   it is the widest, brightest element on the page and the only one that names
   the market.
3. **Wallet strip** — Stars and Tomo side by side, so the user always knows what
   they can spend.
4. **Feature grid** — two per row: Games, Anonymous chat, Virtual city, Shop.
5. **Support** — one full-width row at the bottom.

The wheel of fortune is off (`CatFeatures.WHEEL = false`): disabled features are
never created, so the user never sees a dead tile.

---

## 2. Header rules — the fix

Two different headers, and the difference is deliberate.

| Page | Header |
| --- | --- |
| Cat hub (the tab itself) | The hub's own: transparent, white title, part of the night sky |
| Every inner page | **The stock Telegram action bar** — theme background, theme title colour, theme back arrow, shadows on. "Like the group screen." |

Inner pages must not invent a header. They keep the Cat content (sky, cards)
below a normal Telegram bar, so the transition into a Cat page is still a
Telegram transition.

---

## 3. Top spacing — the fix

### The bug

`ActionBarLayout.LayoutContainer.onLayout()` places a fragment's content at
`topMargin + actionBarHeight`, and `ActionBar.onMeasure()` makes
`actionBarHeight` **already include the status bar** (`actionBarHeight +
(occupyStatusBar ? statusBarHeight : 0)`).

`CatPageFragment` then padded its list by `insets.top + actionBarHeight` — so
the status bar and the header were each counted twice, and every page opened
with a screenful of dead space that read as "centred".

### The rule

Never guess the offset. Ask the framework where it actually put us:

```java
final int actualTop   = content.getTop();                        // what the container gave us
final int desiredTop  = insetsTop + ActionBar.getCurrentActionBarHeight();
final int padTop      = Math.max(0, desiredTop - actualTop) + dp(extraTopDp());
```

- Stock layout (`occupyStatusBar == true`): `actualTop = statusBar + bar` →
  `padTop = extra`.
- Layers layout (`occupyStatusBar == false`): `actualTop = bar` →
  `padTop = statusBar + extra`.
- Tab host (`actualTop = 0`): `padTop = statusBar + bar + extra`.

One formula, every host, no double counting.

### Per-page difference

A page that begins with a tab strip wants to sit flush under the header
(`extraTopDp() = 0`). A page that begins with a hero card wants breathing room
(`extraTopDp() = 10`). The difference is declared by the page, never by a
global constant.

---

## 4. Data provider — one seam

Every page reads the same provider. Nothing in the UI knows whether the data is
mock or real.

```java
public interface CatRepo {
    interface Cb<T> { void done(T value, String error); }

    void hub(Cb<CatModels.Hub> cb);                    // score, stars, tomo, mission
    void games(Cb<List<CatModels.Game>> cb);
    void leaderboard(int period, Cb<CatModels.Leaderboard> cb);
    void invite(Cb<CatModels.Invite> cb);
    void applyInviteCode(String code, Cb<Long> cb);
    void claimMilestone(int id, Cb<Long> cb);
    void market(CatModels.MarketQuery q, Cb<List<CatModels.Listing>> cb);
    void myItems(Cb<List<CatModels.Listing>> cb);
    void buy(long listingId, Cb<CatModels.Listing> cb);
    void list(long itemId, long price, Cb<CatModels.Listing> cb);
    void unlist(long listingId, Cb<CatModels.Listing> cb);

    long FEE_PERCENT = 5;

    static CatRepo get() { return CatMock.INSTANCE; }   // the only line that changes later
}
```

Backend hookup is therefore: write one class implementing `CatRepo`, change
`get()`. No page changes.

`CatModels.Wallet`:

```java
public static final class Wallet {
    public final long stars;   // Telegram-style stars, spent in-app
    public final long tomo;    // TON/Gram, what the market prices in
}
```

---

## 5. Pages

### 5.1 Games (`CatGamesFragment`) — built

Standard header. Then a category strip (`FilterTabsView`, the chat list's own
control: All / Group / Solo / Maker), then one glass row per game: icon, title,
players, reward, Play. Tapping opens the game's bot or web URL.

### 5.2 Vibe Market (`CatMarketFragment`) — the mission target

Standard header. Order:

1. **Hero** — "Vibe Market", one line of copy, the user's Tomo balance.
2. **Search** — a real `EditText` row; filters the listing list as it types.
3. **Chips** — Username / Name / Number, then the sort (Newest / Cheapest /
   Dearest / Shortest).
4. **Listings** — one row per item: the `@name`, its rarity by length, the price
   in Tomo, and either "Buy" (for sale) or a countdown (auction).
5. **My items** — a segment toggle switches the list between the market and the
   user's own holdings, where each row can be listed or unlisted.

Buying below balance is refused by the provider, not the UI.

### 5.3 Leaderboard (`CatLeaderboardFragment`)

Standard header. Period segment (Week / Month / All), a podium of the top three,
then the ranked list. The user's own row is pinned at the bottom when they are
not in the visible page.

### 5.4 Invite (`CatInviteFragment`)

Standard header. The invite code as character tiles, a share action, a
per-friend + join-bonus summary, milestone rows that claim when reached, and a
field to enter someone else's code.

### 5.5 Anonymous chat (`CatAnonFragment`)

Standard header. Explains the anonymous bot, shows the user's remaining free
messages if any, and one action that opens the bot chat. A page, not a screen of
chat itself — chatting happens in Telegram.

### 5.6 Virtual city (`CatCityFragment`)

Standard header. The city as a set of districts, each with its own progress and
a state (locked / buildable / built). Tapping a district opens its detail sheet.

### 5.7 Support (`CatSupportFragment`)

Standard header. Three ways to reach a human: the support bot, the channel, an
email. Static; no provider call.

---

## 6. Files

| File | Role |
| --- | --- |
| `ui/CatHubFragment.java` | The tab. Own header, mission, wallet, grid. |
| `ui/CatPageFragment.java` | Shared shell for pushed pages: sky, stock header, offset math. |
| `ui/CatGamesFragment.java` | Games. |
| `ui/CatMarketFragment.java` | Vibe Market. |
| `ui/CatLeaderboardFragment.java` | Leaderboard. |
| `ui/CatInviteFragment.java` | Invite. |
| `ui/CatAnonFragment.java` | Anonymous chat entry. |
| `ui/CatCityFragment.java` | Virtual city. |
| `ui/CatSupportFragment.java` | Support. |
| `Components/glass/CatRepo.java` | The one seam. |
| `Components/glass/CatModels.java` | Data shapes. |
| `Components/glass/CatMock.java` | Development implementation. |
| `Components/glass/CatFeatures.java` | Compile-time kill switches. |

---

## 7. Acceptance

- Entering any inner page shows the stock Telegram header with a working back
  arrow, and no dead space between header and first row.
- Games, Market, Leaderboard, Invite open with different top spacing, each
  declared by the page.
- Nothing in the UI references `CatMock`.
- Disabling a feature in `CatFeatures` removes its tile **and** its route, with
  no placeholder left behind.
