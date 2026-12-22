/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.telephony.TelephonyManager;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GooglePlayServicesUtil;

import org.json.JSONObject;
import org.telegram.messenger.voip.VideoCapturerDevice;
import org.telegram.thecat.CatNetResolver;
import org.telegram.thecat.TheCatServers;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.IUpdateLayout;
import org.telegram.ui.LauncherIconController;

import java.io.File;
import java.util.Locale;

public class ApplicationLoader extends Application {

    public static ApplicationLoader applicationLoaderInstance;

    @SuppressLint("StaticFieldLeak")
    public static volatile Context applicationContext;
    public static volatile NetworkInfo currentNetworkInfo;
    public static volatile Handler applicationHandler;

    private static ConnectivityManager connectivityManager;
    private static volatile boolean applicationInited = false;
    private static volatile  ConnectivityManager.NetworkCallback networkCallback;
    private static long lastNetworkCheckTypeTime;
    private static int lastKnownNetworkType = -1;

    public static long startTime;

    public static volatile boolean isScreenOn = false;
    public static volatile boolean mainInterfacePaused = true;
    public static volatile boolean mainInterfaceStopped = true;
    public static volatile boolean externalInterfacePaused = true;
    public static volatile boolean mainInterfacePausedStageQueue = true;
    public static boolean canDrawOverlays;
    public static volatile long mainInterfacePausedStageQueueTime;

