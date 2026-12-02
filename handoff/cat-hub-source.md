# Cat Hub — full source handoff

The "Cat" tab of a Telegram Android fork (12.10.1 base, package
`com.thecat.messenger`, branch `cat/rebrand`). Everything below is the complete,
current source of that one screen. Files are verbatim — no elisions.

## Task for whoever picks this up

Make this screen look right on a real phone. Current complaints, in the user's
own words:

1. **Vertical gaps between rows are too large.**
2. **Icons are too big on some cards and do not fit their slot.**
3. **The wheel banner is not fully inside its card** (the artwork is cropped).
4. General: **sizing must be principled**, not tuned by guesswork.

## Device facts (measured, not guessed)

- Test device: 1080x2340 px, density 450 → **1dp = 2.75px**.
- Measured from a live screenshot before the last fix: the score card and the
  wheel banner each occupied ~157dp, but the two grid rows measured **78dp and
  58dp** although their rows declared 170dp. The declared height was being lost
  and showed up as empty space *below* each card.

## The three traps already hit here (do not re-learn them)

1. **`UItem.asCustomShadow(view, heightDp)` does not measure the child.** It sets
   a FrameLayout.LayoutParams height of `heightDp`, but a child whose own
   `onMeasure` only handles `UNSPECIFIED` collapses to its content height. The
   RecyclerView measures children **`AT_MOST`**, not `UNSPECIFIED` — both cases
   must be handled, or the row's height becomes dead space.

2. **`UItem.asCustomShadow(int id, View)` sets `intValue = MATCH_PARENT`**, which
   collapses to 0 height inside a RecyclerView. Always use the
   `asCustomShadow(view, heightDp)` overload.

3. **A blurred shadow drawn on the view's own boundary is severed by the view's
   clip rect** and reads as a grey band on one side. Every card here therefore
   draws its body *inset* inside its bounds (`BODY_INSET_DP`) and puts the drop
   shadow in that freed margin. Keep that pattern.

Also: `AnimatedFloat` has `set(target)` / `set(target, force)` — there is no
`animateTo`. And a `ViewPropertyAnimator` started on a **detached** view never
runs, leaving alpha at 0; the entrance animations are therefore deferred to
`onAttachedToWindow`.

## Layout tree

```
CatHubFragment
└── FrameLayout content
    ├── CatNightSky            (drawn night-sky backdrop, twinkling stars)
    └── UniversalRecyclerView  (transparent, 5 custom-shadow rows)
        ├── rowScore     168dp → CatScoreCard   (hero: level, stars, progress bar)
        ├── rowWheel     190dp → CatWheelBanner (wheel-of-fortune artwork)
        ├── rowTop       146dp → [CatFeatureCard games | CatFeatureCard anon]
        ├── rowBottom    146dp → [CatFeatureCard city  | CatFeatureCard shop]
        └── rowSupport   104dp → CatFeatureCard support (full width)
```

Grid rows are `LinearLayout`s with two weight-1 children and an 8dp gutter;
each row is wrapped in a `FrameLayout` that supplies the 14dp side margins.

## Design system currently in use

- Per-feature accent, one each: games `#3D8BFF`, anon `#9B5CFF`, city `#00E5A0`,
  shop `#FFA426`, support `#3FC8FF`.
- One "hot" red `#FF2D55`, used in exactly three places: the dot on the
  anonymous-chat card, the end of the progress-bar gradient, and the bloom dot
  at the bar's leading edge.
- Tiles are an eight-sided **chamfer** (octagon), not a rounded rect:
  `buildChamfer(l, t, r, b, k)` with `k = 14dp`.
- Every tile is layered: drop shadow → body gradient → top highlight band →
  accent corner sheen → clipped inner bloom → neon rim → dim inner hairline →
  icon halo → optional hot dot.
- Night sky: vertical gradient `#131A4A → #0E1030 → #07040F`, a blue radial glow
  top-left, a violet one bottom-right, 70 stars on individual twinkle phases.
- All text on these cards is a fixed light palette (`#FBF8FF` /
  `white @ 0.66`), because the card bodies are dark in both themes.

## RTL

The app's Persian UI is RTL. The icon must sit on the side **opposite** the
text: icon `isRTL ? LEFT : RIGHT`, text and chevron
`isRTL ? RIGHT : LEFT`. Putting both on the same side made them overlap.

## Strings

```xml
<!-- values/strings.xml -->
<string name="CatHubYourScore">Your score</string>
<string name="CatHubLevel">Level %1$s</string>
<string name="CatHubToNextLevel" formatted="false">%1$s to level %2$s</string>
<string name="CatHubMaxLevel">Top level reached</string>
<string name="CatHubNoScore">No score yet</string>
<string name="CatHubGames">Games</string>
<string name="CatHubGamesSub">Play and win</string>
<string name="CatHubAnon">Anonymous chat</string>
<string name="CatHubAnonSub">Talk without a name</string>
<string name="CatHubCity">Virtual city</string>
<string name="CatHubCitySub">Build your world</string>
<string name="CatHubShop">Shop</string>
<string name="CatHubShopSub">Spend your score</string>
<string name="CatHubSupport">Support</string>
<string name="CatHubSupportSub">We are here to help</string>
<string name="CatHubWheelTitle">Wheel of Luck</string>
<string name="CatHubWheelSub">Spin and win a prize</string>
<string name="CatTab">Cat</string>

<!-- values-fa/strings.xml -->
<string name="CatHubYourScore">امتیاز شما</string>
<string name="CatHubLevel">سطح %1$s</string>
<string name="CatHubToNextLevel" formatted="false">%1$s تا سطح %2$s</string>
<string name="CatHubMaxLevel">بالاترین سطح</string>
<string name="CatHubNoScore">هنوز امتیازی نیست</string>
<string name="CatHubGames">بازی‌ها</string>
<string name="CatHubGamesSub">بازی کن و ببر</string>
<string name="CatHubAnon">پیام ناشناس</string>
<string name="CatHubAnonSub">بی‌نام حرف بزن</string>
<string name="CatHubCity">شهر مجازی</string>
<string name="CatHubCitySub">دنیای خودت را بساز</string>
<string name="CatHubShop">فروشگاه</string>
<string name="CatHubShopSub">امتیازت را خرج کن</string>
<string name="CatHubSupport">پشتیبانی</string>
<string name="CatHubSupportSub">اینجا هستیم که کمک کنیم</string>
<string name="CatHubWheelTitle">گردونه شانس</string>
<string name="CatHubWheelSub">بچرخون و جایزه بگیر</string>
<string name="CatTab">کت</string>
```

## Drawables (all `drawable-xxhdpi` PNG/WebP, AI-generated sprite art with alpha)

