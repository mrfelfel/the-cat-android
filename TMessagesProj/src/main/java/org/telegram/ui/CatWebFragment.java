package org.telegram.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarsController;

import java.io.ByteArrayOutputStream;

/**
 * The Cat tab, drawn by the local design page in {@code assets/cat}.
 *
 * <p>The page owns its own header, tabs and routing; the app only supplies the
 * account state through {@code CatNative.state()} and receives it back through
 * {@code CatApplyState}. Hiding the stock action bar lets the page's sticky
 * header sit under the status bar instead of below a second one.
 *
 * <p>The WebView renderer ignores the view's padding (it is handed the full view
 * size), so window insets are handed to the page as the CSS variables
 * {@code --sat}/{@code --sab}. The page sizes its header and its fixed footers
 * (sheet, toast, rank strip) from those instead of {@code env()}, which Android
 * WebView reports as zero.
 */
public class CatWebFragment extends BaseFragment
        implements MainTabsActivity.TabFragmentDelegate {

    private static final String PAGE = "file:///android_asset/cat/index.html";
    private static final int PAGE_BG = 0xFF060404;

    private WebView webView;
    private FrameLayout content;
    private int insetTop, insetBottom;
    private int pushedTop = -1, pushedBottom = -1, pushedNav = -1;
    private boolean hasMainTabs;
    private boolean sheetOpen;
    private MainTabsActivityController mainTabsController;
    private int pushedTheme = -1;
    private String stateJson = "{}";
    /** Small JPEG data URI of the account photo, kept so every state push carries it. */
    private String avatarData;
    /** The full user arrives over the network; the cache alone may not know the rating yet. */
    private TLRPC.UserFull ratingFull;
    private ImageReceiver avatarReceiver;
    /** Pushed market events, forwarded to the page as CatMarketUpdate. */
    private final org.telegram.thecat.CatApi.MarketListener marketListener = update -> {
        if (webView != null && update != null) {
            webView.evaluateJavascript(
                    "window.CatMarketUpdate&&CatMarketUpdate(" + update + ")", null);
        }
    };

    public CatWebFragment() {
        super();
    }

    public CatWebFragment(android.os.Bundle args) {
        super(args);
    }

    /** Injected by the tab host so the page can hide the main bar for its sheets. */
    public void setMainTabsActivityController(MainTabsActivityController controller) {
        mainTabsController = controller;
    }

    @Override
    public boolean onFragmentCreate() {
        if (arguments != null) {
            hasMainTabs = arguments.getBoolean("hasMainTabs", false);
        }
        org.telegram.thecat.CatApi.addMarketListener(marketListener);
        return super.onFragmentCreate();
    }

    /** Called by the page as soon as its script runs. */
    public final class Bridge {
        @JavascriptInterface
        public String state() {
            return stateJson;
        }

        /** The effective home document, or null — the page falls back to its bundled default. */
        @JavascriptInterface
        public String config() {
            return org.telegram.thecat.CatHomeConfig.effectiveJson();
        }

        /**
         * One panel call. The page keeps the id; the answer arrives as
         * {@code window.CatResult(id, ok, json)}. On failure the JSON carries
         * {@code code} (SCREAMING_SNAKE) and {@code message} (Persian).
         */
        @JavascriptInterface
        public void catCall(final int callId, final String method, final String argsJson) {
            org.json.JSONObject args;
            try {
                args = new org.json.JSONObject(argsJson != null ? argsJson : "{}");
            } catch (Exception e) {
                args = new org.json.JSONObject();
            }
            org.telegram.thecat.CatApi.call(method, args, (data, code, message) -> {
                final org.json.JSONObject result = data != null ? data : new org.json.JSONObject();
                if (code != null) {
                    try {
                        result.put("code", code);
                        result.put("message", message != null
                                ? message : org.telegram.thecat.CatApi.messageFor(code));
                    } catch (Exception ignored) {
                    }
                }
                if (webView != null) {
                    webView.evaluateJavascript(
                            "window.CatResult&&CatResult(" + callId + "," + (code == null) + ","
                                    + org.json.JSONObject.quote(result.toString()) + ")", null);
                }
            });
        }

        /**
         * The page's own sheet dims the whole screen, but the floating main bar
         * is drawn above the WebView, so it has to step aside while the sheet is
         * up — exactly what a native sheet in this app does.
         */
        @JavascriptInterface
        public void sheet(final boolean open) {
            AndroidUtilities.runOnUIThread(() -> setSheetOpen(open));
        }

        /**
         * An internal link from the page (cr0.ir handle, cat://user|group|place,
         * cat://miniapp/...). Opens the target as a dialog over the tab so the
         * page and its history stay alive underneath.
         */
        @JavascriptInterface
        public void openLink(final String url) {
            AndroidUtilities.runOnUIThread(() -> openInternalLink(url));
        }

        /** Purchase handoff: the app's own Stars flow. */
        @JavascriptInterface
        public void buyStars(final int count) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                presentFragment(new org.telegram.ui.Stars.StarsIntroActivity());
            });
        }

        /** Purchase handoff: the app's own Premium flow. */
        @JavascriptInterface
        public void buyPremium(final String plan) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                presentFragment(new org.telegram.ui.PremiumPreviewFragment("cat_panel"));
            });
        }

        /**
         * A charge/bill/insurance product from the panel. Paid flows settle on
         * the web rail (Zibal/Shaparak via the server): the server mints a
         * checkout URL and the system browser opens it — never store billing.
         */
        @JavascriptInterface
        public void openCheckout(final String itemJson) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                try {
                    final JSONObject it = new JSONObject(itemJson);
                    final JSONObject args = new JSONObject();
                    args.put("serviceId", it.optString("id", ""));
                    args.put("product", it.optString("catalog", ""));
                    args.put("amount", 0);
                    org.telegram.thecat.CatApi.call("createCheckout", args, (o, code, message) -> {
                        final String url = o == null ? null : o.optString("url", null);
                        if (!android.text.TextUtils.isEmpty(url)) {
                            try {
                                getParentActivity().startActivity(
                                        new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(url)));
                                return;
                            } catch (Exception ignored) {
                            }
                        }
                        toastOnPanel("پرداخت به‌زودی وصل می‌شود");
                    });
                } catch (Exception e) {
                    toastOnPanel("پرداخت به‌زودی وصل می‌شود");
                }
            });
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    public View createView(Context context) {
        actionBar.setVisibility(View.GONE);

        content = new FrameLayout(context);
        content.setBackgroundColor(PAGE_BG);

        webView = new WebView(context);
        final WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        if (BuildVars.DEBUG_VERSION) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        webView.setBackgroundColor(PAGE_BG);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.addJavascriptInterface(new Bridge(), "CatNative");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                // Anything evaluated before the document existed was dropped.
                pushedTop = pushedBottom = pushedNav = -1;
                pushedTheme = -1;
                pushInsets();
                pushTheme();
                pushConfig();
                pushState();
                pushAvatar();
            }
        });
        content.addView(webView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            final Insets s = AndroidUtilities.getDefaultWindowInsets(insets, false);
            insetTop = s.top;
            insetBottom = s.bottom;
            pushInsets();
            return WindowInsetsCompat.CONSUMED;
        });
        // The status bar height arrives after layout; ask where the framework
        // actually put us rather than assuming it starts below the status bar.
        content.post(this::pushInsets);
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orOld, ob) -> {
            if (t != ot) {
                pushInsets();
            }
        });

        // A live theme change (including the day/night schedule) repaints the page.
        themeObserver = (id, account, args) -> pushTheme();
        NotificationCenter.getGlobalInstance().addObserver(
                themeObserver, NotificationCenter.didSetNewTheme);
        // A new appConfig may rewrite the home document or its feature switches.
        configObserver = (id, account, args) -> pushConfig();
        NotificationCenter.getGlobalInstance().addObserver(
                configObserver, NotificationCenter.appConfigUpdated);

        loadState();
        webView.loadUrl(PAGE);
        return fragmentView = content;
    }

    private void pushInsets() {
        if (webView == null || content == null) {
            return;
        }
        // Where the pager actually put the page: adding the status bar on top of
        // a page that already starts below it counted it twice.
        final int top = Math.max(0, insetTop - content.getTop());
        // The floating main bar lives outside the WebView; reserve its strip so
        // fixed footers end above it. While a page sheet is open the bar slides
        // away, so only the navigation bar is left to clear.
        final int bottom = insetBottom + (hasMainTabs && !sheetOpen
                ? AndroidUtilities.dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS) : 0);
        final int topCss = Math.max(0, Math.round(top / AndroidUtilities.density));
        final int bottomCss = Math.max(0, Math.round(bottom / AndroidUtilities.density));
        // The navigation bar alone: the page's own sheet sits on it while the
        // floating bar is sliding away, so it must not move with --sab.
        final int navCss = Math.max(0, Math.round(insetBottom / AndroidUtilities.density));
        if (topCss == pushedTop && bottomCss == pushedBottom && navCss == pushedNav) {
            return;
        }
        pushedTop = topCss;
        pushedBottom = bottomCss;
        pushedNav = navCss;
        webView.evaluateJavascript(
                "(function(){var s=document.documentElement.style;"
                        + "s.setProperty('--sat','" + topCss + "px');"
                        + "s.setProperty('--sab','" + bottomCss + "px');"
                        + "s.setProperty('--san','" + navCss + "px');})()", null);
    }

    /**
     * The page has no theme switch of its own: it wears the client's theme, and
     * has to be told again after the user changes it or the day/night schedule
     * flips.
     */
    private void pushTheme() {
        if (webView == null) {
            return;
        }
        final boolean dark = org.telegram.ui.ActionBar.Theme.isCurrentThemeDark();
        final int v = dark ? 1 : 0;
        if (v == pushedTheme) {
            return;
        }
        pushedTheme = v;
        webView.evaluateJavascript("window.CatSetTheme&&CatSetTheme(" + dark + ")", null);
    }

    private void setSheetOpen(boolean open) {
        if (sheetOpen == open) {
            return;
        }
        sheetOpen = open;
        if (mainTabsController != null) {
            mainTabsController.setTabsVisible(!open);
        }
        pushInsets();
    }

    /** @return true when a page sheet was open and this call dismissed it. */
    public boolean dismissPageSheet() {
        if (!sheetOpen) {
            return false;
        }
        if (webView != null) {
            webView.evaluateJavascript(
                    "(function(){var o=document.getElementById('ov');"
                            + "if(o)o.classList.remove('s')})()", null);
        }
        setSheetOpen(false);
        return true;
    }

    /**
     * Back walks the page before it leaves the tab: a sheet closes first, then
     * the page's own history (its router pushes one entry per route), and only
     * an un-navigated home falls through to the app.
     *
     * @return true when the press was consumed here.
     */
    public boolean handleBack() {
        if (dismissPageSheet()) {
            return true;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return true;
        }
        return false;
    }

    private void loadState() {
        pushConfig();
        final TLRPC.User user = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
        // The wallet is the app's own Stars balance; the callback re-pushes once
        // the refresh lands, so the panel never keeps a stale figure.
        StarsController.getInstance(UserConfig.selectedAccount).getBalance(this::pushState);
        if (user != null) {
            // The score lives on the full user (stars_rating). The callback form
            // always re-requests it, so a fresh tab shows the real rating even
            // when the cache never loaded it before.
            getMessagesController().loadFullUser(user, classGuid, true,
                    full -> AndroidUtilities.runOnUIThread(() -> {
                        ratingFull = full;
                        pushState();
                    }));
        }
        pushState();
        pushAvatar();
    }

    /** Rebuilds the account payload and hands it to the page. */
    private void pushState() {
        if (webView == null) {
            return;
        }
        try {
            final JSONObject json = new JSONObject();
            final TLRPC.User user = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
            json.put("balance", StarsController.getInstance(UserConfig.selectedAccount).getBalance(false));
            if (user != null) {
                json.put("id", user.id);
                json.put("name", UserObject.getUserName(user));
                TLRPC.UserFull full = ratingFull;
                if (full == null) {
                    full = MessagesController.getInstance(UserConfig.selectedAccount).getUserFull(user.id);
                }
                final TL_stars.Tl_starsRating rating = full != null ? full.stars_rating : null;
                if (rating != null) {
                    json.put("score", rating.stars);
                    json.put("level", rating.level);
                    json.put("next", rating.next_level_stars);
                    json.put("floor", rating.current_level_stars);
                }
            }
            if (avatarData != null) {
                json.put("photo", avatarData);
            }
            stateJson = json.toString();
        } catch (Exception ignore) {
            return;
        }
        webView.evaluateJavascript(
                "window.CatApplyState&&CatApplyState(" + stateJson + ")", null);
    }

    /**
     * Hands the effective home document to the page (server JSON + flavor
     * policy). Absent means the page keeps its bundled default.
     */
    private void pushConfig() {
        if (webView == null) {
            return;
        }
        final String cfg = org.telegram.thecat.CatHomeConfig.effectiveJson();
        if (cfg == null) {
            return;
        }
        webView.evaluateJavascript("window.CatApplyConfig&&CatApplyConfig(" + cfg + ")", null);
    }

    /**
     * Opens an internal link (cr0.ir handle, cat://user|group|place, cat://miniapp/...)
     * as a dialog over this tab. Back from the dialog returns to the page unchanged.
     */
    private void openInternalLink(String url) {
        if (url == null || url.isEmpty() || getParentActivity() == null) {
            return;
        }
        final String u = url.trim();
        try {
            // Mini apps go through the bot webview sheet.
            if (u.startsWith("cat://miniapp/")) {
                openMiniApp(u);
                return;
            }
            // cat://user/<id> / cat://group/<id>
            if (u.startsWith("cat://user/")) {
                final long id = Long.parseLong(u.substring("cat://user/".length()));
                presentFragment(ProfileActivity.of(id));
                return;
            }
            if (u.startsWith("cat://group/") || u.startsWith("cat://place/")) {
                final long id = Long.parseLong(u.substring(u.lastIndexOf('/') + 1));
                presentFragment(ProfileActivity.of(-id));
                return;
            }
            // cr0.ir/<handle> (also plain <handle> after the slash forms).
            String handle = u;
            final int slash = handle.indexOf("cr0.ir/");
            if (slash >= 0) {
                handle = handle.substring(slash + "cr0.ir/".length());
            }
            handle = handle.replaceAll("^https?://", "").replaceAll("^cr0\\.ir/", "").replaceAll("[/?#].*$", "").replaceAll("^@", "");
            if (handle.isEmpty()) {
                return;
            }
            // Open the profile over the tab; the resolve path is the app's own.
            getMessagesController().openByUserName(handle, this, 0);
        } catch (Exception e) {
            toastOnPanel("لینک قابل باز شدن نیست");
        }
    }

    /** cat://miniapp/<bot>?startapp=<payload> → the bot webview sheet. */
    private void openMiniApp(String u) {
        try {
            String rest = u.substring("cat://miniapp/".length());
            String startApp = null;
            final int q = rest.indexOf('?');
            if (q >= 0) {
                final String query = rest.substring(q + 1);
                rest = rest.substring(0, q);
                for (String kv : query.split("&")) {
                    if (kv.startsWith("startapp=")) {
                        startApp = kv.substring("startapp=".length());
                    }
                }
            }
            final String botName = rest.trim();
            if (botName.isEmpty()) {
                return;
            }
            final TLObject obj = getMessagesController().getUserOrChat(botName);
            if (!(obj instanceof TLRPC.User)) {
                toastOnPanel("بات پیدا نشد");
                return;
            }
            final TLRPC.User bot = (TLRPC.User) obj;
            final org.telegram.ui.bots.WebViewRequestProps props = org.telegram.ui.bots.WebViewRequestProps.of(
                    currentAccount, bot.id, bot.id, botName, null,
                    org.telegram.ui.bots.BotWebViewAttachedSheet.TYPE_SIMPLE_WEB_VIEW_BUTTON,
                    0, 0L, false, null, false, startApp, bot,
                    org.telegram.ui.bots.BotWebViewSheet.FLAG_FROM_SIDE_MENU, false, false);
            final org.telegram.ui.bots.BotWebViewSheet sheet =
                    new org.telegram.ui.bots.BotWebViewSheet(getParentActivity(), getResourceProvider());
            sheet.setNeedsContext(false);
            sheet.setDefaultFullsize(false);
            sheet.setParentActivity(getParentActivity());
            sheet.requestWebView(this, props);
            sheet.show();
        } catch (Exception e) {
            toastOnPanel("مینی‌اپ باز نشد");
        }
    }

    /** Small feedback without leaving the page. */
    private void toastOnPanel(final String msg) {
        if (webView == null) {
            return;
        }
        webView.evaluateJavascript("window.toast&&toast(" + org.json.JSONObject.quote(msg) + ")", null);
    }

    /**
     * The panel header shows the account's real photo. It is sent as a small
     * JPEG data URI because the page cannot reach the app's image cache.
     */
    private void pushAvatar() {
        final TLRPC.User user = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
        if (user == null || user.photo == null || user.photo.photo_small == null) {
            return;
        }
        if (avatarReceiver == null) {
            avatarReceiver = new ImageReceiver();
            avatarReceiver.setDelegate((imageReceiver, set, thumb, memCache) -> {
                if (!set || thumb) {
                    return;
                }
                final Bitmap bitmap = imageReceiver.getBitmap();
                if (bitmap == null) {
                    return;
                }
                final ByteArrayOutputStream os = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, os);
                final String data = "data:image/jpeg;base64,"
                        + Base64.encodeToString(os.toByteArray(), Base64.NO_WRAP);
                AndroidUtilities.runOnUIThread(() -> {
                    avatarData = data;
                    pushState();
                });
            });
        }
        avatarReceiver.setImage(ImageLocation.getForUser(user, ImageLocation.TYPE_SMALL), "100_100",
                new AvatarDrawable(user), null, user, 0);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            pushedTop = pushedBottom = pushedNav = -1;
            pushInsets();
            pushTheme();
        }
        if (getParentActivity() != null) {
            AndroidUtilities.requestAdjustResize(getParentActivity(), classGuid);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        // The page keeps its sheet open across a tab switch, but a hidden main
        // bar would leak into the next tab; dismiss the sheet with the page so
        // the bar comes back in step.
        dismissPageSheet();
        if (webView != null) {
            webView.onPause();
        }
        if (getParentActivity() != null) {
            AndroidUtilities.removeAdjustResize(getParentActivity(), classGuid);
        }
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        org.telegram.thecat.CatApi.removeMarketListener(marketListener);
        if (themeObserver != null) {
            NotificationCenter.getGlobalInstance().removeObserver(themeObserver,
                    NotificationCenter.didSetNewTheme);
            themeObserver = null;
        }
        if (configObserver != null) {
            NotificationCenter.getGlobalInstance().removeObserver(configObserver,
                    NotificationCenter.appConfigUpdated);
            configObserver = null;
        }
        if (avatarReceiver != null) {
            avatarReceiver.clearImage();
            avatarReceiver.setDelegate(null);
            avatarReceiver = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
    }

    private NotificationCenter.NotificationCenterDelegate themeObserver;
    private NotificationCenter.NotificationCenterDelegate configObserver;

    /** The page is dark regardless of the app theme, so the icons stay white. */
    @Override
    public boolean isLightStatusBar() {
        return false;
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        // Never, anywhere in this tab: every horizontal drag belongs to the page
        // itself — its strips scroll and its own gesture walks its history.
        return false;
    }
}