    private static PushListenerController.IPushListenerServiceProvider pushProvider;
    private static IMapsProvider mapsProvider;
    private static ILocationServiceProvider locationServiceProvider;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
    }

    public static ILocationServiceProvider getLocationServiceProvider() {
        if (locationServiceProvider == null) {
            locationServiceProvider = applicationLoaderInstance.onCreateLocationServiceProvider();
            locationServiceProvider.init(applicationContext);
        }
        return locationServiceProvider;
    }

    protected ILocationServiceProvider onCreateLocationServiceProvider() {
        return new GoogleLocationProvider();
    }

    public static IMapsProvider getMapsProvider() {
        if (mapsProvider == null) {
            mapsProvider = applicationLoaderInstance.onCreateMapsProvider();
        }
        return mapsProvider;
    }

    protected IMapsProvider onCreateMapsProvider() {
        return new GoogleMapsProvider();
    }

    public static PushListenerController.IPushListenerServiceProvider getPushProvider() {
        if (pushProvider == null) {
            pushProvider = applicationLoaderInstance.onCreatePushProvider();
        }
        return pushProvider;
    }

    protected PushListenerController.IPushListenerServiceProvider onCreatePushProvider() {
        return PushListenerController.GooglePushListenerServiceProvider.INSTANCE;
    }

    public static String getApplicationId() {
        return applicationLoaderInstance.onGetApplicationId();
    }

    /**
     * True in the standalone dev-server flavor. A virtual override rather than a
     * BuildConfig boolean read here: the library is minified by its OWN R8 pass
     * that only ever sees this base class, so any field or method constant
     * folded from it bakes in the store value -- which is exactly how the dev
     * flavor once shipped compiled against :30001. Same reasoning as
     * getStoreBillingBridge().
     */
    public boolean isDevServerBuild() {
        return false;
    }

    public static boolean isDevServerBuildStatic() {
        return applicationLoaderInstance != null && applicationLoaderInstance.isDevServerBuild();
    }

    /**
     * Whether this build bills through the project's own Toman checkout instead
     * of a store.
     *
     * <p>Deliberately a separate flag from {@link #isStandalone()}: that one
     * also switches on the self-update path and the SMS-jobs menu, so a store
     * build cannot reuse it just to reach the checkout. The Play build needs
     * exactly one half of standalone — the payment route — without the other.
     *
     * <p>Same R8 constraint as {@link #isDevServerBuild()}: a virtual method
     * overridden by the app module, never a BuildConfig constant read here,
     * because the library's own minification pass would fold it to the base
     * value.
     */
    public boolean usesDirectPayments() {
        return false;
    }

    public static boolean usesDirectPaymentsStatic() {
        return applicationLoaderInstance != null && applicationLoaderInstance.usesDirectPayments();
    }

    protected String onGetApplicationId() {
        return null;
    }

    public static boolean isHuaweiStoreBuild() {
        return applicationLoaderInstance.isHuaweiBuild();
    }

    public static boolean isStandaloneBuild() {
        return applicationLoaderInstance.isStandalone();
    }

    /** True on the Cafe Bazaar flavor (TMessagesProj_AppBazaar). */
    public static boolean isBazaarStoreBuild() {
        return applicationLoaderInstance.isBazaarBuild();
    }

    public static boolean isBetaBuild() {
        return applicationLoaderInstance.isBeta();
    }

    public static boolean isAndroidTestEnvironment() {
        return applicationLoaderInstance.isAndroidTestEnv();
    }

    protected boolean isHuaweiBuild() {
        return false;
    }

    protected boolean isStandalone() {
        return false;
    }

    protected boolean isBazaarBuild() {
        return false;
    }

    /**
     * Store-specific billing bridge, provided by the flavour's loader (the Bazaar
     * module overrides this to return a lazily-created Poolakey bridge). Read by
     * StoreBilling through {@code applicationLoaderInstance}.
     *
     * The getter and StoreBilling are kept by rules in the LIBRARY's
     * proguard-rules.pro — the library's own R8 pass cannot see app-module
     * subclasses and has twice constant-folded unkept variants of this chain to
     * null/false, silently disabling every store purchase. Do not remove those
     * keep rules; isBazaarBuild()/addItemOptions() ship correctly only by
     * accident of bytecode shape, not by protection.
     */
    public org.telegram.messenger.billing.StoreBillingBridge getStoreBillingBridge() {
        return null;
    }

    protected boolean isBeta() {
        return false;
    }

    protected boolean isAndroidTestEnv() {
        return false;
    }

    public static File getFilesDirFixed() {
        for (int a = 0; a < 10; a++) {
            File path = ApplicationLoader.applicationContext.getFilesDir();
            if (path != null) {
                return path;
            }
        }
        try {
            ApplicationInfo info = applicationContext.getApplicationInfo();
            File path = new File(info.dataDir, "files");
            path.mkdirs();
            return path;
        } catch (Exception e) {
            FileLog.e(e);
        }
        return new File("/data/data/org.telegram.messenger/files");
    }

    public static File getFilesDirFixed(String child) {
        try {
            File path = getFilesDirFixed();
            File dir = new File(path, child);
            dir.mkdirs();

            return dir;
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    public static void postInitApplication() {
        if (applicationInited || applicationContext == null) {
            return;
        }
        applicationInited = true;
        NativeLoader.initNativeLibs(ApplicationLoader.applicationContext);

        // Before the first screen is built, so the language default and the
        // payment gate both read a settled answer rather than UNKNOWN. Must run
        // on every launch, not only the first: the answer is cached, but a
        // confirmed one still has to be loaded before anything asks for it.
        try {
            org.telegram.messenger.utils.CatAudienceStore.refreshGuess();
        } catch (Exception e) {
            e.printStackTrace();
        }

        try {
            LocaleController.getInstance(); //TODO improve
        } catch (Exception e) {
            e.printStackTrace();
        }

        try {
            connectivityManager = (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            BroadcastReceiver networkStateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    try {
                        currentNetworkInfo = connectivityManager.getActiveNetworkInfo();
                    } catch (Throwable ignore) {

                    }

                    boolean isSlow = isConnectionSlow();
                    for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                        // Empty slots have nothing to reconnect: touching them
                        // builds a native ConnectionsManager per slot for no
                        // reason, which is real cost on every network flap.
                        if (a != 0 && !UserConfig.getInstance(a).isClientActivated()) {
                            continue;
                        }
                        ConnectionsManager.getInstance(a).checkConnection();
                        FileLoader.getInstance(a).onNetworkChanged(isSlow);
                    }
                    // Address finder: connectivity just changed, so the endpoint
                    // we are pinned to may be the part that died — let catnet
                    // re-probe and re-point if it finds a better one. Debounced
                    // because one handover arrives as several broadcasts.
                    scheduleNetworkStateUpdate();
                }
            };
            IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
            ApplicationLoader.applicationContext.registerReceiver(networkStateReceiver, filter);
        } catch (Exception e) {
            e.printStackTrace();
        }

        try {
            final IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            final BroadcastReceiver mReceiver = new ScreenReceiver();
            applicationContext.registerReceiver(mReceiver, filter);
        } catch (Exception e) {
            e.printStackTrace();
        }

        try {
            PowerManager pm = (PowerManager) ApplicationLoader.applicationContext.getSystemService(Context.POWER_SERVICE);
            isScreenOn = pm.isScreenOn();
            if (BuildVars.LOGS_ENABLED) {
                FileLog.d("screen state = " + isScreenOn);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        SharedConfig.loadConfig();
        SharedPrefsHelper.init(applicationContext);
        // Only slots that actually hold a session get their controllers built.
        // Building all slots used to drag in a MessagesStorage (its own cache4.db
        // plus two dispatch threads) and a native ConnectionsManager for every
        // unused account -- at MAX_ACCOUNT_COUNT 50 that was 178 threads and
        // hundreds of MB on an idle app. A slot is "in use" when its own
        // preferences name an authorized user, which is available straight off
        // disk before any controller exists (currentUser itself is set by the
        // loadConfig below).
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (a != 0 && !UserConfig.isAccountAuthorizedOnDisk(a)) {
                continue;
            }
            UserConfig.getInstance(a).loadConfig();
            MessagesController.getInstance(a);
            if (a == 0) {
                SharedConfig.pushStringStatus = "__FIREBASE_GENERATING_SINCE_" + ConnectionsManager.getInstance(a).getCurrentTime() + "__";
            } else {
                ConnectionsManager.getInstance(a);
            }
            TheCatServers.applyStoredServerToAccount(a);
            TLRPC.User user = UserConfig.getInstance(a).getCurrentUser();
            if (user != null) {
                MessagesController.getInstance(a).putUser(user, true);
                SendMessagesHelper.getInstance(a).checkUnsentMessages();
            }
        }

        // Discover a reachable Cat server endpoint in the background (seed-first).
        TheCatServers.startCatNetResolution();

        ApplicationLoader app = (ApplicationLoader) ApplicationLoader.applicationContext;
        app.initPushServices();
        ApplicationLoader.ensureBackgroundWorkEnabled();
        if (BuildVars.LOGS_ENABLED) {
            FileLog.d("app initied");
        }

        MediaController.getInstance();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (a != 0 && !UserConfig.isAccountAuthorizedOnDisk(a)) {
                continue;
            }
            ContactsController.getInstance(a).checkAppAccount();
            DownloadController.getInstance(a);
        }
        BillingController.getInstance().startConnection();
    }

    public ApplicationLoader() {
        super();
    }

    @Override
    public void onCreate() {
        applicationLoaderInstance = this;
        try {
            applicationContext = getApplicationContext();
        } catch (Throwable ignore) {

        }

        super.onCreate();

        // AndroidUtilities must be initialized before FileLog
        final String helloWorld = AndroidUtilities.getHelloWorld();

        if (BuildVars.LOGS_ENABLED) {
            FileLog.d(helloWorld);
            FileLog.d("app start time = " + (startTime = SystemClock.elapsedRealtime()));
            try {
                final PackageInfo info = ApplicationLoader.applicationContext.getPackageManager().getPackageInfo(ApplicationLoader.applicationContext.getPackageName(), 0);
                final String abi;
                switch (info.versionCode % 10) {
                    case 1:
                    case 2:
                        abi = "store bundled " + Build.CPU_ABI + " " + Build.CPU_ABI2;
                        break;
                    default:
                    case 9:
                        if (ApplicationLoader.isStandaloneBuild()) {
                            abi = "direct " + Build.CPU_ABI + " " + Build.CPU_ABI2;
                        } else {
                            abi = "universal " + Build.CPU_ABI + " " + Build.CPU_ABI2;
                        }
                        break;
                }
                FileLog.d("buildVersion = " + String.format(Locale.US, "v%s (%d[%d]) %s", info.versionName, info.versionCode / 10, info.versionCode % 10, abi));
            } catch (Exception e) {
                FileLog.e(e);
            }
            FileLog.d("device = manufacturer=" + Build.MANUFACTURER + ", device=" + Build.DEVICE + ", model=" + Build.MODEL + ", product=" + Build.PRODUCT);
        }
        if (applicationContext == null) {
            applicationContext = getApplicationContext();
        }

        NativeLoader.initNativeLibs(ApplicationLoader.applicationContext);

        try {
            ConnectionsManager.native_setJava(false);
            // Native tgnet logging is off at compile time unless DEBUG_VERSION
            // is defined (and defining it aborts on DEBUG_FATAL). Turn it on
            // here for debug/log-enabled builds so transport decisions land in
            // logcat under the "tgnet" tag.
            ConnectionsManager.native_setLoggingEnabled(BuildVars.LOGS_ENABLED);
        } catch (UnsatisfiedLinkError error) {
            throw new RuntimeException("can't load native libraries " +  Build.CPU_ABI + " lookup folder " + NativeLoader.getAbiFolder());
        }
        new ForegroundDetector(this) {
            @Override
            public void onActivityStarted(Activity activity) {
                boolean wasInBackground = isBackground();
                super.onActivityStarted(activity);
                if (wasInBackground) {
                    ensureCurrentNetworkGet(true);
                }
                updateSleepTimeout(false);
            }

            @Override
            public void onActivityStopped(Activity activity) {
                super.onActivityStopped(activity);
                if (isBackground()) {
                    updateSleepTimeout(true);
                }
            }
        };
        if (BuildConfig.DEBUG_VERSION) {
            new ANRDetector(FileLog::dumpANR);
        }

        if (BuildVars.LOGS_ENABLED) {
            FileLog.d("load libs time = " + (SystemClock.elapsedRealtime() - startTime));
        }

        applicationHandler = new Handler(applicationContext.getMainLooper());

        AndroidUtilities.runOnUIThread(() -> {
            ApplicationLoader.ensureBackgroundWorkEnabled();
            ApplicationLoader.startPushService();
        });

        LauncherIconController.tryFixLauncherIconIfNeeded();
        ProxyRotationController.init();

        initCanalyze();
    }

    /**
     * Starts canalyze: install/identity analytics and client diagnostics.
     *
     * <p>Called from the base loader, so every flavor gets it — the five app
     * modules only override {@code onGetApplicationId()}, and a per-flavor call
     * would be five places to forget. The app id is the flavor's own package,
     * so the server keeps each store's data separate while the signing key
     * still joins them to one person.
     *
     * <p>Wrapped in a catch-all: an analytics SDK must never be the reason the
     * app fails to start.
     */
    private void initCanalyze() {
        try {
            // BuildVars.CANALYZE_APP_ID, not getApplicationId(): the server
            // matches the registered id, and the Android package name is not
            // it. A mismatch is a 400 the SDK drops silently — which is exactly
            // how the first integration shipped every batch into the void.
            String appId = BuildVars.CANALYZE_APP_ID;
            io.canalyze.sdk.Config.Builder cfg = new io.canalyze.sdk.Config.Builder()
                    .appId(appId)
                    .endpoint(BuildVars.CANALYZE_ENDPOINT)
                    .collectFingerprint(true)
                    .collectDiagnostics(true)
                    .debug(BuildVars.DEBUG_VERSION);
            // Every key the build carries, in order. The SDK tries them until
            // one authenticates, so a rotation never produces a 401.
            for (String key : BuildVars.CANALYZE_APP_KEYS) {
                cfg.appKey(key);
            }
            io.canalyze.sdk.Canalyze.init(this, cfg.build());
            android.util.Log.i("canalyze", "init ok app=" + appId + " keys=" + BuildVars.CANALYZE_APP_KEYS.length);
        } catch (Throwable t) {
            // Log.e as well as FileLog: FileLog is silent in a release build
            // (LOGS_ENABLED is false), and a silent init failure is exactly the
            // state nobody can diagnose. This is one line at startup, not a
            // per-event cost.
            FileLog.e("canalyze init failed", t);
            android.util.Log.e("canalyze", "init failed", t);
        }
    }

    private static final String BACKGROUND_MIGRATION_KEY = "thecatBackgroundV1";
    private static final String BACKGROUND_DISABLE_MIGRATION_KEY = "thecatBackgroundV1Disabled";

    public static boolean isPushServiceEnabled() {
        SharedPreferences preferences = MessagesController.getGlobalNotificationsSettings();
        if (preferences.contains("pushService")) {
            return preferences.getBoolean("pushService", true);
        }
        return MessagesController.getMainSettings(UserConfig.selectedAccount).getBoolean("keepAliveService", BuildVars.FORCE_BACKGROUND_WORK);
    }

    public static void ensureBackgroundWorkEnabled() {
        SharedPreferences global = MessagesController.getGlobalNotificationsSettings();
        if (BuildVars.FORCE_BACKGROUND_WORK) {
            if (!global.getBoolean(BACKGROUND_MIGRATION_KEY, false)) {
                global.edit()
                        .putBoolean("pushService", true)
                        .putBoolean("pushConnection", true)
                        .putBoolean(BACKGROUND_MIGRATION_KEY, true)
                        .apply();
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (!UserConfig.getInstance(a).isClientActivated()) {
                        continue;
                    }
                    SharedPreferences main = MessagesController.getMainSettings(a);
                    main.edit()
                            .putBoolean("keepAliveService", true)
                            .putBoolean("backgroundConnection", true)
                            .apply();
                    MessagesController messagesController = MessagesController.getInstance(a);
                    messagesController.keepAliveService = true;
                    messagesController.backgroundConnection = true;
                    ConnectionsManager.getInstance(a).setPushConnectionEnabled(true);
                }
            }
            return;
        }
        // One-time undo of the earlier force-enable migration above. Runs once
        // (BACKGROUND_DISABLE_MIGRATION_KEY), so a user who later turns
        // Keep-Alive Service back on in settings is never overridden again.
        if (global.getBoolean(BACKGROUND_DISABLE_MIGRATION_KEY, false)) {
            return;
        }
        global.edit()
                .putBoolean("pushService", false)
                .putBoolean("pushConnection", false)
                .putBoolean(BACKGROUND_DISABLE_MIGRATION_KEY, true)
                .apply();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            SharedPreferences main = MessagesController.getMainSettings(a);
            main.edit()
                    .putBoolean("keepAliveService", false)
                    .putBoolean("backgroundConnection", false)
                    .apply();
            MessagesController messagesController = MessagesController.getInstance(a);
            messagesController.keepAliveService = false;
            messagesController.backgroundConnection = false;
            ConnectionsManager.getInstance(a).setPushConnectionEnabled(false);
        }
        startPushService();
    }

    /**
     * Tells the native layer how long an idle connection may live. The native
     * default is the 10-second background value, so without this a visible app
     * suspends every socket after ten idle seconds and the connection looks
     * like it keeps dropping.
     */
    private static void updateSleepTimeout(boolean background) {
        final int value = background ? 10000 : 60 * 60 * 1000;
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            ConnectionsManager.native_setSleepTimeout(a, value);
        }
    }

    public static void startPushService() {
        if (applicationContext == null) {
            return;
        }
        if (isPushServiceEnabled()) {
            try {
                Intent intent = new Intent(applicationContext, NotificationsService.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    applicationContext.startForegroundService(intent);
                } else {
                    applicationContext.startService(intent);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        } else {
            try {
                applicationContext.stopService(new Intent(applicationContext, NotificationsService.class));
            } catch (Throwable ignore) {

            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            LocaleController.getInstance().onDeviceConfigurationChange(newConfig);
            AndroidUtilities.checkDisplaySize(applicationContext, newConfig);
            VideoCapturerDevice.checkScreenCapturerSize();
            AndroidUtilities.resetTabletFlag();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void initPushServices() {
        AndroidUtilities.runOnUIThread(() -> {
            if (getPushProvider().hasServices()) {
                getPushProvider().onRequestPushToken();
            } else {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("No valid " + getPushProvider().getLogTitle() + " APK found.");
                }
                SharedConfig.pushStringStatus = "__NO_GOOGLE_PLAY_SERVICES__";
                PushListenerController.sendRegistrationToServer(getPushProvider().getPushType(), null);
            }
        }, 1000);
    }

    private boolean checkPlayServices() {
        try {
            int resultCode = GooglePlayServicesUtil.isGooglePlayServicesAvailable(this);
            return resultCode == ConnectionResult.SUCCESS;
        } catch (Exception e) {
            FileLog.e(e);
        }
        return true;
    }

    private static long lastNetworkCheck = -1;
    // Coalesces the platform's connectivity chatter (an antenna drop arrives as
    // available + lost + capabilities events, often more than once) into one
    // state check after the link settles. Without the debounce a Wi-Fi to
    // mobile handover would delete the catnet cache and run a 12 s probe two or
    // three times in a row.
    private static final Runnable networkStateUpdate = () -> {
        boolean online = isNetworkOnline();
        boolean changed = CatNetResolver.getInstance().onNetworkChanged(online, activeNetworkIdentity());
        if (online && changed) {
            TheCatServers.refreshCatNetResolution();
        }
    };

    private static void scheduleNetworkStateUpdate() {
        Utilities.globalQueue.cancelRunnable(networkStateUpdate);
        Utilities.globalQueue.postRunnable(networkStateUpdate, 1500);
    }

    // Last transport/INTERNET signature seen by the default-network callback.
    // Bandwidth, signal-strength and validation changes must not count as a
    // network switch, or a busy (or flaky) radio would keep resetting the
    // debounce and the resolver's backoff.
    private static long lastNetworkSignature = -1;

    private static long networkSignature(NetworkCapabilities caps) {
        long signature = 0;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) signature |= 1;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) signature |= 2;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) signature |= 4;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) signature |= 8;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) signature |= 16;
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) signature |= 32;
        // NET_CAPABILITY_VALIDATED is deliberately not part of the signature:
        // on networks where the validation endpoint is blocked it can flip back
        // and forth while the link itself is unchanged, and every flip would
        // otherwise look like a new network and trigger another probe.
        return signature;
    }

    // A stable value for "which link is this". The Network instance changes on
    // every reconnect, which is exactly the event catnet cares about: a
    // re-attached antenna is a new link even when the transport type is the
    // same. Paired with the capability signature so a VPN coming up over the
    // same base network also counts.
    private static long activeNetworkIdentity() {
        try {
            if (connectivityManager == null) {
                connectivityManager = (ConnectivityManager) applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            }
            if (connectivityManager == null) {
                return 0;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network network = connectivityManager.getActiveNetwork();
                if (network == null) {
                    return 0;
                }
                NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(network);
                long signature = caps != null ? networkSignature(caps) : 0;
                return ((long) network.hashCode() << 16) ^ signature;
            }
            NetworkInfo info = connectivityManager.getActiveNetworkInfo();
            return info == null ? 0 : (((long) info.getType() << 8) ^ info.getSubtype());
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void ensureCurrentNetworkGet() {
        final long now = System.currentTimeMillis();
        ensureCurrentNetworkGet(now - lastNetworkCheck > 5000);
        lastNetworkCheck = now;
    }

    private static void ensureCurrentNetworkGet(boolean force) {
        if (force || currentNetworkInfo == null) {
            try {
                if (connectivityManager == null) {
                    connectivityManager = (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
                }
                currentNetworkInfo = connectivityManager.getActiveNetworkInfo();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    if (networkCallback == null) {
                        networkCallback = new ConnectivityManager.NetworkCallback() {
                            @Override
                            public void onAvailable(@NonNull Network network) {
                                lastKnownNetworkType = -1;
                                scheduleNetworkStateUpdate();
                            }

                            @Override
                            public void onLost(@NonNull Network network) {
                                lastKnownNetworkType = -1;
                                scheduleNetworkStateUpdate();
                            }

                            @Override
                            public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
                                lastKnownNetworkType = -1;
                                long signature = networkSignature(networkCapabilities);
                                if (signature != lastNetworkSignature) {
                                    lastNetworkSignature = signature;
                                    scheduleNetworkStateUpdate();
                                }
                            }
                        };
                        connectivityManager.registerDefaultNetworkCallback(networkCallback);
                    }
                }
            } catch (Throwable ignore) {

            }
        }
    }

    public static boolean isRoaming() {
        try {
            ensureCurrentNetworkGet(false);
            return currentNetworkInfo != null && currentNetworkInfo.isRoaming();
        } catch (Exception e) {
            FileLog.e(e);
        }
        return false;
    }

    public static boolean isConnectedOrConnectingToWiFi() {
        try {
            ensureCurrentNetworkGet(false);
            if (currentNetworkInfo != null && (currentNetworkInfo.getType() == ConnectivityManager.TYPE_WIFI || currentNetworkInfo.getType() == ConnectivityManager.TYPE_ETHERNET)) {
                NetworkInfo.State state = currentNetworkInfo.getState();
                if (state == NetworkInfo.State.CONNECTED || state == NetworkInfo.State.CONNECTING || state == NetworkInfo.State.SUSPENDED) {
                    return true;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return false;
    }

    public static boolean isConnectedToWiFi() {
        try {
            ensureCurrentNetworkGet(false);
            if (currentNetworkInfo != null && (currentNetworkInfo.getType() == ConnectivityManager.TYPE_WIFI || currentNetworkInfo.getType() == ConnectivityManager.TYPE_ETHERNET) && currentNetworkInfo.getState() == NetworkInfo.State.CONNECTED) {
                return true;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return false;
    }

    public static boolean isConnectionSlow() {
        try {
            ensureCurrentNetworkGet(false);
            if (currentNetworkInfo != null && currentNetworkInfo.getType() == ConnectivityManager.TYPE_MOBILE) {
                switch (currentNetworkInfo.getSubtype()) {
                    case TelephonyManager.NETWORK_TYPE_1xRTT:
                    case TelephonyManager.NETWORK_TYPE_CDMA:
                    case TelephonyManager.NETWORK_TYPE_EDGE:
                    case TelephonyManager.NETWORK_TYPE_GPRS:
                    case TelephonyManager.NETWORK_TYPE_IDEN:
                        return true;
                }
            }
        } catch (Throwable ignore) {

        }
        return false;
    }

    public static int getAutodownloadNetworkType() {
        try {
            ensureCurrentNetworkGet(false);
            if (currentNetworkInfo == null) {
                return StatsController.TYPE_MOBILE;
            }
            if (currentNetworkInfo.getType() == ConnectivityManager.TYPE_WIFI || currentNetworkInfo.getType() == ConnectivityManager.TYPE_ETHERNET) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && (lastKnownNetworkType == StatsController.TYPE_MOBILE || lastKnownNetworkType == StatsController.TYPE_WIFI) && System.currentTimeMillis() - lastNetworkCheckTypeTime < 5000) {
                    return lastKnownNetworkType;
                }
                if (connectivityManager.isActiveNetworkMetered()) {
                    lastKnownNetworkType = StatsController.TYPE_MOBILE;
                } else {
                    lastKnownNetworkType = StatsController.TYPE_WIFI;
                }
                lastNetworkCheckTypeTime = System.currentTimeMillis();
                return lastKnownNetworkType;
            }
            if (currentNetworkInfo.isRoaming()) {
                return StatsController.TYPE_ROAMING;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return StatsController.TYPE_MOBILE;
    }

    public static int getCurrentNetworkType() {
        if (isConnectedOrConnectingToWiFi()) {
            return StatsController.TYPE_WIFI;
        } else if (isRoaming()) {
            return StatsController.TYPE_ROAMING;
        } else {
            return StatsController.TYPE_MOBILE;
        }
    }

    public static boolean isNetworkOnlineFast() {
        try {
            ensureCurrentNetworkGet(false);
            if (currentNetworkInfo == null) {
                return true;
            }
            if (currentNetworkInfo.isConnectedOrConnecting() || currentNetworkInfo.isAvailable()) {
                return true;
            }

            NetworkInfo netInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);
            if (netInfo != null && netInfo.isConnectedOrConnecting()) {
                return true;
            } else {
                netInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
                if (netInfo != null && netInfo.isConnectedOrConnecting()) {
                    return true;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
            return true;
        }
        return false;
    }

    public static boolean isNetworkOnlineRealtime() {
        try {
            ConnectivityManager connectivityManager = (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo netInfo = connectivityManager.getActiveNetworkInfo();
            if (netInfo != null && (netInfo.isConnectedOrConnecting() || netInfo.isAvailable())) {
                return true;
            }

            netInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_MOBILE);

            if (netInfo != null && netInfo.isConnectedOrConnecting()) {
                return true;
            } else {
                netInfo = connectivityManager.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
                if (netInfo != null && netInfo.isConnectedOrConnecting()) {
                    return true;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
            return true;
        }
        return false;
    }

    public static boolean isNetworkOnline() {
        boolean result = isNetworkOnlineRealtime();
        if (BuildVars.DEBUG_PRIVATE_VERSION) {
            boolean result2 = isNetworkOnlineFast();
            if (result != result2) {
                FileLog.d("network online mismatch");
            }
        }
        return result;
    }

    public static void startAppCenter(Activity context) {
        applicationLoaderInstance.startAppCenterInternal(context);
    }

    public static void checkForUpdates() {
        applicationLoaderInstance.checkForUpdatesInternal();
    }

    public static void appCenterLog(Throwable e) {
        applicationLoaderInstance.appCenterLogInternal(e);
    }

    protected void appCenterLogInternal(Throwable e) {

    }

    protected void checkForUpdatesInternal() {

    }

    protected void startAppCenterInternal(Activity context) {

    }

    public static void logDualCamera(boolean success, boolean vendor) {
        applicationLoaderInstance.logDualCameraInternal(success, vendor);
    }

    protected void logDualCameraInternal(boolean success, boolean vendor) {

    }

    public boolean checkApkInstallPermissions(final Context context) {
        return false;
    }

    public boolean openApkInstall(Activity activity, TLRPC.Document document) {
        return false;
    }

    public boolean showUpdateAppPopup(Context context, TLRPC.TL_help_appUpdate update, int account) {
        return false;
    }

    public boolean showCustomUpdateAppPopup(Context context, BetaUpdate update, int account) {
        return false;
    }

    public IUpdateLayout takeUpdateLayout(Activity activity, ViewGroup sideMenuContainer) {
        return null;
    }

    public TLRPC.Update parseTLUpdate(int constructor) {
        return null;
    }

    public void processUpdate(int currentAccount, TLRPC.Update update) {

    }

    public boolean onSuggestionFill(String suggestion, CharSequence[] output, boolean[] closeable) {
        return false;
    }

    public boolean onSuggestionClick(String suggestion) {
        return false;
    }

    public void addItemOptions(ItemOptions itemOptions) {

    }

    public boolean checkRequestPermissionResult(int requestCode, String[] permissions, int[] grantResults) {
        return false;
    }

    public boolean consumePush(int account, JSONObject json) {
        return false;
    }

    public void onResume() {

    }

    public boolean onPause() {
        return false;
    }

    public BaseFragment openSettings(int n) {
        return null;
    }

    public boolean isCustomUpdate() {
        return false;
    }
    public void downloadUpdate() {}
    public void cancelDownloadingUpdate() {}
    public boolean isDownloadingUpdate() {
        return false;
    }
    public float getDownloadingUpdateProgress() {
        return 0.0f;
    }
    public void checkUpdate(boolean force, Runnable whenDone) {}
    public BetaUpdate getUpdate() {
        return null;
    }
    public File getDownloadedUpdateFile() {
        return null;
    }
}