`cat_ic_gamepad`, `cat_ic_lock`, `cat_ic_map_pin`, `cat_ic_chest`,
`cat_ic_chat_bubble`, `cat_ic_cat_avatar`, `cat_ic_cat_cloak`,
`cat_ic_cat_logo`, `cat_ic_crown`, `cat_ic_coin`,
and `cat_wheel` (640x384, the wheel-of-fortune banner art, cropped so its baked
Persian lettering plate is out of frame — the title is real localised text).

---

## Source


### `TMessagesProj/src/main/java/org/telegram/ui/CatHubFragment.java`

```java
package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.glass.CatFeatureCard;
import org.telegram.ui.Components.glass.CatNightSky;
import org.telegram.ui.Components.glass.CatScoreCard;
import org.telegram.ui.Components.glass.CatWheelBanner;

import java.util.ArrayList;

import org.telegram.messenger.LocaleController;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;

/**
 * The Cat tab: the app's own hub, sitting between Contacts and Settings.
 * Native rather than a WebView so it inherits theming, RTL and the tab bar's
 * height accounting for free; anything that really needs web rendering can be
 * dropped in later as a single UItem.asCustom row.
 */
public class CatHubFragment extends BaseFragment
        implements MainTabsActivity.TabFragmentDelegate {

    private static final int ID_CARD_GAMES = 10;
    private static final int ID_CARD_ANON = 11;
    private static final int ID_CARD_CITY = 12;
    private static final int ID_CARD_SHOP = 13;
    private static final int ID_CARD_SUPPORT = 14;
    private static final int ID_CARD_WHEEL = 15;

    private static final int ID_SCORE = 20;

    // Each feature keeps one accent across the grid, so the tiles read as
    // different places rather than copies of one control.
    private static final int ACCENT_GAMES = 0xFF3D8BFF;
    private static final int ACCENT_ANON = 0xFF9B5CFF;
    private static final int ACCENT_CITY = 0xFF00E5A0;
    private static final int ACCENT_SHOP = 0xFFFFA426;
    private static final int ACCENT_SUPPORT = 0xFF3FC8FF;

    private static final int CARD_GAP_DP = 8;
    private static final int CARD_SIDE_DP = 14;

    // Row heights have to be declared because a custom row's default
    // MATCH_PARENT measures to nothing inside the list.
    private static final int SCORE_ROW_HEIGHT_DP = 168;
    private static final int WHEEL_ROW_HEIGHT_DP = 190;
    private static final int GRID_ROW_HEIGHT_DP = 146;
    private static final int SUPPORT_ROW_HEIGHT_DP = 104;

    private UniversalRecyclerView listView;
    private boolean hasMainTabs;
    private CatScoreCard scoreCard;
    private Context viewContext;
    private View rowScore, rowWheel, rowTop, rowBottom, rowSupport;
    private CatFeatureCard aGames, aAnon, aCity, aShop, aSupport;
    private CatWheelBanner aWheel;
    private boolean entranceDone;

    public CatHubFragment() {
        super();
    }

    public CatHubFragment(android.os.Bundle args) {
        super(args);
    }

    @Override
    public boolean onFragmentCreate() {
        if (arguments != null) {
            hasMainTabs = arguments.getBoolean("hasMainTabs", false);
        }
        return super.onFragmentCreate();
    }

    @Override
    public View createView(Context context) {
        viewContext = context;
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.CatTab));
        // The hub is its own game world, so its bar drops the theme background
        // and reads as part of the night sky.
        actionBar.setBackground(null);
        actionBar.setCastShadows(false);
        actionBar.setTitleColor(0xFFFFFFFF);
        actionBar.setItemsColor(0xFFFFFFFF, false);
        actionBar.setItemsColor(0xFFFFFFFF, true);
        actionBar.setItemsBackgroundColor(0x33FFFFFF, false);
        actionBar.setItemsBackgroundColor(0x33FFFFFF, true);
        if (!hasMainTabs) {
            actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        }
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        listView = new UniversalRecyclerView(this, this::fillItems, null, null);
        // Transparent so the night sky behind it shows through.
        listView.setBackground(null);
        listView.setSections();
        listView.setClipToPadding(false);

        FrameLayout content = new FrameLayout(context);
        content.addView(new CatNightSky(context), LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        content.addView(listView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            final Insets systemInsets = AndroidUtilities.getDefaultWindowInsets(insets, false);
            // The action bar overlays the content here, so it has to be added to the
            // top padding or the first rows sit underneath it.
            listView.setPadding(0,
                    systemInsets.top + actionBar.getMeasuredHeight() + dp(8),
                    0,
                    systemInsets.bottom + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS));
            return WindowInsetsCompat.CONSUMED;
        });
        content.post(() -> listView.setPadding(0,
                AndroidUtilities.statusBarHeight + actionBar.getMeasuredHeight() + dp(8),
                0,
                listView.getPaddingBottom()));

        return fragmentView = content;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        // fillItems runs from the list view's constructor, before fragmentView or
        // this.listView is assigned, so the context is captured here.
        final Context context = viewContext;

        buildRows(context);
        scoreCard.setRating(currentRating());

        // Custom rows must declare their height: the default MATCH_PARENT collapses
        // to nothing inside a RecyclerView, which is what left the cards 4px tall.
        items.add(UItem.asCustomShadow(rowScore, SCORE_ROW_HEIGHT_DP));
        items.add(UItem.asCustomShadow(rowWheel, WHEEL_ROW_HEIGHT_DP));
        items.add(UItem.asCustomShadow(rowTop, GRID_ROW_HEIGHT_DP));
        items.add(UItem.asCustomShadow(rowBottom, GRID_ROW_HEIGHT_DP));
        items.add(UItem.asCustomShadow(rowSupport, SUPPORT_ROW_HEIGHT_DP));

        AndroidUtilities.runOnUIThread(this::runEntrance, 60);
    }

    /** The account's own star rating, as the profile screen already reads it. */
    private TL_stars.Tl_starsRating currentRating() {
        final TLRPC.User user = getUserConfig().getCurrentUser();
        if (user == null) {
            return null;
        }
        final TLRPC.UserFull full = getMessagesController().getUserFull(user.id);
        return full != null ? full.stars_rating : null;
    }

    /** Rows are built once and re-attached on later fillItems calls. */
    private void buildRows(Context context) {
        if (rowScore != null) {
            return;
        }
        scoreCard = new CatScoreCard(context);
        rowScore = wrapMargins(scoreCard, CARD_SIDE_DP, CARD_SIDE_DP, 2, 0);
        aGames = card(context, ID_CARD_GAMES, R.drawable.cat_ic_gamepad, ACCENT_GAMES,
                R.string.CatHubGames, R.string.CatHubGamesSub);
        aAnon = card(context, ID_CARD_ANON, R.drawable.cat_ic_lock, ACCENT_ANON,
                R.string.CatHubAnon, R.string.CatHubAnonSub).hot();
        aCity = card(context, ID_CARD_CITY, R.drawable.cat_ic_map_pin, ACCENT_CITY,
                R.string.CatHubCity, R.string.CatHubCitySub);
        aShop = card(context, ID_CARD_SHOP, R.drawable.cat_ic_chest, ACCENT_SHOP,
                R.string.CatHubShop, R.string.CatHubShopSub);
        aSupport = card(context, ID_CARD_SUPPORT, R.drawable.cat_ic_chat_bubble, ACCENT_SUPPORT,
                R.string.CatHubSupport, R.string.CatHubSupportSub);

        aWheel = new CatWheelBanner(context);
        aWheel.setId(ID_CARD_WHEEL);
        aWheel.setOnClickListener(v -> onFeatureClick(ID_CARD_WHEEL));

        rowWheel = wrapMargins(aWheel, CARD_SIDE_DP, CARD_SIDE_DP, 10, 0);
        rowTop = grid(context, aGames, aAnon);
        rowBottom = grid(context, aCity, aShop);
        rowSupport = wrapMargins(aSupport, CARD_SIDE_DP, CARD_SIDE_DP, 4, 0);
    }

    private CatFeatureCard card(Context context, int id, int icon, int accent,
                                int titleRes, int subRes) {
        final CatFeatureCard card = new CatFeatureCard(context, icon, accent,
                getString(titleRes), getString(subRes));
        card.setId(id);
        card.setOnClickListener(v -> onFeatureClick(id));
        return card;
    }

    /** Staggered reveal, once per fragment life. */
    private void runEntrance() {
        if (entranceDone) {
            return;
        }
        entranceDone = true;
        scoreCard.animateEnter(0);
        aWheel.animateEnter(60);
        aGames.animateEnter(120);
        aAnon.animateEnter(170);
        aCity.animateEnter(220);
        aShop.animateEnter(270);
        aSupport.animateEnter(320);
    }

    /** Two cards side by side with a gutter, the pair sitting inside the list margin. */
    private View grid(Context context, View left, View right) {
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(left, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.setMarginStart(dp(CARD_GAP_DP));
        row.addView(right, rightLp);
        // Each grid row owns half of the vertical gap, so two rows meet with
        // CARD_GAP_DP between them and the section reads evenly spaced.
        return wrapMargins(row, CARD_SIDE_DP, CARD_SIDE_DP,
                CARD_GAP_DP / 2, CARD_GAP_DP / 2);
    }

    private View wrapMargins(View view, int start, int end, int top, int bottom) {
        // Rows are cached across fillItems calls, so a re-used view may still have
        // its previous holder as parent; detach it before re-wrapping.
        AndroidUtilities.removeFromParent(view);
        final FrameLayout holder = new FrameLayout(view.getContext());
        holder.addView(view, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP,
                start, top, end, bottom));
        return holder;
    }

    private void onFeatureClick(int id) {
        // Feature screens land here as they are built.
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        final ArrayList<ThemeDescription> themeDescriptions = super.getThemeDescriptions();
        themeDescriptions.add(new ThemeDescription(
                fragmentView, ThemeDescription.FLAG_BACKGROUND, null, null, null, null,
                Theme.key_windowBackgroundGray));
        themeDescriptions.add(new ThemeDescription(
                listView, ThemeDescription.FLAG_LISTGLOWCOLOR, null, null, null, null,
                Theme.key_actionBarDefault));
        return themeDescriptions;
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        return true;
    }
}
```

