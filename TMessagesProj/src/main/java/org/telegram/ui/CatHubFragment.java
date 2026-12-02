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
import org.telegram.ui.Components.glass.CatIcons;
import org.telegram.ui.Components.glass.CatColors;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatDirection;
import org.telegram.ui.Components.glass.CatFeatureCard;
import org.telegram.ui.Components.glass.CatFeatures;
import org.telegram.ui.Components.glass.CatMissionCard;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatWalletStrip;
import org.telegram.ui.Components.glass.CatScoreCard;
import org.telegram.ui.Components.glass.CatTopScrim;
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
    private static final int ID_CARD_MARKET = 16;

    private static final int ID_SCORE = 20;

    // Each feature keeps one accent across the grid, so the tiles read as
    // different places rather than copies of one control.
    private static final int ACCENT_GAMES = 0xFF3D8BFF;
    private static final int ACCENT_ANON = 0xFF9B5CFF;
    private static final int ACCENT_CITY = 0xFF00E5A0;
    private static final int ACCENT_SHOP = 0xFFFFA426;
    private static final int ACCENT_SUPPORT = 0xFF3FC8FF;

    private static final int CARD_GAP_DP = CatDims.GAP;
    private static final int CARD_SIDE_DP = CatDims.PAGE;

    // Row heights are derived from the screen width so the same layout works on
    // a 360dp phone and a 480dp one; a fixed dp height that fits one is either
    // cramped or cavernous on the other. The clamps keep extreme screens sane.
    private static final float SCORE_HEIGHT_RATIO = 0.42f;
    private static final int SCORE_HEIGHT_MIN_DP = 132;
    private static final int SCORE_HEIGHT_MAX_DP = 178;

    /**
     * The banner's artwork is 640x384 and keeps that ratio at full width, and the
     * text gets its own band below the art — so the row is the art's height plus
     * that band. Sizing the row to the art alone left the text nowhere to go.
     */
    private static final float WHEEL_ART_RATIO = 640f / 384f;
    private static final int WHEEL_HEIGHT_MIN_DP = 132;
    private static final int WHEEL_HEIGHT_MAX_DP = 300;

    /** One grid cell is half the row minus margins and the gutter. */
    private static final float CELL_HEIGHT_RATIO = 0.86f;
    private static final int CELL_HEIGHT_MIN_DP = 96;
    private static final int CELL_HEIGHT_MAX_DP = 132;

    private static final float SUPPORT_HEIGHT_RATIO = 0.29f;
    private static final int SUPPORT_HEIGHT_MIN_DP = 84;
    private static final int SUPPORT_HEIGHT_MAX_DP = 116;

    private UniversalRecyclerView listView;
    private boolean hasMainTabs;
    private CatScoreCard scoreCard;
    private Context viewContext;
    private View rowScore, rowWheel, rowSupport, rowMission, rowWallet;
    private CatMissionCard aMission;
    private CatWalletStrip aWallet;
    private final ArrayList<View> gridRows = new ArrayList<>();
    private final ArrayList<CatFeatureCard> gridCards = new ArrayList<>();
    private CatFeatureCard aSupport;
    private CatWheelBanner aWheel;
    private boolean entranceDone;

    private int scoreRowDp, wheelRowDp, gridRowDp, supportRowDp, missionRowDp, walletRowDp;

    /** All row heights for this screen, computed once from its width. */
    private void resolveRowHeights(Context context) {
        final int screen = context.getResources().getDisplayMetrics().widthPixels;
        scoreRowDp = clampHeight(screen * SCORE_HEIGHT_RATIO,
                SCORE_HEIGHT_MIN_DP, SCORE_HEIGHT_MAX_DP);
        wheelRowDp = clampHeight(
                (screen - dp(CARD_SIDE_DP) * 2) / WHEEL_ART_RATIO + dp(CatWheelBanner.TEXT_BAND_DP),
                WHEEL_HEIGHT_MIN_DP, WHEEL_HEIGHT_MAX_DP);
        // One tile height for the whole app, owned by CatDims: the market's
        // tiles read the same number, so a hub tile and a market tile are the
        // same object at the same size.
        gridRowDp = CatDims.TILE_H;
        supportRowDp = CatDims.TILE_WIDE_H;

        // The mission card has to be the tallest thing on the page after the
        // score card, so it is sized from the screen rather than from its text.
        // The floor is what its three stacked bands need: 18 + title + subtitle
        // + button + 18.
        missionRowDp = clampHeight(screen * 0.38f, 148, 184);
        walletRowDp = clampHeight(screen * 0.19f, 66, 84);
    }

    /** Takes a pixel estimate and returns dp, clamped to the given dp bounds. */
    private static int clampHeight(float px, int minDp, int maxDp) {
        final float clamped = Math.max(dp(minDp), Math.min(dp(maxDp), px));
        return Math.round(clamped / dp(1));
    }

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
        actionBar.setTitle(CatText.get(R.string.CatTab));
        // The hub wears the same bar as every other screen: the theme
        // background, the theme's ink, and shadows once content scrolls under.
        actionBar.setBackgroundColor(CatColors.panel());
        actionBar.setCastShadows(true);
        actionBar.setTitleColor(CatColors.ink());
        actionBar.setItemsColor(CatColors.ink(), false);
        actionBar.setItemsColor(CatColors.ink(), true);
        actionBar.setItemsBackgroundColor(CatColors.well(), false);
        actionBar.setItemsBackgroundColor(CatColors.well(), true);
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
        listView.setSections();
        listView.setClipToPadding(false);

        FrameLayout content = new FrameLayout(context);
        content.setBackgroundColor(CatColors.page());
        content.addView(listView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        // Scrim sits above the list (fades content under the status bar) but
        // below the action bar icons so those stay bright.
        final CatTopScrim scrim = new CatTopScrim(context);
        content.addView(scrim, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, 0, Gravity.TOP));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            final Insets systemInsets = AndroidUtilities.getDefaultWindowInsets(insets, false);
            applyInsets(content, listView, scrim, systemInsets.top, systemInsets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        // The bar has no height before measure; retry once it does.
        content.post(() -> applyInsets(content, listView, scrim,
                AndroidUtilities.statusBarHeight, insetBottom));
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orOld, ob) -> {
            if (t != ot) {
                applyInsets(content, listView, scrim, insetTop, insetBottom);
            }
        });

        loadHub();
        return fragmentView = content;
    }

    /** One call feeds the score, the wallet and the mission card. */
    private void loadHub() {
        CatRepo.get().hub((hub, error) -> {
            if (hub == null || fragmentView == null) {
                return;
            }
            if (aWallet != null) {
                aWallet.set(hub.wallet.stars, hub.wallet.tomo);
            }
            if (aMission != null && hub.mission != null) {
                aMission.set(hub.mission.listings);
            }
        });
    }

    private int insetTop = AndroidUtilities.statusBarHeight;
    private int insetBottom;

    /**
     * Same offset rule as {@link CatPageFragment}: ask where the framework put
     * the content rather than assuming, so the status bar and the header are each
     * counted exactly once whichever container hosts the tab.
     */
    private void applyInsets(View content, View list, View scrim, int top, int bottom) {
        insetTop = top;
        insetBottom = bottom;
        if (actionBar.getMeasuredHeight() <= 0) {
            return;
        }
        final int actualTop = content.getTop();
        final int desiredTop = top + ActionBar.getCurrentActionBarHeight() + dp(8);
        final int topPad = Math.max(0, desiredTop - actualTop);
        final int bottomPad = bottom + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
        if (list.getPaddingTop() != topPad || list.getPaddingBottom() != bottomPad) {
            list.setPadding(0, topPad, 0, bottomPad);
        }

        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) scrim.getLayoutParams();
        final int scrimH = topPad + ActionBar.getCurrentActionBarHeight() + dp(14);
        if (lp.height != scrimH) {
            lp.height = scrimH;
            scrim.setLayoutParams(lp);
        }
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        // fillItems runs from the list view's constructor, before fragmentView or
        // this.listView is assigned, so the context is captured here.
        final Context context = viewContext;

        resolveRowHeights(context);
        buildRows(context);
        scoreCard.setRating(currentRating());

        // Custom rows must declare their height: the default MATCH_PARENT collapses
        // to nothing inside a RecyclerView, which is what left the cards 4px tall.
        items.add(UItem.asCustomShadow(rowScore, scoreRowDp));
        if (rowMission != null) {
            items.add(UItem.asCustomShadow(rowMission, missionRowDp));
        }
        if (rowWallet != null) {
            items.add(UItem.asCustomShadow(rowWallet, walletRowDp));
        }
        if (rowWheel != null) {
            items.add(UItem.asCustomShadow(rowWheel, wheelRowDp));
        }
        for (View row : gridRows) {
            items.add(UItem.asCustomShadow(row, gridRowDp));
        }
        if (rowSupport != null) {
            items.add(UItem.asCustomShadow(rowSupport, supportRowDp));
        }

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

        // The mission and the wallet sit between the score and the grid: the
        // first thing the eye reaches after the hero, and the only element with
        // a filled call to action.
        if (CatFeatures.MARKET) {
            aMission = new CatMissionCard(context);
            aMission.setId(ID_CARD_MARKET);
            aMission.setOnClickListener(v -> onFeatureClick(ID_CARD_MARKET));
            rowMission = wrapMargins(aMission, CARD_SIDE_DP, CARD_SIDE_DP,
                    CARD_GAP_DP, CARD_GAP_DP / 2);
        }
        aWallet = new CatWalletStrip(context);
        rowWallet = wrapMargins(aWallet, CARD_SIDE_DP, CARD_SIDE_DP,
                CARD_GAP_DP / 2, CARD_GAP_DP / 2);

        // Features that are off at build time are simply not created — the user
        // never sees a disabled placeholder, the hub just omits the tile.
        final ArrayList<CatFeatureCard> tiles = new ArrayList<>();
        if (CatFeatures.GAMES) {
            tiles.add(card(context, ID_CARD_GAMES, CatIcons.GAMES, ACCENT_GAMES,
                    R.string.CatHubGames, R.string.CatHubGamesSub));
        }
        if (CatFeatures.ANON) {
            tiles.add(card(context, ID_CARD_ANON, CatIcons.ANON, ACCENT_ANON,
                    R.string.CatHubAnon, R.string.CatHubAnonSub).hot());
        }
        if (CatFeatures.CITY) {
            tiles.add(card(context, ID_CARD_CITY, CatIcons.CITY, ACCENT_CITY,
                    R.string.CatHubCity, R.string.CatHubCitySub));
        }
        if (CatFeatures.SHOP) {
            tiles.add(card(context, ID_CARD_SHOP, CatIcons.SHOP, ACCENT_SHOP,
                    R.string.CatHubShop, R.string.CatHubShopSub));
        }

        // Grid tiles are paired left-to-right; an odd tile gets a full-width row.
        for (int i = 0; i < tiles.size(); i += 2) {
            final CatFeatureCard left = tiles.get(i);
            final CatFeatureCard right = (i + 1 < tiles.size()) ? tiles.get(i + 1) : null;
            gridCards.add(left);
            if (right != null) {
                gridCards.add(right);
                gridRows.add(grid(context, left, right));
            } else {
                gridRows.add(wrapMargins(left, CARD_SIDE_DP, CARD_SIDE_DP,
                        CARD_GAP_DP / 2, CARD_GAP_DP / 2));
            }
        }

        if (CatFeatures.WHEEL) {
            aWheel = new CatWheelBanner(context);
            aWheel.setId(ID_CARD_WHEEL);
            aWheel.setOnClickListener(v -> onFeatureClick(ID_CARD_WHEEL));
            rowWheel = wrapMargins(aWheel, CARD_SIDE_DP, CARD_SIDE_DP, 10, 0);
        }

        if (CatFeatures.SUPPORT) {
            aSupport = card(context, ID_CARD_SUPPORT, CatIcons.SUPPORT, ACCENT_SUPPORT,
                    R.string.CatHubSupport, R.string.CatHubSupportSub).wide();
            rowSupport = wrapMargins(aSupport, CARD_SIDE_DP, CARD_SIDE_DP, 4, 0);
        }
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
        long delay = 60;
        if (aWheel != null) {
            aWheel.animateEnter(delay);
            delay += 60;
        }
        for (CatFeatureCard card : gridCards) {
            card.animateEnter(delay);
            delay += 50;
        }
        if (aSupport != null) {
            aSupport.animateEnter(delay);
        }
    }

    /** Two cards side by side with a gutter, the pair sitting inside the list margin. */
    private View grid(Context context, View left, View right) {
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Both cells take the full row height, so the pair always matches even
        // when one card's text wraps differently from the other's.
        row.addView(left, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        final LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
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
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT,
                (CatDirection.isRtl() ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP,
                start, top, end, bottom));
        return holder;
    }

    private void onFeatureClick(int id) {
        if (id == ID_CARD_WHEEL) {
            presentFragment(new CatWheelFragment());
        } else if (id == ID_CARD_GAMES) {
            presentFragment(new CatGamesFragment());
        } else if (id == ID_CARD_MARKET || id == ID_CARD_SHOP) {
            presentFragment(new CatMarketFragment());
        } else if (id == ID_CARD_ANON) {
            presentFragment(new CatAnonFragment());
        } else if (id == ID_CARD_CITY) {
            presentFragment(new CatCityFragment());
        } else if (id == ID_CARD_SUPPORT) {
            presentFragment(new CatSupportFragment());
        }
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
    public void onResume() {
        super.onResume();
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        return true;
    }
}
