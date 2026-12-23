package org.telegram.ui;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.graphics.Bitmap;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;

import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarsController;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;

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

    /**
     * The page is served from a virtual HTTPS origin, not {@code file://}.
     *
     * <p>Android WebView gives a {@code file://} document an opaque origin, so
     * {@code localStorage} throws and the page's last-good boot cache silently
     * never stored anything: every open started cold, and a slow first read
     * left the default layout on screen. A real origin also makes the page a
     * secure context (clipboard, and sane caching). Every request for this
     * host is answered from RAM by {@link PageAssets}; nothing reaches the
     * network.
     */
    private static final String PAGE_ORIGIN = "https://cat.local";
    private static final String PAGE = PAGE_ORIGIN + "/index.html";
    private static final int PAGE_BG = 0xFF17212b;
    /** Temporary diagnostics tag; remove once the first-load sync issue is fixed. */
    private static final String DIAG = "CatWebDiag";

    /**
     * The page's packaged files, read out of the APK once per process and then
     * served from RAM.
     *
     * <p>Each WebView (re)load otherwise went back through AssetManager for
     * the 740 KB bundle and the 290 KB star animation. They never change
     * inside one APK build — the URL carries the version code and the cache is
     * dropped once per version — so the renderer now gets a byte array. The
     * interception callback runs on the WebView's IO thread, never the UI
     * thread, and the map is only touched from there and from the prime
     * thread.
     */
    /** What {@link CatPageBundle} needs from the archive reader, and nothing else. */
    static final class PageAssetsAccess {
        static HashMap<String, byte[]> unpack(byte[] zip) {
            return PageAssets.unpack(zip);
        }

        /** Swaps the serving map, dropping the per-file cache with it. */
        static void install(HashMap<String, byte[]> files) {
            PageAssets.install(files);
        }
    }

    private static final class PageAssets {
        private static final HashMap<String, byte[]> cache = new HashMap<>();
        /**
         * The downloaded bundle, when one is installed. It is read once into RAM
         * and shadowed over the APK assets, so the app ships a page it can
         * replace from the server without a rebuild.
         *
         * <p>A download is the whole bundle, never a file: a partial update
         * would have to reason about which hashed script index.html names, and
         * the point of the archive is that those names move together.
         */
        private static volatile HashMap<String, byte[]> installed;

        static byte[] get(Context context, String relative) {
            synchronized (cache) {
                final byte[] hit = cache.get(relative);
                if (hit != null) {
                    return hit;
                }
                // The installed bundle shadows the APK assets, but showing it
                // in the same breath as the cache miss keeps this one lookup:
                // a downloaded page and a shipped one never both answer.
                final HashMap<String, byte[]> page = installed;
                if (page != null) {
                    final byte[] hitDownloaded = page.get(relative);
                    if (hitDownloaded != null) {
                        return hitDownloaded;
                    }
                }
            }
            byte[] data = null;
            try (InputStream in = context.getAssets().open("cat-react/" + relative)) {
                final ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
                final byte[] buffer = new byte[16384];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                }
                data = out.toByteArray();
            } catch (Exception ignored) {
            }
            if (data != null) {
                synchronized (cache) {
                    cache.put(relative, data);
                }
            }
            return data;
        }

        /**
         * Installs a downloaded bundle. Called after the zip has been verified
         * and unpacked, so this only swaps what {@link #get} answers.
         *
         * <p>The per-file cache is dropped in the same step: it holds the
         * previous bundle's bytes under the same names.
         */
        static void install(HashMap<String, byte[]> files) {
            synchronized (cache) {
                cache.clear();
            }
            installed = files;
        }

        /** The files a zip carried, or null when it is not a usable bundle. */
        static HashMap<String, byte[]> unpack(byte[] zip) {
            final HashMap<String, byte[]> files = new HashMap<>();
            try (java.util.zip.ZipInputStream in =
                         new java.util.zip.ZipInputStream(new ByteArrayInputStream(zip))) {
                final byte[] buffer = new byte[16384];
                java.util.zip.ZipEntry entry;
                while ((entry = in.getNextEntry()) != null) {
                    if (entry.isDirectory()) {
                        continue;
                    }
                    // Android hands the entry through a stream that must not be
                    // closed before the whole body is read, so read to the end
                    // of this entry and then continue the loop.
                    final ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
                    int n;
                    while ((n = in.read(buffer)) > 0) {
                        out.write(buffer, 0, n);
                    }
                    String name = entry.getName();
                    // Archives built on another machine may carry ./ or a
                    // leading slash; both resolve to the same page path.
                    while (name.startsWith("./") || name.startsWith("/")) {
                        name = name.substring(name.startsWith("./") ? 2 : 1);
                    }
                    if (name.isEmpty()) {
                        continue;
                    }
                    files.put(name, out.toByteArray());
                }
            } catch (Exception e) {
                return null;
            }
            // The shell is the bundle's own proof, exactly as the server
            // requires it of an upload.
            if (!files.containsKey("index.html")) {
                return null;
            }
            return files;
        }

        /**
         * Reads the shell and the scripts it names before the page asks for
         * them.
         *
         * <p>The hashed filename is read out of index.html rather than written
         * here: it changes on every build, and a copy hard-coded in Java went
         * stale the moment the page was rebuilt — the shell then referenced a
         * script the APK no longer carried, and every key the page needed was
         * read off disk on the load path instead of from RAM.
         */
        static void prime(Context context) {
            final byte[] shell = get(context, "index.html");
            get(context, "assets/star-data.js");
            if (shell == null) {
                return;
            }
            final java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("src=[\"']\\.?/?(assets/[^\"']+\\.js)[\"']")
                    .matcher(new String(shell, java.nio.charset.StandardCharsets.UTF_8));
            while (m.find()) {
                get(context, m.group(1));
            }
        }

        static String mimeOf(String relative) {
            if (relative.endsWith(".html")) {
                return "text/html";
            }
            if (relative.endsWith(".js")) {
                return "application/javascript";
            }
            if (relative.endsWith(".json")) {
                return "application/json";
            }
            if (relative.endsWith(".css")) {
                return "text/css";
            }
            return "application/octet-stream";
        }
    }

    private WebView webView;
    private View placeholder;
    private boolean pageReady;
    private final Runnable readyFallback = this::revealPage;
    /**
     * A bundle was installed while the first load was still running. Picked up
     * in {@code onPageFinished}, not in the download callback: reloading a
     * document that has not finished leaves the tab with no page behind it.
     */
    private boolean pendingInstallReload;
    /** Keyboard height currently subtracted from the page viewport. */
    private int imeBottom;
    private FrameLayout content;
    private int insetTop, insetBottom;
    private int pushedTop = -1, pushedBottom = -1, pushedNav = -1;
    private boolean hasMainTabs;
    private boolean sheetOpen;
    /** The page is on an inner screen and asked the floating bar to step aside. */
    private boolean tabsHidden;
    private MainTabsActivityController mainTabsController;
    private int pushedTheme = -1;
    private String pushedPalette;
    private String stateJson = "{}";
    /** Small JPEG data URI of the account photo, kept so every state push carries it. */
    private String avatarData;
    /** The full user arrives over the network; the cache alone may not know the rating yet. */
    private TLRPC.UserFull ratingFull;
    private ImageReceiver avatarReceiver;
    /**
     * Market events that arrived while the tab was parked. Each push makes the
     * page re-render its feed, so evaluating them against a paused WebView was
     * pure background work; they are replayed in one batch on resume.
     */
    private final java.util.ArrayList<String> pendingMarket = new java.util.ArrayList<>();

    /** Pushed market events, forwarded to the page as CatMarketUpdate. */
    private final org.telegram.thecat.CatApi.MarketListener marketListener = update -> {
        if (update == null) {
            return;
        }
        final String json = update.toString();
        if (webView == null || isPaused()) {
            if (pendingMarket.size() < 64) {
                pendingMarket.add(json);
            }
            return;
        }
        webView.evaluateJavascript(
                "window.CatMarketUpdate&&CatMarketUpdate(" + json + ")", null);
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

        /** The page painted its first real frame; show it and drop the placeholder. */
        @JavascriptInterface
        public void ready() {
            AndroidUtilities.runOnUIThread(CatWebFragment.this::revealPage);
        }

        /** The effective home document, or null — the page falls back to its bundled default. */
        @JavascriptInterface
        public String config() {
            return org.telegram.thecat.CatHomeConfig.effectiveJson();
        }

        /**
         * Which bundle is running: the downloaded archive's digest and upload
         * time, or the APK's when nothing was replaced. The page's own about
         * screen reads it; null when there is nothing to say.
         */
        @JavascriptInterface
        public String pageBundle() {
            return CatPageBundle.status(ApplicationLoader.applicationContext);
        }

        /** Drops a downloaded bundle and reloads, returning to the APK's page. */
        @JavascriptInterface
        public void resetPageBundle() {
            CatPageBundle.clear(ApplicationLoader.applicationContext);
            AndroidUtilities.runOnUIThread(() -> {
                if (webView != null) {
                    PageAssets.install(null);
                    webView.loadUrl(PAGE + "?v=" + pageVersion());
                }
            });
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
                android.util.Log.i(DIAG, "call " + method + (code == null
                        ? " ok " + (data != null ? data.toString() : "")
                        : " err " + code + "/" + message));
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
         * The page's own inner screens (market, assets, a listing) run full
         * height: the floating main bar is app chrome drawn above the WebView,
         * so the page asks it to slide away exactly as it does for a sheet.
         * Home asks for it back.
         */
        @JavascriptInterface
        public void tabs(final boolean visible) {
            AndroidUtilities.runOnUIThread(() -> setTabsHidden(!visible));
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

        /**
         * A person tapped in the page (leaderboard, listing owner, transfer
         * peer): open the app's own profile screen rather than a second,
         * HTML-only profile.
         */
        @JavascriptInterface
        public void openProfile(final long userId) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null || userId == 0) {
                    return;
                }
                final android.os.Bundle args = new android.os.Bundle();
                args.putLong("user_id", userId);
                args.putBoolean("hasMainTabs", hasMainTabs);
                presentFragment(new ProfileActivity(args));
            });
        }

        /**
         * A mini app from the panel or a game: opens in the app's own bot
         * WebView sheet, over the tab, with an optional startapp payload.
         */
        @JavascriptInterface
        public void openMiniApp(final String botUsername, final String startParam) {
            AndroidUtilities.runOnUIThread(() -> {
                String u = "cat://miniapp/" + (botUsername == null ? "" : botUsername.trim().replaceAll("^@", ""));
                if (startParam != null && !startParam.isEmpty()) {
                    u += "?startapp=" + android.net.Uri.encode(startParam);
                }
                openInternalLink(u);
            });
        }

        /** Opens a bot's chat in the app (its mini app is one tap away there). */
        @JavascriptInterface
        public void openBot(final String username) {
            AndroidUtilities.runOnUIThread(() -> {
                final String handle = username == null ? "" : username.trim().replaceAll("^@", "");
                if (handle.isEmpty() || getParentActivity() == null) {
                    return;
                }
                getMessagesController().openByUserName(handle, CatWebFragment.this, 0);
            });
        }

        /** Purchase handoff: the app's own Stars flow. */
        @JavascriptInterface
        public void buyStars(final int count) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                presentFragment(new org.telegram.ui.Stars.StarsIntroActivity());
            });
        }

        /**
         * An external http(s) link (checkout, game webapp): the system browser,
         * never the WebView itself.
         */
        @JavascriptInterface
        public void openUrl(final String url) {
            if (url == null || getParentActivity() == null) return;
            try {
                getParentActivity().startActivity(new android.content.Intent(
                        android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
            } catch (Exception e) {
                toastOnPanel("لینک باز نشد");
            }
        }

        /**
         * A share hand-off (invite code or link): the system chooser lets the
         * user pick SMS, another messenger, or copy. The page never depends on
         * WebView's own share support.
         */
        @JavascriptInterface
        public void share(final String text) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null || text == null || text.isEmpty()) {
                    return;
                }
                try {
                    final android.content.Intent send = new android.content.Intent(
                            android.content.Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(android.content.Intent.EXTRA_TEXT, text);
                    getParentActivity().startActivity(
                            android.content.Intent.createChooser(send, null));
                } catch (Exception e) {
                    toastOnPanel("اشتراک‌گذاری ممکن نشد");
                }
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
        final int pageBg = org.telegram.ui.ActionBar.Theme.isCurrentThemeDark() ? PAGE_BG : 0xFFFFFFFF;
        content.setBackgroundColor(pageBg);

        // Lazy load: ViewPager creates this page at app start, but the WebView
        // (renderer process, parse, JS boot) only starts when the tab is shown.
        // The app paints this placeholder until the page signals ready.
        final FrameLayout loading = new FrameLayout(context);
        loading.setBackgroundColor(pageBg);
        final android.widget.ProgressBar bar = new android.widget.ProgressBar(context);
        bar.setIndeterminate(true);
        loading.addView(bar, LayoutHelper.createFrame(36, 36, Gravity.CENTER));
        placeholder = loading;
        content.addView(loading, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            final Insets s = AndroidUtilities.getDefaultWindowInsets(insets, false);
            insetTop = s.top;
            insetBottom = s.bottom;
            // Edge-to-edge means the window does not shrink for the keyboard;
            // the WebView must, or a focused input stays hidden behind it.
            final int ime = insets.isVisible(WindowInsetsCompat.Type.ime())
                    ? insets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
            imeBottom = ime;
            if (content.getPaddingBottom() != ime) {
                content.setPadding(0, 0, 0, ime);
            }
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
        return fragmentView = content;
    }

    /**
     * First fully-visible frame of this tab. Creating the WebView here keeps
     * app startup free of a renderer process, a file parse and the JS boot for
     * a tab the user may never open.
     */
    @Override
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        // Start the four home reads now, on the network threads, so the page's
        // first screen finds them ready (or in flight) when its boot ends; the
        // state is re-pushed once they all answered.
        org.telegram.thecat.CatApi.prefetchBoot(this::pushState);
        ensureWebView();
        if (webView != null) {
            webView.onResume();
            pushedTop = pushedBottom = pushedNav = -1;
            applyTabsVisibility();
            pushInsets();
            pushTheme();
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void ensureWebView() {
        if (webView != null || content == null) {
            return;
        }
        final android.content.Context context = content.getContext();
        final int pageBg = org.telegram.ui.ActionBar.Theme.isCurrentThemeDark() ? PAGE_BG : 0xFFFFFFFF;
        // Must run before the first WebView exists in the process.
        if (BuildVars.DEBUG_VERSION || ApplicationLoader.isDevServerBuildStatic()) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        webView = new WebView(context);
        final WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        // The page is served from PAGE_ORIGIN out of RAM; nothing on disk is
        // reachable from it, so file:// access stays off.
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        // Local assets live inside the APK and are always read from it; the URL
        // carries the version code and the cache is dropped once per version, so
        // stale-page protection does not need LOAD_NO_CACHE. That mode also
        // disabled the HTTP cache for the page's remote images and gift cards,
        // which re-fetched them on every open.
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        // Fixed viewport: no re-layout pass from overview/wide-viewport scaling.
        settings.setUseWideViewPort(false);
        settings.setLoadWithOverviewMode(false);
        // Give the renderer high priority so scrolling and the page's animation
        // keep their frame budget while other WebViews (bots, payments) are idle.
        // The policy is lowered again in onPause(), so a parked tab cannot
        // compete with the chats UI for CPU or memory.
        if (Build.VERSION.SDK_INT >= 26) {
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            settings.setSafeBrowsingEnabled(false);
        }
        // No explicit hardware layer: the WebView is already hardware
        // accelerated, and forcing a full-screen layer kept a screen-sized
        // buffer resident and made every invalidate redraw the whole page.
        webView.setBackgroundColor(pageBg);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // Invisible until the page says it has a real frame to show, so its
        // boot skeleton / blank surface never flashes over the native shell.
        webView.setAlpha(0f);
        webView.setVisibility(View.INVISIBLE);
        webView.addJavascriptInterface(new Bridge(), "CatNative");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                try {
                    final android.net.Uri url = request.getUrl();
                    if (url != null && PAGE_ORIGIN.equals(url.getScheme() + "://" + url.getHost())) {
                        String relative = url.getPath();
                        if (relative == null || relative.isEmpty() || "/".equals(relative)) {
                            relative = "/index.html";
                        }
                        if (relative.startsWith("/")) {
                            relative = relative.substring(1);
                        }
                        final byte[] data = PageAssets.get(
                                ApplicationLoader.applicationContext, relative);
                        if (data != null) {
                            final WebResourceResponse response = new WebResourceResponse(
                                    PageAssets.mimeOf(relative), "utf-8",
                                    new ByteArrayInputStream(data));
                            final HashMap<String, String> headers = new HashMap<>();
                            headers.put("Cache-Control", "no-cache");
                            headers.put("Access-Control-Allow-Origin", PAGE_ORIGIN);
                            response.setResponseHeaders(headers);
                            return response;
                        }
                        // A missing file must be a 404, not a fallthrough to the
                        // real network (cat.local does not resolve).
                        return new WebResourceResponse("text/plain", "utf-8",
                                new ByteArrayInputStream(new byte[0]));
                    }
                } catch (Throwable ignored) {
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                android.util.Log.i(DIAG, "pageFinished " + url);
                // Anything evaluated before the document existed was dropped.
                pushedTop = pushedBottom = pushedNav = -1;
                pushedTheme = -1;
                pushedPalette = null;
                pushInsets();
                pushTheme();
                pushConfig();
                pushPerfOverrides();
                pushState();
                pushAvatar();
                // A bundle installed while this load was in flight is picked up
                // now, on a document that is done: reloading mid-load is what
                // left the tab on its placeholder with no page behind it.
                if (pendingInstallReload) {
                    pendingInstallReload = false;
                    webView.loadUrl(PAGE + "?v=" + pageVersion() + "&b=" + System.currentTimeMillis());
                    return;
                }
                AndroidUtilities.runOnUIThread(CatWebFragment.this::probePage, 3000);
            }
        });
        content.addView(webView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        // One-time cache drop per app install: an upgraded APK must never run
        // the previous bundle its cached index.html still references.
        final int pageVersion = pageVersion();
        final android.content.SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        if (prefs.getInt("cat_page_version", 0) != pageVersion) {
            webView.clearCache(true);
            prefs.edit().putInt("cat_page_version", pageVersion).apply();
        }
        // The installed bundle is read before the first load, never during it:
        // its shell names a different script hash, and a swap halfway through
        // parsing asks the renderer for a file the new bundle does not carry.
        CatPageBundle.loadInstalled(ApplicationLoader.applicationContext, () -> {
            if (webView == null) {
                return;
            }
            // A bundle that landed while this read was in flight is already
            // what PageAssets will serve below, so this load IS the reload.
            pendingInstallReload = false;
            // Read the shell and scripts out of the APK (or the installed
            // bundle) before the renderer asks; getAssets() is a disk read and
            // this keeps it off the load path.
            org.telegram.messenger.Utilities.globalQueue.postRunnable(
                    () -> PageAssets.prime(ApplicationLoader.applicationContext));
            webView.loadUrl(PAGE + "?v=" + pageVersion);
            // Safety net for a page that cannot signal (old cached bundle, JS
            // error): show the loaded page instead of leaving the placeholder.
            AndroidUtilities.runOnUIThread(readyFallback, 8000);
        });
        // One update check per open. The manifest is small and the archive is
        // only fetched when its digest differs, so this is cheap.
        CatPageBundle.refresh(ApplicationLoader.applicationContext, this::onBundleInstalled);
    }

    /**
     * A new page bundle landed. Reload into it — but only from a document that
     * has finished loading, and not while a reload is already pending.
     *
     * <p>The reload restarts the page at its current hash, so the route the
     * user is on survives; what it does not survive is being interrupted, so
     * the check ahead of the second reload is the whole point of this method
     * being separate from the callback.
     */
    private void onBundleInstalled() {
        if (webView == null || pendingInstallReload) {
            return;
        }
        PageAssets.install(CatPageBundle.installed());
        if (!pageReady) {
            // The first load has not finished. onPageFinished picks this up,
            // after the document it names is actually there.
            pendingInstallReload = true;
            return;
        }
        webView.loadUrl(PAGE + "?v=" + pageVersion() + "&b=" + System.currentTimeMillis());
    }

    /**
     * Cache key for the page. The version code alone repeats across local debug
     * builds, which would keep a previous bundle alive; the install time makes
     * every APK install its own key.
     */
    private static int pageVersion() {
        try {
            final android.content.pm.PackageInfo info =
                    ApplicationLoader.applicationContext.getPackageManager()
                            .getPackageInfo(ApplicationLoader.applicationContext.getPackageName(), 0);
            return (int) (info.versionCode * 31 + (info.lastUpdateTime / 1000L));
        } catch (Exception e) {
            return SharedConfig.buildVersion();
        }
    }

    /** Temporary: dumps what the page actually holds, into logcat. */
    private void probePage() {
        if (webView == null) {
            return;
        }
        webView.evaluateJavascript(
                "(function(){try{"
                        + "var s=window.CatNative&&window.CatNative.state?window.CatNative.state():'';"
                        + "var st={};try{st=JSON.parse(s||'{}')}catch(e){}"
                        + "var ls='';try{ls=localStorage.getItem('cat.state')||''}catch(e){}"
                        + "return JSON.stringify({len:(s||'').length,authed:!!st.authed,"
                        + "name:st.name||null,id:st.id||0,photo:!!st.photo,"
                        + "apply:typeof window.CatApplyState,"
                        + "bridge:typeof(window.CatNative&&window.CatNative.catCall),"
                        + "result:typeof window.CatResult,lsLen:ls.length,"
                        + "lsErr:(function(){try{localStorage.setItem('cat.diag','1');"
                        + "var v=localStorage.getItem('cat.diag');localStorage.removeItem('cat.diag');"
                        + "return 'ok:'+v}catch(e){return 'ERR:'+e}})(),"
                        + "lsKeys:(function(){try{return Object.keys(localStorage).join(',')}catch(e){return 'ERR'}})(),"
                        + "bootCache:!!window.__catBootCache,"
                        + "perf:document.documentElement.dataset.perf||null,"
                        + "hash:location.hash||'',"
                        + "applyRes:window.__catApplyStateResult||null,"
                        + "body:(document.body.innerText||'').replace(/\\s+/g,' ').slice(0,400)});"
                        + "}catch(e){return 'ERR '+e}})()",
                value -> android.util.Log.i(DIAG, "probe " + value));
    }

    /** Called by the page after its first real frame; swap the placeholder out. */
    private void revealPage() {
        if (webView == null || pageReady) {
            return;
        }
        pageReady = true;
        AndroidUtilities.cancelRunOnUIThread(readyFallback);
        webView.setVisibility(View.VISIBLE);
        webView.animate().alpha(1f).setDuration(180).start();
        if (placeholder != null) {
            final View old = placeholder;
            placeholder = null;
            old.animate().alpha(0f).setDuration(160).withEndAction(() -> {
                if (content != null) {
                    content.removeView(old);
                }
            }).start();
        }
    }

    private void pushInsets() {
        if (webView == null || content == null) {
            return;
        }
        // Where the pager actually put the page: adding the status bar on top of
        // a page that already starts below it counted it twice.
        final int top = Math.max(0, insetTop - content.getTop());
        // The floating main bar lives outside the WebView; reserve its strip so
        // fixed footers end above it. While a sheet is open or the page is on
        // an inner screen the bar slides away, so only the navigation bar is
        // left to clear.
        final int bottom = insetBottom + (tabsBarVisible()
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
        if (content != null) {
            content.setBackgroundColor(dark ? PAGE_BG : 0xFFFFFFFF);
        }
        webView.setBackgroundColor(dark ? PAGE_BG : 0xFFFFFFFF);
        final String palette = buildPalette(dark);
        if (palette.equals(pushedPalette)) {
            return;
        }
        pushedPalette = palette;
        pushedTheme = dark ? 1 : 0;
        webView.evaluateJavascript("window.CatApplyTheme&&CatApplyTheme(" + palette + ")", null);
    }

    /** The page wears the app's own theme, not a fixed Cat palette. */
    private static String buildPalette(boolean dark) {
        try {
            final JSONObject p = new JSONObject();
            p.put("dark", dark);
            p.put("bg", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundWhite)));
            p.put("bgGray", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundGray)));
            p.put("text", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundWhiteBlackText)));
            p.put("subtext", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundWhiteGrayText)));
            p.put("hint", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundWhiteHintText)));
            p.put("fill", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundWhiteInputField)));
            p.put("link", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_windowBackgroundWhiteBlueText)));
            p.put("accent", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_featuredStickers_addButton)));
            p.put("accentText", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_featuredStickers_buttonText)));
            p.put("separator", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_divider)));
            p.put("bar", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_actionBarDefault)));
            p.put("barText", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_actionBarDefaultTitle)));
            p.put("dialog", css(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogBackground)));
            return p.toString();
        } catch (Exception e) {
            return "{\"dark\":" + dark + "}";
        }
    }

    private static String css(int color) {
        return String.format(java.util.Locale.US, "#%06X", color & 0xFFFFFF);
    }

    /** The bar is up only when neither a sheet nor an inner page is asking it away. */
    private boolean tabsBarVisible() {
        return hasMainTabs && !sheetOpen && !tabsHidden;
    }

    /** One place decides the bar's visibility, so sheet and page never fight. */
    private void applyTabsVisibility() {
        if (mainTabsController != null) {
            mainTabsController.setTabsVisible(tabsBarVisible());
        }
    }

    private void setSheetOpen(boolean open) {
        if (sheetOpen == open) {
            return;
        }
        sheetOpen = open;
        applyTabsVisibility();
        pushInsets();
    }

    private void setTabsHidden(boolean hidden) {
        if (tabsHidden == hidden) {
            return;
        }
        tabsHidden = hidden;
        applyTabsVisibility();
        pushInsets();
    }

    /** @return true when a page sheet was open and this call dismissed it. */
    public boolean dismissPageSheet() {
        if (!sheetOpen) {
            return false;
        }
        if (webView != null) {
            webView.evaluateJavascript(
                    "(function(){if(window.CatDismissSheet&&CatDismissSheet())return;"
                            + "var o=document.getElementById('ov');"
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
            // The page hotlinks public assets (gift artwork), which are served by
            // the deployment's public web listener, not by MTProto.
            json.put("webBase", org.telegram.messenger.ApplicationLoader.isDevServerBuildStatic()
                    ? "https://public.dev.cr0.ir" : "https://cr0.ir");
            if (user != null) {
                json.put("id", user.id);
                json.put("name", UserObject.getUserName(user));
                final String username = UserObject.getPublicUsername(user);
                json.put("username", username != null ? username : "");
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
            // The prefetched Tomo wallet, if the loader already answered, so
            // the first paint carries the balance instead of a placeholder.
            final JSONObject wallet = org.telegram.thecat.CatApi.cachedWallet();
            if (wallet != null) {
                // As decimal strings, the form the page's BigInt reads: handed
                // over as a JSON number these nanoton counts pass through the
                // page's JSON.parse, which is a double, and the printed balance
                // drifted from the wallet's own figure.
                final String balance = wallet.optString("balance", "0");
                final String held = wallet.optString("held", "0");
                // The boot path reads walletBalance/walletHeld; the live
                // CatApplyState path maps `held`.
                json.put("walletBalance", balance);
                json.put("walletHeld", held);
                json.put("held", held);
            }
            final JSONObject perf = perfHint();
            if (perf != null) {
                json.put("perf", perf);
            }
            if (avatarData != null) {
                json.put("photo", avatarData);
            }
            stateJson = json.toString();
        } catch (Exception e) {
            android.util.Log.i(DIAG, "pushState failed " + e);
            return;
        }
        android.util.Log.i(DIAG, "pushState len=" + stateJson.length()
                + " user=" + (UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser() != null));
        webView.evaluateJavascript(
                "window.CatApplyState&&CatApplyState(" + stateJson + ")",
                value -> android.util.Log.i(DIAG, "applyState returned " + value));
    }

    /** Real device numbers so the page picks its render tier (perf.ts). */
    private static JSONObject perfHint() {
        try {
            final JSONObject o = new JSONObject();
            o.put("cores", Runtime.getRuntime().availableProcessors());
            final ActivityManager am = (ActivityManager) ApplicationLoader.applicationContext
                    .getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                o.put("memMb", am.getMemoryClass());
                o.put("lowRam", am.isLowRamDevice());
            }
            return o;
        } catch (Exception e) {
            return null;
        }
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
     * Drops the page's frosted-glass surfaces.
     *
     * <p>The page picks its own quality tier from core count and total RAM, which
     * is the wrong question for a WebView: a phone with eight cores and 7 GB can
     * still only give the renderer a slice of that, and {@code full} puts a
     * {@code blur(40px)} backdrop under every sheet and {@code blur(20px)} under
     * every glass surface. Each one is a separate GPU pass over whatever is
     * behind it, so a list scroll re-blurs the whole page every frame.
     *
     * <p>Only the blur goes. Tier {@code lite} would also strip transitions,
     * entry animations and the primary button's shadow, which reads as broken
     * rather than fast. Injected as a stylesheet instead of changing the tier so
     * the page keeps everything else it decided for itself, and so this survives
     * a page update that the server ships independently of the APK.
     */
    private void pushPerfOverrides() {
        if (webView == null) {
            return;
        }
        webView.evaluateJavascript(
                "(function(){"
                        + "var id='cat-perf-override';"
                        + "if(document.getElementById(id))return;"
                        + "var s=document.createElement('style');"
                        + "s.id=id;"
                        + "s.textContent='.glass,header:before,#ov,#sheet,.sheet,"
                        + "#sheet:before,.sheet:before{"
                        + "-webkit-backdrop-filter:none!important;"
                        + "backdrop-filter:none!important}';"
                        + "(document.head||document.documentElement).appendChild(s);"
                        + "})()", null);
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
            final String payload = startApp;
            final TLObject obj = getMessagesController().getUserOrChat(botName);
            if (obj instanceof TLRPC.User) {
                openMiniAppSheet((TLRPC.User) obj, botName, payload);
                return;
            }
            // A game opened from the page may point at a bot this account never
            // talked to, so it is not in the local cache. Resolve it by username
            // first — that is what "the bot starts if it was never started"
            // means: the resolve caches the user and the webview opens.
            final TLRPC.TL_contacts_resolveUsername req = new TLRPC.TL_contacts_resolveUsername();
            req.username = botName;
            getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (response instanceof TLRPC.TL_contacts_resolvedPeer) {
                    final TLRPC.TL_contacts_resolvedPeer resolved = (TLRPC.TL_contacts_resolvedPeer) response;
                    getMessagesController().putUsers(resolved.users, false);
                    getMessagesController().putChats(resolved.chats, false);
                    if (resolved.peer instanceof TLRPC.TL_peerUser) {
                        final TLRPC.User user = getMessagesController().getUser(((TLRPC.TL_peerUser) resolved.peer).user_id);
                        if (user != null) {
                            openMiniAppSheet(user, botName, payload);
                            return;
                        }
                    }
                }
                toastOnPanel("بات پیدا نشد");
            }));
        } catch (Exception e) {
            toastOnPanel("مینی‌اپ باز نشد");
        }
    }

    /** Opens the bot's web app sheet for one mini-app payload. */
    private void openMiniAppSheet(TLRPC.User bot, String botName, String startApp) {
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
            if (Build.VERSION.SDK_INT >= 26) {
                webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            }
            pushedTop = pushedBottom = pushedNav = -1;
            // Another tab may have brought the bar back; this tab's own state
            // decides again on resume.
            applyTabsVisibility();
            pushInsets();
            pushTheme();
            flushMarketUpdates();
        }
        if (getParentActivity() != null) {
            AndroidUtilities.requestAdjustResize(getParentActivity(), classGuid);
        }
    }

    /** Replays parked market events in one evaluation, not one render each. */
    private void flushMarketUpdates() {
        if (webView == null || pendingMarket.isEmpty()) {
            return;
        }
        final StringBuilder js = new StringBuilder();
        for (int a = 0, n = pendingMarket.size(); a < n; a++) {
            js.append("window.CatMarketUpdate&&CatMarketUpdate(")
                    .append(pendingMarket.get(a)).append(");");
        }
        pendingMarket.clear();
        webView.evaluateJavascript(js.toString(), null);
    }

    @Override
    public void onPause() {
        super.onPause();
        // The page keeps its sheet open across a tab switch, but a hidden main
        // bar would leak into the next tab; dismiss the sheet with the page so
        // the bar comes back in step.
        dismissPageSheet();
        // The bar belongs to the tab host: leaving this tab must never leave it
        // hidden for the next one, whatever this page's own route was.
        if (mainTabsController != null) {
            mainTabsController.setTabsVisible(true);
        }
        if (webView != null) {
            webView.onPause();
            // Parked tab: let the system reclaim the renderer under memory
            // pressure instead of keeping a full-priority page alive next to
            // the chats UI.
            if (Build.VERSION.SDK_INT >= 26) {
                webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false);
            }
        }
        if (getParentActivity() != null) {
            AndroidUtilities.removeAdjustResize(getParentActivity(), classGuid);
        }
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        AndroidUtilities.cancelRunOnUIThread(readyFallback);
        placeholder = null;
        pendingMarket.clear();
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

    /** Dark icons in the light theme's status bar, white in the dark one. */
    @Override
    public boolean isLightStatusBar() {
        return !org.telegram.ui.ActionBar.Theme.isCurrentThemeDark();
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        // Never, anywhere in this tab: every horizontal drag belongs to the page
        // itself — its strips scroll and its own gesture walks its history.
        return false;
    }
}