### `TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatScoreCard.java`

```java
package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The score card at the top of the Cat hub: level badge, star score and a bar
 * to the next level. Levels come from the server's Tl_starsRating, so the card
 * renders whatever the account already carries; with no rating it stays in an
 * explicitly empty state rather than inventing numbers.
 *
 * The body is inset inside the view's bounds so the margin can hold a real drop
 * shadow — a blurred shadow drawn on the boundary itself gets severed by the
 * view's clip rect and reads as a grey band on one side.
 */
public class CatScoreCard extends FrameLayout {

    /** The hub's single hot red, echoed here to close the progress bar. */
    private static final int C_HOT = 0xFFFF2D55;

    private static final float BODY_INSET_DP = 5f;
    private static final float SHADOW_DROP_DP = 5f;

    /** Content inset from the card's own edge, generous so nothing sits near the rim. */
    private static final int PAD_DP = 22;

    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path body = new Path();
    private final RectF rect = new RectF();

    private final TextView titleView;
    private final TextView scoreView;
    private final TextView levelView;
    private final TextView hintView;

    private final AnimatedFloat progress = new AnimatedFloat(this, 420,
            CubicBezierInterpolator.EASE_OUT_QUINT);

    private float targetProgress;
    private boolean entered;

    public CatScoreCard(Context context) {
        super(context);
        setWillNotDraw(false);

        // The hooded cat sits on the far side of the card, behind the numbers,
        // as the hero art of the hero tile.
        final ImageView catView = new ImageView(context);
        catView.setScaleType(ImageView.ScaleType.FIT_END);
        final Drawable cat = ContextCompat.getDrawable(context, R.drawable.cat_ic_cat_cloak);
        if (cat != null) {
            catView.setImageDrawable(cat);
        }
        addView(catView, LayoutHelper.createFrame(
                168, 168,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                0, 0, 0, (int) BODY_INSET_DP));

        titleView = makeText(context, 13, false, false);
        titleView.setText(LocaleController.getString(R.string.CatHubYourScore));
        titleView.setLetterSpacing(0.06f);

        // The number is the one thing on this card that has to be legible at a
        // glance, so it is much larger than everything else.
        scoreView = makeText(context, 38, true, true);
        scoreView.setText(LocaleController.getString(R.string.CatHubNoScore));
        scoreView.setIncludeFontPadding(false);
        scoreView.setShadowLayer(dpf2(10f), 0f, dpf2(2f), Theme.multAlpha(0xFF3D8BFF, 0.85f));

        levelView = makeText(context, 12.5f, true, true);
        levelView.setVisibility(GONE);

        hintView = makeText(context, 12, false, false);

        // Level badge: a gold crown before the level text, in a pill so the level
        // reads as a rank rather than a trailing caption.
        final ImageView crownView = new ImageView(context);
        crownView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final Drawable crown = ContextCompat.getDrawable(context, R.drawable.cat_ic_crown);
        if (crown != null) {
            crownView.setImageDrawable(crown);
        }

        final LinearLayout levelRow = new LinearLayout(context);
        levelRow.setOrientation(LinearLayout.HORIZONTAL);
        levelRow.setGravity(Gravity.CENTER_VERTICAL);
        levelRow.setBackground(new LevelPill());
        levelRow.setPadding(dp(8), dp(4), dp(10), dp(4));
        levelRow.addView(crownView, LayoutHelper.createLinear(13, 13));
        levelRow.addView(levelView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL, 4, 0, 0, 0));

        final LinearLayout scoreRow = new LinearLayout(context);
        scoreRow.setOrientation(LinearLayout.HORIZONTAL);
        scoreRow.setGravity(Gravity.CENTER_VERTICAL);
        scoreRow.addView(scoreView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        scoreRow.addView(levelRow, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL, 12, 0, 0, 0));

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(titleView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        column.addView(scoreRow, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        column.addView(hintView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));

        // The column leaves room at the bottom for the bar, which the card draws
        // itself; the padding keeps every line well clear of the rim.
        addView(column, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP,
                PAD_DP + (int) BODY_INSET_DP, PAD_DP + (int) BODY_INSET_DP,
                PAD_DP + (int) BODY_INSET_DP, 44));
    }

    // The card body is a dark gradient in both themes, so the text is a fixed
    // light palette rather than theme-coupled colours.
    private TextView makeText(Context context, float size, boolean bright, boolean bold) {
        final TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(bright ? 0xFFFBF8FF : Theme.multAlpha(0xFFFFFFFF, 0.66f));
        view.setTypeface(bold
                ? AndroidUtilities.getTypeface("fonts/rmedium.ttf")
                : Typeface.DEFAULT);
        return view;
    }

    /** The small gold-edged capsule behind the level text. */
    private static class LevelPill extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        @Override
        public void draw(@NonNull Canvas canvas) {
            final android.graphics.Rect b = getBounds();
            r.set(b.left, b.top, b.right, b.bottom);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    new int[]{0x38FFD166, 0x14FFD166},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(r, b.height() / 2f, b.height() / 2f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf2(1f));
            paint.setColor(0x8CFFD166);
            r.inset(dpf2(0.5f), dpf2(0.5f));
            canvas.drawRoundRect(r, b.height() / 2f, b.height() / 2f, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    private long pendingEnterDelay = -1;

    /**
     * First reveal: the card fades up and its bar fills from empty. Deferred
     * until attachment so it cannot be started on a detached view.
     */
    public void animateEnter(long delay) {
        if (entered) {
            return;
        }
        pendingEnterDelay = delay;
        if (isAttachedToWindow()) {
            startEnter();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (pendingEnterDelay >= 0 && !entered) {
            startEnter();
        }
    }

    private void startEnter() {
        if (entered) {
            return;
        }
        entered = true;
        final long delay = Math.max(0, pendingEnterDelay);
        pendingEnterDelay = -1;
        progress.set(0f, false);
        setAlpha(0f);
        setTranslationY(dp(10));
        animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(360)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    /** Null rating is the empty state the hub shows before a server reports one. */
    public void setRating(TL_stars.Tl_starsRating rating) {
        if (rating == null) {
            scoreView.setText(LocaleController.getString(R.string.CatHubNoScore));
            scoreView.setTextSize(24);
            levelView.setVisibility(GONE);
            hintView.setVisibility(GONE);
            targetProgress = 0;
            progress.set(0, false);
            invalidate();
            return;
        }

        scoreView.setTextSize(38);
        scoreView.setText(LocaleController.formatNumber(rating.stars, ','));
        levelView.setVisibility(VISIBLE);
        levelView.setText(LocaleController.formatString(
                R.string.CatHubLevel, String.valueOf(rating.level)));

        final long span = rating.next_level_stars - rating.current_level_stars;
        if (rating.next_level_stars > 0 && span > 0) {
            final long done = Math.max(0, rating.stars - rating.current_level_stars);
            final long left = Math.max(0, rating.next_level_stars - rating.stars);
            targetProgress = Math.min(1f, done / (float) span);
            hintView.setVisibility(VISIBLE);
            hintView.setText(LocaleController.formatString(
                    R.string.CatHubToNextLevel,
                    LocaleController.formatNumber(left, ','),
                    String.valueOf(rating.level + 1)));
        } else {
            targetProgress = 1f;
            hintView.setVisibility(VISIBLE);
            hintView.setText(LocaleController.getString(R.string.CatHubMaxLevel));
        }
        progress.set(targetProgress, entered);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // The RecyclerView measures its children AT_MOST; a view that only
        // honoured UNSPECIFIED collapsed to its content height and the row's
        // declared height was wasted as empty space below it.
        final int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.UNSPECIFIED) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(dp(172), MeasureSpec.EXACTLY);
        } else if (mode == MeasureSpec.AT_MOST) {
            final int cap = MeasureSpec.getSize(heightMeasureSpec);
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    Math.max(dp(172), cap), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private void buildBody(float l, float t, float r, float b) {
        final float radius = dpf2(22f);
        rect.set(l, t, r, b);
        body.reset();
        body.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final int accent = Theme.getColor(Theme.key_switchTrackBlue);
        final float inset = dpf2(BODY_INSET_DP);
        final float left = inset, top = inset;
        final float right = w - inset, bottom = h - dpf2(BODY_INSET_DP + SHADOW_DROP_DP);
        final float radius = dpf2(22f);

        // 0. Shadow under the whole card, plus an accent bloom so the hero tile
        //    glows into the sky rather than sitting on a grey smudge.
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0xB3000000);
        shadowPaint.setMaskFilter(new BlurMaskFilter(dpf2(11f), BlurMaskFilter.Blur.NORMAL));
        buildBody(left, top + dpf2(SHADOW_DROP_DP), right, bottom + dpf2(SHADOW_DROP_DP));
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setColor(Theme.multAlpha(accent, 0.40f));
        shadowPaint.setMaskFilter(new BlurMaskFilter(dpf2(20f), BlurMaskFilter.Blur.NORMAL));
        buildBody(left, top + dpf2(SHADOW_DROP_DP), right, bottom);
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setMaskFilter(null);

        buildBody(left, top, right, bottom);

        // 1. Body: a saturated violet-to-indigo wash, so the hero card heads the
        //    same lit stack as the tiles below it.
        backgroundPaint.setShader(new LinearGradient(
                left, top, right * 0.8f, bottom,
                new int[]{
                        ColorUtils.blendARGB(accent, 0xFF3B2A8C, 0.30f),
                        ColorUtils.blendARGB(accent, 0xFF1B1046, 0.58f),
                        ColorUtils.blendARGB(accent, 0xFF08040F, 0.86f)
                },
                new float[]{0f, 0.48f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, backgroundPaint);
        backgroundPaint.setShader(null);

        // 2. Lit upper face, the same trick the tiles use to read as raised.
        sheenPaint.setShader(new LinearGradient(
                0f, top, 0f, top + (bottom - top) * 0.62f,
                new int[]{0x36FFFFFF, 0x0CFFFFFF, 0x00000000},
                new float[]{0f, 0.32f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, sheenPaint);
        sheenPaint.setShader(null);

        // 3. Sheen from the top-left, matching the tab circle's lit side.
        sheenPaint.setShader(new RadialGradient(
                left + (right - left) * 0.16f, top - (bottom - top) * 0.15f, w * 0.95f,
                new int[]{
                        Theme.multAlpha(accent, 0.48f),
                        Theme.multAlpha(accent, 0.12f),
                        0x00000000
                },
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, sheenPaint);
        sheenPaint.setShader(null);

        // 4. Bright neon rim, then a dim hairline just inside it.
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(1.6f));
        rimPaint.setShader(new LinearGradient(
                left, top, right, bottom,
                new int[]{Theme.multAlpha(accent, 1f), Theme.multAlpha(accent, 0.45f)},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        rect.set(left + dpf2(0.8f), top + dpf2(0.8f), right - dpf2(0.8f), bottom - dpf2(0.8f));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
        rimPaint.setShader(null);
        rimPaint.setStrokeWidth(dpf2(0.9f));
        rimPaint.setColor(0x24FFFFFF);
        rect.set(left + dpf2(5f), top + dpf2(5f), right - dpf2(5f), bottom - dpf2(5f));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);

        // 5. Progress track and fill along the bottom.
        final float trackH = dpf2(9f);
        final float barLeft = left + dpf2(PAD_DP);
        final float barRight = right - dpf2(PAD_DP);
        final float barTop = bottom - dpf2(26f);
        final RectF track = new RectF(barLeft, barTop, barRight, barTop + trackH);
        trackPaint.setStyle(Paint.Style.FILL);
        trackPaint.setColor(0x2EFFFFFF);
        canvas.drawRoundRect(track, trackH / 2f, trackH / 2f, trackPaint);

        final float a = progress.set(targetProgress);
        if (a > 0) {
            final float end = barLeft + (barRight - barLeft) * a;
            final RectF barRect = new RectF(barLeft, barTop, end, barTop + trackH);

            // The bar ends in the hub's hot red, so progress reads as something
            // you want rather than a neutral meter.
            progressPaint.setStyle(Paint.Style.FILL);
            progressPaint.setMaskFilter(new BlurMaskFilter(dpf2(7f), BlurMaskFilter.Blur.NORMAL));
            progressPaint.setColor(Theme.multAlpha(0xFFB44BFF, 0.65f));
            canvas.drawRoundRect(barRect, trackH / 2f, trackH / 2f, progressPaint);
            progressPaint.setMaskFilter(null);

            progressPaint.setShader(new LinearGradient(
                    barLeft, 0f, Math.max(barLeft + 1f, end), 0f,
                    new int[]{accent, 0xFFB44BFF, C_HOT},
                    new float[]{0f, 0.62f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawRoundRect(barRect, trackH / 2f, trackH / 2f, progressPaint);
            progressPaint.setShader(null);

            // Bloom on the leading edge, as if the fill were still pushing.
            progressPaint.setColor(Theme.multAlpha(C_HOT, 0.60f));
            progressPaint.setMaskFilter(new BlurMaskFilter(dpf2(6f), BlurMaskFilter.Blur.NORMAL));
            canvas.drawCircle(end, barTop + trackH / 2f, trackH * 0.95f, progressPaint);
            progressPaint.setMaskFilter(null);
            progressPaint.setColor(0xFFFFFFFF);
            canvas.drawCircle(end, barTop + trackH / 2f, trackH * 0.28f, progressPaint);
        }
    }

}
```

### `TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatFeatureCard.java`

```java
package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

/**
 * One tile in the Cat hub grid. Drawn rather than composed from a background
 * drawable so it can carry the same top-left sheen and rim as the tab circle
 * and the score card, and recolour with the theme without extra assets.
 *
 * The tile is drawn as a body inset inside its own bounds, so the margin that
 * frees up can hold a real drop shadow: a blurred shadow drawn on the view
 * boundary would be cut off by the view's own clip rect.
 */
public class CatFeatureCard extends FrameLayout {

    private static final int ICON_SIZE_DP = 54;
    private static final int ICON_INSET_DP = 12;
    private static final int TEXT_INSET_DP = 14;
    private static final int CHEVRON_ROOM_DP = 16;

    /** Room reserved inside the bounds for the shadow to fall into. */
    private static final float BODY_INSET_DP = 5f;
    private static final float SHADOW_DROP_DP = 4f;

    /** The "hot" dot: the one lively red in the grid, used sparingly. */
    private static final int C_HOT = 0xFFFF2D55;

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chamfer = new Path();

    private final ImageView iconView;
    private final TextView titleView;
    private final TextView subView;
    private final TextView chevronView;

    private int accentColor;

    private final AnimatedFloat press = new AnimatedFloat(this, 140, CubicBezierInterpolator.EASE_OUT);

    private boolean entered;
    private boolean showHotDot;

    public CatFeatureCard(Context context, @DrawableRes int icon, int accentColor,
                          CharSequence title, CharSequence subtitle) {
        super(context);
        this.accentColor = accentColor;
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);

        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // The sprite art carries its own colour, so it is used as-is rather than
        // tinted; only the flat fallback icons get the accent filter.
        final Drawable iconDrawable = ContextCompat.getDrawable(context, icon);
        if (iconDrawable != null) {
            iconView.setImageDrawable(iconDrawable);
        }

        // The card body is a dark coloured gradient in both themes, so the text is
        // light and slightly lit by the accent rather than following the theme's
        // black-on-white pairing.
        titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(15);
        titleView.setTextColor(0xFFFBF8FF);
        titleView.setShadowLayer(dpf2(7f), 0f, dpf2(1f), Theme.multAlpha(accentColor, 0.70f));
        titleView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        titleView.setMaxLines(1);
        titleView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);

        subView = new TextView(context);
        subView.setText(subtitle);
        subView.setTextSize(12);
        subView.setTextColor(Theme.multAlpha(0xFFFFFFFF, 0.70f));
        subView.setMaxLines(1);
        subView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        subView.setEllipsize(android.text.TextUtils.TruncateAt.END);

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(titleView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        column.addView(subView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

        // The artwork sits on the side *opposite* the text: the label is right
        // aligned, so the icon goes left. Putting both on the same side, as the
        // earlier version did under RTL, made them overlap.
        final int body = (int) BODY_INSET_DP;
        addView(iconView, LayoutHelper.createFrame(ICON_SIZE_DP, ICON_SIZE_DP,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP,
                ICON_INSET_DP + body, ICON_INSET_DP + body, ICON_INSET_DP + body, 0));
        addView(column, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.BOTTOM,
                TEXT_INSET_DP + body, 0, TEXT_INSET_DP + CHEVRON_ROOM_DP + body, 16 + body));

        // The chevron the mockup puts beside each label, pointing the way forward.
        chevronView = new TextView(context);
        chevronView.setText("‹");
        chevronView.setTextSize(18);
        chevronView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        chevronView.setTextColor(0xE6FFFFFF);
        chevronView.setGravity(Gravity.CENTER);
        addView(chevronView, LayoutHelper.createFrame(CHEVRON_ROOM_DP, LayoutHelper.WRAP_CONTENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.BOTTOM,
                0, 0, 0, 18));
    }

    /** Marks the card with the hub's single hot-red dot. */
    public CatFeatureCard hot() {
        showHotDot = true;
        invalidate();
        return this;
    }

    /** Lifts the accent on a dark theme, where the raw hue reads too dim. */
    private int resolvedAccent() {
        return Theme.isCurrentThemeDark()
                ? Theme.adaptHSV(accentColor, -0.12f, 0.22f)
                : accentColor;
    }


    private long pendingEnterDelay = -1;

    /**
     * Runs the staggered entrance; idempotent so scroll-back does not replay it.
     * The animation is deferred until the view is attached, because starting it
     * on a detached view leaves it parked at alpha 0 once the list attaches it.
     */
    public void animateEnter(long delay) {
        if (entered) {
            return;
        }
        pendingEnterDelay = delay;
        if (isAttachedToWindow()) {
            startEnter();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (pendingEnterDelay >= 0 && !entered) {
            startEnter();
        }
    }

    private void startEnter() {
        if (entered) {
            return;
        }
        entered = true;
        final long delay = Math.max(0, pendingEnterDelay);
        pendingEnterDelay = -1;
        setAlpha(0f);
        setScaleX(0.94f);
        setScaleY(0.94f);
        setTranslationY(dp(8));
        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(380)
                .setInterpolator(new OvershootInterpolator(0.7f))
                .start();
    }

    private float pressTarget;

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        pressTarget = pressed ? 1f : 0f;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // The RecyclerView measures its children AT_MOST; a view that only
        // honoured UNSPECIFIED collapsed to its content height and the row's
        // declared height was wasted as empty space below it.
        final int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.UNSPECIFIED) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(dp(158), MeasureSpec.EXACTLY);
        } else if (mode == MeasureSpec.AT_MOST) {
            final int cap = MeasureSpec.getSize(heightMeasureSpec);
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    Math.max(dp(158), cap), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /** The mockup's cut() helper: an eight-sided chamfer on the given box. */
    private void buildChamfer(float l, float t, float r, float b, float k) {
        chamfer.reset();
        chamfer.moveTo(l + k, t);
        chamfer.lineTo(r - k, t);
        chamfer.lineTo(r, t + k);
        chamfer.lineTo(r, b - k);
        chamfer.lineTo(r - k, b);
        chamfer.lineTo(l + k, b);
        chamfer.lineTo(l, b - k);
        chamfer.lineTo(l, t + k);
        chamfer.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final float pressed = press.set(pressTarget);
        final int accent = resolvedAccent();
        final float radius = dpf2(18f);

        // The body sits inside the bounds; the freed margin holds the shadow.
        final float inset = dpf2(BODY_INSET_DP);
        final float left = inset, top = inset;
        final float right = w - inset, bottom = h - dpf2(BODY_INSET_DP + SHADOW_DROP_DP);
        final float k = dpf2(14f);

        // 0. Drop shadow, cast by the whole card onto the sky behind it.
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setShader(null);
        shadowPaint.setColor(0xB3000000);
        shadowPaint.setMaskFilter(new BlurMaskFilter(dpf2(9f), BlurMaskFilter.Blur.NORMAL));
        buildChamfer(left, top + dpf2(SHADOW_DROP_DP), right, bottom + dpf2(SHADOW_DROP_DP), k);
        canvas.drawPath(chamfer, shadowPaint);
        // A touch of the accent in the shadow, so the tile glows into its own
        // shadow instead of sitting on a grey smudge.
        shadowPaint.setColor(Theme.multAlpha(accent, 0.34f));
        shadowPaint.setMaskFilter(new BlurMaskFilter(dpf2(14f), BlurMaskFilter.Blur.NORMAL));
        buildChamfer(left, top + dpf2(SHADOW_DROP_DP), right, bottom + dpf2(SHADOW_DROP_DP), k);
        canvas.drawPath(chamfer, shadowPaint);
        shadowPaint.setMaskFilter(null);

        buildChamfer(left, top, right, bottom, k);

        // 1. Body: a saturated gradient, so each tile reads as its own coloured
        //    world instead of a dark panel with a coloured edge.
        final int hi = ColorUtils.blendARGB(accent, 0xFF231A55, 0.46f);
        final int lo = ColorUtils.blendARGB(accent, 0xFF08040F, 0.74f);
        bodyPaint.setShader(new LinearGradient(
                left, top, right * 0.7f, bottom,
                new int[]{hi, ColorUtils.blendARGB(accent, 0xFF150C34, 0.58f), lo},
                new float[]{0f, 0.50f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(chamfer, bodyPaint);
        bodyPaint.setShader(null);

        // 2. Top highlight band: the lit upper face that makes the tile look
        //    raised rather than painted flat on the background.
        glowPaint.setShader(new LinearGradient(
                0f, top, 0f, top + (bottom - top) * 0.55f,
                new int[]{0x30FFFFFF, 0x0AFFFFFF, 0x00000000},
                new float[]{0f, 0.35f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(chamfer, glowPaint);
        glowPaint.setShader(null);

        // 3. Corner sheen, in the accent.
        glowPaint.setShader(new RadialGradient(
                left + (right - left) * 0.16f, top - (bottom - top) * 0.20f, w * 1.1f,
                new int[]{
                        Theme.multAlpha(accent, lerp(0.58f, 0.72f, pressed)),
                        Theme.multAlpha(accent, 0.15f),
                        0x00000000
                },
                new float[]{0f, 0.40f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(chamfer, glowPaint);
        glowPaint.setShader(null);

        // 4. Inner edge glow. The bloom is drawn *inside* the silhouette and clipped
        //    to it: a blurred stroke on the boundary spills past the view's rectangle
        //    and the framework severs it with a straight edge, which reads as a
        //    shadow hanging off the wrong side of the card.
        canvas.save();
        canvas.clipPath(chamfer);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(13f));
        rimPaint.setColor(Theme.multAlpha(accent, lerp(0.36f, 0.50f, pressed)));
        rimPaint.setMaskFilter(new BlurMaskFilter(dpf2(9f), BlurMaskFilter.Blur.NORMAL));
        buildChamfer(left - dpf2(2f), top - dpf2(2f), right + dpf2(2f), bottom + dpf2(2f), k);
        canvas.drawPath(chamfer, rimPaint);
        rimPaint.setMaskFilter(null);
        canvas.restore();

        // 5. Hot neon rim, nearly solid at the lit corner.
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(2.2f));
        rimPaint.setShader(new LinearGradient(
                left, top, right, bottom,
                new int[]{
                        Theme.multAlpha(accent, 1f),
                        Theme.multAlpha(accent, lerp(0.75f, 0.92f, pressed)),
                        Theme.multAlpha(accent, lerp(0.42f, 0.64f, pressed))
                },
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        buildChamfer(left + dpf2(1.2f), top + dpf2(1.2f),
                right - dpf2(1.2f), bottom - dpf2(1.2f), k);
        canvas.drawPath(chamfer, rimPaint);
        rimPaint.setShader(null);

        // 6. The mockup's inner hairline: a second, dimmer outline just inside the
        //    rim, which is what gives the panel its double-walled game-UI depth.
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(0.9f));
        rimPaint.setColor(0x26FFFFFF);
        buildChamfer(left + dpf2(5f), top + dpf2(5f),
                right - dpf2(5f), bottom - dpf2(5f), k);
        canvas.drawPath(chamfer, rimPaint);

        // 7. A soft accent halo behind the artwork instead of a hard disc: the
        //    sprite icons already frame themselves, so a drawn circle would fight
        //    with them. This just seats them in the card's colour.
        final float iconBox = dpf2(ICON_SIZE_DP);
        final float iconInset = dpf2(ICON_INSET_DP + BODY_INSET_DP);
        final float cx = LocaleController.isRTL
                ? iconInset + iconBox / 2f
                : w - iconInset - iconBox / 2f;
        final float cy = iconInset + iconBox / 2f;
        final float haloR = iconBox * 0.82f;

        discPaint.setStyle(Paint.Style.FILL);
        discPaint.setShader(new RadialGradient(
                cx, cy, haloR,
                new int[]{
                        Theme.multAlpha(accent, lerp(0.30f, 0.46f, pressed)),
                        0x00000000
                },
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, haloR, discPaint);
        discPaint.setShader(null);

        // The single hot red accent: a small live dot on the leading corner. One
        // per card, deliberately the only warm-red mark in the whole hub.
        if (showHotDot) {
            final float dx = LocaleController.isRTL ? right - dpf2(13f) : left + dpf2(13f);
            final float dy = top + dpf2(13f);
            discPaint.setShader(new RadialGradient(
                    dx, dy, dpf2(10f),
                    new int[]{Theme.multAlpha(C_HOT, lerp(0.58f, 0.88f, pressed)), 0x00000000},
                    new float[]{0f, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(dx, dy, dpf2(10f), discPaint);
            discPaint.setShader(null);
            discPaint.setColor(C_HOT);
            canvas.drawCircle(dx, dy, dpf2(2.8f), discPaint);
            discPaint.setColor(0xFFFFFFFF);
            canvas.drawCircle(dx - dpf2(0.7f), dy - dpf2(0.8f), dpf2(1.0f), discPaint);
        }
    }
}
```

### `TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatWheelBanner.java`

```java
package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.OvershootInterpolator;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The hub's featured banner, carrying the wheel-of-fortune artwork as a single
 * full-bleed image over a lit magenta bed. Kept as one image rather than split
 * into layers because the art already draws its own plate and lettering; the
 * drawn bed only extends the art's own colours to the tile's edges so the
 * banner does not end in a hard rectangle.
 */
public class CatWheelBanner extends FrameLayout {

    private static final int C_PINK = 0xFFF02BD8;
    private static final int C_VIOLET = 0xFF6C1BD9;
    private static final int C_HOT = 0xFFFF2D55;

    private static final float BODY_INSET_DP = 5f;
    private static final float SHADOW_DROP_DP = 5f;

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path();
    private final RectF rect = new RectF();

    private final TextView titleView;
    private final TextView subView;

    private final AnimatedFloat press = new AnimatedFloat(this, 140, CubicBezierInterpolator.EASE_OUT);
    private float pressTarget;
    private boolean entered;
    private long pendingEnterDelay = -1;

    public CatWheelBanner(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);

        // The art is cropped to the cat and the wheel only: its own baked
        // lettering was removed so the title can be localised text.
        final ImageView art = new ImageView(context);
        // FIT_CENTER, not FIT_END: the crop is wider than tall, so anchoring it
        // to the corner let the wheel run off the banner's edge.
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final Drawable d = ContextCompat.getDrawable(context, R.drawable.cat_wheel);
        if (d != null) {
            art.setImageDrawable(d);
        }
        addView(art, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT,
                Gravity.CENTER,
                2 + (int) BODY_INSET_DP, 2 + (int) BODY_INSET_DP,
                2 + (int) BODY_INSET_DP, 2 + (int) (BODY_INSET_DP + SHADOW_DROP_DP)));

        // Real text over the art, so the banner works in every language rather
        // than carrying one baked into the pixels.
        titleView = new TextView(context);
        titleView.setText(LocaleController.getString(R.string.CatHubWheelTitle));
        titleView.setTextSize(25);
        titleView.setTextColor(0xFFFFF3A8);
        titleView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        titleView.setShadowLayer(dpf2(10f), 0f, dpf2(2f), 0xD9FF2D9E);
        titleView.setMaxLines(1);

        subView = new TextView(context);
        subView.setText(LocaleController.getString(R.string.CatHubWheelSub));
        subView.setTextSize(13);
        subView.setTextColor(0xE6FFFFFF);
        subView.setShadowLayer(dpf2(6f), 0f, dpf2(1f), 0xB3000000);
        subView.setMaxLines(1);

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(titleView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        column.addView(subView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));

        // Text sits over the open, darker part of the art, opposite the wheel.
        addView(column, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.BOTTOM,
                (int) (BODY_INSET_DP + 18f), 0,
                (int) (BODY_INSET_DP + 18f), (int) (BODY_INSET_DP + SHADOW_DROP_DP + 18f)));
    }

    public void animateEnter(long delay) {
        if (entered) {
            return;
        }
        pendingEnterDelay = delay;
        if (isAttachedToWindow()) {
            startEnter();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (pendingEnterDelay >= 0 && !entered) {
            startEnter();
        }
    }

    private void startEnter() {
        if (entered) {
            return;
        }
        entered = true;
        final long delay = Math.max(0, pendingEnterDelay);
        pendingEnterDelay = -1;
        setAlpha(0f);
        setScaleX(0.95f);
        setScaleY(0.95f);
        setTranslationY(dp(10));
        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(420)
                .setInterpolator(new OvershootInterpolator(0.6f))
                .start();
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        pressTarget = pressed ? 1f : 0f;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // The RecyclerView measures its children AT_MOST; a view that only
        // honoured UNSPECIFIED collapsed to its content height and the row's
        // declared height was wasted as empty space below it.
        final int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.UNSPECIFIED) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(dp(210), MeasureSpec.EXACTLY);
        } else if (mode == MeasureSpec.AT_MOST) {
            final int cap = MeasureSpec.getSize(heightMeasureSpec);
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    Math.max(dp(210), cap), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private void buildBody(float l, float t, float r, float b, float radius) {
        rect.set(l, t, r, b);
        body.reset();
        body.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final float pressed = press.set(pressTarget);
        final float inset = dpf2(BODY_INSET_DP);
        final float left = inset, top = inset;
        final float right = w - inset, bottom = h - dpf2(BODY_INSET_DP + SHADOW_DROP_DP);
        final float radius = dpf2(24f);

        // 0. Shadow and a magenta bloom under the banner.
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0xB8000000);
        shadowPaint.setMaskFilter(new BlurMaskFilter(dpf2(12f), BlurMaskFilter.Blur.NORMAL));
        buildBody(left, top + dpf2(SHADOW_DROP_DP), right, bottom + dpf2(SHADOW_DROP_DP), radius);
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setColor(Theme.multAlpha(C_PINK, lerp(0.30f, 0.48f, pressed)));
        shadowPaint.setMaskFilter(new BlurMaskFilter(dpf2(22f), BlurMaskFilter.Blur.NORMAL));
        buildBody(left, top + dpf2(SHADOW_DROP_DP), right, bottom, radius);
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setMaskFilter(null);

        buildBody(left, top, right, bottom, radius);

        // 1. Bed: magenta to violet, matching the art's own two dominant hues so
        //    the image never sits on an unrelated colour.
        bodyPaint.setShader(new LinearGradient(
                left, top, right * 0.7f, bottom,
                new int[]{0xFF8E1BC4, 0xFF4A1160, 0xFF1A0722},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, bodyPaint);
        bodyPaint.setShader(null);

        // 2. Lit upper face.
        glowPaint.setShader(new LinearGradient(
                0f, top, 0f, top + (bottom - top) * 0.55f,
                new int[]{0x30FFFFFF, 0x08FFFFFF, 0x00000000},
                new float[]{0f, 0.34f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, glowPaint);
        glowPaint.setShader(null);

        // 3. Two accent glows: warm magenta from the leading corner, cool violet
        //    from the far one, so the bed has depth behind the art.
        glowPaint.setShader(new RadialGradient(
                left + (right - left) * 0.18f, top - (bottom - top) * 0.25f, w * 0.9f,
                new int[]{Theme.multAlpha(C_PINK, lerp(0.42f, 0.60f, pressed)), 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, glowPaint);
        glowPaint.setShader(null);

        glowPaint.setShader(new RadialGradient(
                right + (left - right) * 0.10f, bottom, w * 0.75f,
                new int[]{Theme.multAlpha(C_VIOLET, 0.34f), 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(body, glowPaint);
        glowPaint.setShader(null);

        // 4. Neon rim plus the dim inner hairline the other tiles carry.
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(2.0f));
        rimPaint.setShader(new LinearGradient(
                left, top, right, bottom,
                new int[]{
                        Theme.multAlpha(C_PINK, lerp(0.95f, 1f, pressed)),
                        0x9AFF7BE8,
                        Theme.multAlpha(C_HOT, lerp(0.55f, 0.78f, pressed))
                },
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        rect.set(left + dpf2(1f), top + dpf2(1f), right - dpf2(1f), bottom - dpf2(1f));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
        rimPaint.setShader(null);
        rimPaint.setStrokeWidth(dpf2(0.9f));
        rimPaint.setColor(0x26FFFFFF);
        rect.set(left + dpf2(5f), top + dpf2(5f), right - dpf2(5f), bottom - dpf2(5f));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
    }
}
```

### `TMessagesProj/src/main/java/org/telegram/ui/Components/glass/CatNightSky.java`

```java
package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.Random;

/**
 * The Cat hub's backdrop: a deep night sky that fades from a lit indigo at the
 * top to near-black violet at the bottom, with a few coloured glows and slowly
 * twinkling stars. Drawn rather than a bitmap so it scales to any screen and
 * costs no APK size; the palette is fixed because the hub's whole point is that
 * it looks like a game world rather than a themed settings list.
 */
public class CatNightSky extends View {

    private static final int STAR_COUNT = 70;

    private final Paint skyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starR = new float[STAR_COUNT];
    private final float[] starPhase = new float[STAR_COUNT];
    private final int[] starColor = new int[STAR_COUNT];

    private static final int C_INDIGO = 0xFF131A4A;
    private static final int C_MID = 0xFF0E1030;
    private static final int C_DEEP = 0xFF07040F;

    private static final int GLOW_BLUE = 0xFF3A6BFF;
    private static final int GLOW_VIOLET = 0xFF8B4FE0;

    private long startTime;

    public CatNightSky(Context context) {
        super(context);
        setWillNotDraw(false);
        seedStars();
        startTime = System.currentTimeMillis();
    }

    private void seedStars() {
        final Random rnd = new Random(20241124L);
        for (int i = 0; i < STAR_COUNT; i++) {
            starX[i] = rnd.nextFloat();
            starY[i] = rnd.nextFloat() * 0.86f;
            starR[i] = 0.6f + rnd.nextFloat() * 1.5f;
            starPhase[i] = rnd.nextFloat() * 6.283f;
            // Mostly white-blue, with an occasional violet or gold star.
            final int pick = rnd.nextInt(10);
            starColor[i] = pick < 7 ? 0xFFFFFFFF
                    : pick < 9 ? 0xFFB9A8FF
                    : 0xFFFFD98A;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        // Sky: a three-stop vertical wash, light enough at the top that the
        // action bar's glow reads against it.
        skyPaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{C_INDIGO, C_MID, C_DEEP},
                new float[]{0f, 0.42f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, skyPaint);
        skyPaint.setShader(null);

        // Two wide coloured glows: one blue from the upper left, one violet from
        // the lower right, so the backdrop is not a flat gradient.
        glowPaint.setShader(new RadialGradient(
                w * 0.14f, h * 0.06f, w * 0.95f,
                new int[]{withAlpha(GLOW_BLUE, 0.30f), 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);
        glowPaint.setShader(null);

        glowPaint.setShader(new RadialGradient(
                w * 0.92f, h * 0.62f, w * 0.85f,
                new int[]{withAlpha(GLOW_VIOLET, 0.22f), 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);
        glowPaint.setShader(null);

        // Stars, each breathing on its own phase so the field never pulses in
        // unison.
        final float t = (System.currentTimeMillis() - startTime) / 1000f;
        starPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < STAR_COUNT; i++) {
            final float twinkle = 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.sin(
                    t * (0.7f + (i % 5) * 0.23f) + starPhase[i]));
            starPaint.setColor(withAlpha(starColor[i], 0.25f + 0.65f * twinkle));
            canvas.drawCircle(starX[i] * w, starY[i] * h, dpf2(starR[i]), starPaint);
        }

        invalidate();
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0x00FFFFFF) | (((int) (255 * Math.min(1f, alpha))) << 24);
    }
}
```
