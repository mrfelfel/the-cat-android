package org.telegram.thecat;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import android.text.TextUtils;

import android.graphics.Bitmap;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

import org.telegram.messenger.AndroidUtilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public class TheCatServers {

    private static final String PREFS_NAME = "thecat_servers";
    private static final String KEY_CUSTOM_SERVERS = "custom_servers";
    private static final String KEY_ACCOUNT_SERVER = "account_server_";
    // Built-in servers are rebuilt from compile-time constants by
    // thecatServer(), so unlike custom ones they have no
    // KEY_CUSTOM_SERVERS entry to write a refreshed name/description/logo
    // back into. This holds those cosmetic overrides, keyed by server id.
    private static final String KEY_BUILTIN_IDENTITY = "builtin_identity";

    public static final String ID_THECAT = "thecat";
    // Legacy marker only: pre-single-server builds bound Telegram-network accounts
    // to this id. Nothing resolves it; applyStoredServerToAccount logs such
    // accounts out at startup.
    public static final String ID_TELEGRAM  = "telegram";

    // Fired whenever the stored custom-server list changes (add/update/remove,
    // from ANY code path -- including one triggered from outside the
    // currently-visible UI, e.g. an thecat://addserver link opened while
    // ServerSelectFragment already happens to be showing). Any UI presenting
    // that list should register here instead of only refreshing from its own
    // local "just saved" callback, or it goes stale until the user leaves the
    // fragment and comes back. Always delivered on the UI thread.
    private static final CopyOnWriteArrayList<Runnable> customServersChangedListeners = new CopyOnWriteArrayList<>();

    public static void addCustomServersChangedListener(Runnable listener) {
        customServersChangedListeners.add(listener);
    }

    public static void removeCustomServersChangedListener(Runnable listener) {
        customServersChangedListeners.remove(listener);
    }

    private static final String DEFAULT_HOST = "62.220.127.238";
    private static final int    DEFAULT_PORT = 30001;

    // The dev flavor (applicationId com.thecat.messenger.dev) ships exactly one
    // server -- this one -- and no switch. It shares production's RSA key; only
    // the port differs, so a key mismatch can't be what separates the two.
    private static final int    DEV_FLAVOR_PORT = 30098;

    /**
     * True in the dev flavor, false in the store build. Deliberately NOT a
     * compile-time constant: the library's R8 pass cannot see the app-module
     * subclass that overrides it and would bake this to `false`, which is how
     * the dev APK first shipped compiled against :30001.
     */
    static boolean isDevFlavorBuild() {
        return ApplicationLoader.isDevServerBuildStatic();
    }

    // The Cat's own production server RSA key.
    static final String THECAT_RSA_KEY =
        "-----BEGIN RSA PUBLIC KEY-----\n" +
        "MIIBCgKCAQEA2LnOaBr+GoK84cDv4c0h3cLZ2EAJsnI+syy7L7VdFV9JkHQ3ODA8\n" +
        "ydSND5DfmDp7ZMG5AQWu+ca9jrRNqgiHtmTdLcZfLM/2XXEqYznNfikpmelv0qA3\n" +
        "UvNdDTD24PVwXpMwe86j+On45NgZcvS464DUGcM2wPDY0zOIFInVL+R3u+XmIJ8E\n" +
        "FxdZxR+4ktDx6Pb+OoxmpH4Y9KHbLNwQ7MmFSW9Luw7z02D2ySD3edQIrdeXI6pW\n" +
        "aNOZhRIKfL94qJbdG0+7fUp0M7d2WjKKoyZ2Vb1Yt6BDUqr+pG/6/lJOL4p4EKEg\n" +
        "MwitjfUc+a9fPtKx25osD33c0L5889yVkQIDAQAB\n" +
        "-----END RSA PUBLIC KEY-----";
    // fingerprint == 0 -> native layer derives it from the PEM (see ConnectionsManager::applyServerConfig).
    static final long THECAT_RSA_FINGERPRINT = 0;

    // --- Built-in servers ---

    public static TheCatServer thecatServer() {
        TheCatServer s = new TheCatServer();
        s.id                 = ID_THECAT;
        s.name               = isDevFlavorBuild() ? "TheCat DEV" : org.telegram.thecat.Brand.name();
        s.description        = (isDevFlavorBuild() ? "Development server." : "TheCat default server.");
        s.host               = DEFAULT_HOST;
        s.port               = isDevFlavorBuild() ? DEV_FLAVOR_PORT : DEFAULT_PORT;
        s.isOfficial         = true;
        s.multiDc            = false;
        s.mainDcId           = 2;
        s.rsaPublicKey       = THECAT_RSA_KEY;
        s.rsaKeyFingerprint  = THECAT_RSA_FINGERPRINT;
        // Whatever the operator has since set on the server itself wins over
        // the shipped defaults -- see refreshServersInfo(). Only name,
        // description and logo: host/port/key above stay compiled-in.
        applyBuiltinIdentity(s);
        if (isDevFlavorBuild()) {
            // The identity overlay is fed by whatever the server advertises in
            // help.getConfig, which for the dev host is still the production
            // name. In this build the flavor label has to win, or the account
            // list and the "switch account" dialog would both read "TheCat".
            s.name = "TheCat DEV";
            s.description = "Development server.";
        }
        return s;
    }

    // --- Server list ---

    /**
     * The list of servers shown to users when picking where to sign in. The
     * official Telegram network is not offered at all: this app ships as a
     * self-contained single-server client whose backend is the Cat server.
     * Accounts still bound to Telegram from an older build are logged out at
     * startup (see applyStoredServerToAccount).
     */
    public static List<TheCatServer> listServers() {
        List<TheCatServer> result = new ArrayList<>();
        result.add(thecatServer());
        result.addAll(loadCustomServers());
        return result;
    }

    public static TheCatServer getServerById(String id) {
        if (id == null) return null;
        // The official Telegram network is deliberately not resolvable: this app
        // ships as a self-contained single-server client. Accounts still bound
        // to ID_TELEGRAM from an older build are logged out at startup (see
        // applyStoredServerToAccount).
        for (TheCatServer s : listServers()) {
            if (id.equals(s.id)) return s;
        }
        return null;
    }

    // --- Custom server persistence ---

    public static List<TheCatServer> loadCustomServers() {
        List<TheCatServer> result = new ArrayList<>();
        try {
            String json = getPrefs().getString(KEY_CUSTOM_SERVERS, "[]");
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                result.add(TheCatServer.fromJson(array.getJSONObject(i)));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    private static void saveCustomServers(List<TheCatServer> customs) {
        try {
            JSONArray array = new JSONArray();
            for (TheCatServer s : customs) {
                array.put(s.toJson());
            }
            getPrefs().edit().putString(KEY_CUSTOM_SERVERS, array.toString()).apply();
        } catch (Exception e) {
            FileLog.e(e);
            return;
        }
        // Single choke point every addCustomServer/updateCustomServer/
        // removeCustomServer writes through, so notifying here (rather than
        // separately in each of those three) can never drift out of sync
        // with a future fourth mutator.
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable listener : customServersChangedListeners) {
                listener.run();
            }
        });
    }

    public static void addCustomServer(TheCatServer server) {
        if (server.id == null || server.id.isEmpty()) {
            server.id = UUID.randomUUID().toString();
        }
        server.isOfficial = false;
        List<TheCatServer> customs = loadCustomServers();
        customs.add(server);
        saveCustomServers(customs);
    }

    public static void updateCustomServer(TheCatServer updated) {
        List<TheCatServer> customs = loadCustomServers();
        for (int i = 0; i < customs.size(); i++) {
            if (updated.id.equals(customs.get(i).id)) {
                customs.set(i, updated);
                saveCustomServers(customs);
                return;
            }
        }
    }

    public static void removeCustomServer(String id) {
        List<TheCatServer> customs = loadCustomServers();
        for (int i = 0; i < customs.size(); i++) {
            if (id.equals(customs.get(i).id)) {
                customs.remove(i);
                saveCustomServers(customs);
                return;
            }
        }
    }

    // --- Account - server binding ---

    public static String getServerIdForAccount(int accountNum) {
        return getPrefs().getString(KEY_ACCOUNT_SERVER + accountNum, null);
    }

    public static void setServerForAccount(String serverId, int accountNum) {
        getPrefs().edit().putString(KEY_ACCOUNT_SERVER + accountNum, serverId).apply();
    }

    public static TheCatServer getServerForAccount(int accountNum) {
        return getServerById(getServerIdForAccount(accountNum));
    }

    public static boolean hasServerForAccount(int accountNum) {
        return getServerIdForAccount(accountNum) != null;
    }

    /**
     * Clears the account-slot -> server-id mapping. Must be called on logout:
     * account slots are freed and reused by whatever account logs in next
     * (see UserConfig / ProfileActivity's "Add another account" free-slot
     * scan), but this mapping is keyed by slot number, not by user identity.
     * Without clearing it here, a newly-activated account inheriting a
     * previously-used slot would silently inherit the PREVIOUS occupant's
     * server assignment (wrong category in the account list, wrong DC/RSA
     * key applied) until the user happens to pick a server again.
     */
    public static void clearServerForAccount(int accountNum) {
        getPrefs().edit().remove(KEY_ACCOUNT_SERVER + accountNum).apply();
    }

    /**
     * Whether the account's current server exposes Premium / Stars / Business
     * features. The server is trusted based on its own appConfig
     * contract — help.getAppConfig `premium_purchase_blocked` / `stars_purchase_blocked`
     * (MessagesController.premiumLocked / starsLocked, refreshed on every appConfig
     * fetch) — the same signal the desktop client relies on via session->premiumPossible(),
     * which has no separate per-server allowlist. A server that doesn't implement these
     * features server-side is expected to send the blocked flags (as the old
     * thecat-server did); one that does (gramsrv) is not unconditionally hidden here
     * just for not being a hardcoded preset.
     */
    public static boolean serverSupportsPremium(int accountNum) {
        TheCatServer s = getServerForAccount(accountNum);
        if (s == null) {
            return false;
        }
        MessagesController mc = MessagesController.getInstance(accountNum);
        return !mc.premiumLocked || !mc.starsLocked;
    }

    /**
     * Whether the account's current server uses email as the account identity
     * instead of a real phone number (help.getAppConfig `email_signup_enabled`,
     * MessagesController.emailSignupEnabled, refreshed on every appConfig
     * fetch — same mechanism as serverSupportsPremium above). Such a server has
     * no real SMS delivery, so changing to an arbitrary phone number is
     * server-side forbidden; used to pre-empt that with a clear client-side
     * message instead of a confusing RPC error.
     */
    public static boolean serverHasEmailSignup(int accountNum) {
        return MessagesController.getInstance(accountNum).emailSignupEnabled;
    }

    /**
     * True when two account slots target the same server. Used so the duplicate
     * login check (same phone / same user id) only triggers within one server —
     * the same phone number on a different server is a different account.
     * Matches by server id, or by resolved endpoint (host:port + Telegram flag)
     * so two profiles pointing at the same machine are still treated as one.
     */
    public static boolean sameAccountServer(int accountA, int accountB) {
        String idA = getServerIdForAccount(accountA);
        String idB = getServerIdForAccount(accountB);
        if (java.util.Objects.equals(idA, idB)) {
            return true;
        }
        TheCatServer sa = getServerById(idA);
        TheCatServer sb = getServerById(idB);
        if (sa == null || sb == null) {
            return false;
        }
        return sa.port == sb.port
                && sa.host != null && sa.host.equals(sb.host);
    }

    // --- DC application ---

    /**
     * Applies the selected server to the given account, atomically on the network
     * thread. Mirrors desktop ApplyServerToDcOptions + RestoreServerToAccount:
     * map DC 1-5 all to one host:port, lock, server RSA key.
     *
     * resetKeys=true clears auth keys (user picked a NEW server -> force re-handshake);
     * resetKeys=false keeps them (startup restore -> reuse the existing session).
     */
    public static void applyServerToAccount(TheCatServer server, int accountNum) {
        applyServerToAccount(server, accountNum, true);
    }

    public static void applyServerToAccount(TheCatServer server, int accountNum, boolean resetKeys) {
        if (server == null) return;
        final String key;
        final long fingerprint;
        if (server.rsaPublicKey != null && !server.rsaPublicKey.isEmpty()) {
            // Custom server with its own RSA key. Pass fingerprint 0 so the native
            // layer derives it from the PEM (we can't compute it in Java).
            key = server.rsaPublicKey;
            fingerprint = (server.rsaKeyFingerprint != 0) ? server.rsaKeyFingerprint : 0;
        } else {
            // No key provided -> shared default thecat key (fingerprint known).
            key = THECAT_RSA_KEY;
            fingerprint = THECAT_RSA_FINGERPRINT;
        }
        int mainDc = server.mainDcId > 0 ? server.mainDcId : 1;
        // For the builtin production server, prefer the catnet-resolved reachable
        // endpoint over the hardcoded seed, so a blocked seed still connects. Dev
        // and custom servers are not in the catnet registry -> use their own address.
        String host = server.host;
        int port = server.port;
        String secretHex = null;
        if (DEFAULT_HOST.equals(server.host) && server.port == DEFAULT_PORT) {
            CatNetResolver r = CatNetResolver.getInstance();
            if (r.hasResolved()) {
                host = r.getResolvedHost();
                port = r.getResolvedPort();
                secretHex = r.getResolvedSecretHex();
            }
        }
        FileLog.d("TheCatServers: applyServer account=" + accountNum + " -> " + host + ":" + port
                + (secretHex != null ? " secret=" + (secretHex.length() / 2) + "B" : " no-secret")
                + " (server=" + server.host + ":" + server.port + ")"
                + " resolver[hasResolved=" + CatNetResolver.getInstance().hasResolved()
                + " transport=" + CatNetResolver.getInstance().getTransportLabel() + "]");
        ConnectionsManager.native_applyServerConfig(
                accountNum,
                host,
                port,
                false,
                mainDc,
                key,
                fingerprint,
                resetKeys,
                !isDevFlavorBuild(),
                secretHex != null ? secretHex : "");
    }

    /**
     * Called from ApplicationLoader after each account's ConnectionsManager is
     * initialized, to restore the previously selected server config. Does NOT
     * reset auth keys so an already-authorized session keeps working.
     *
     * A legacy account still bound to the official Telegram network has no
     * server in this single-server build: it is logged out on the spot instead
     * of being silently kept alive.
     */
    public static void applyStoredServerToAccount(int accountNum) {
        String storedId = getServerIdForAccount(accountNum);
        if (ID_TELEGRAM.equals(storedId)) {
            clearServerForAccount(accountNum);
            if (UserConfig.getInstance(accountNum).isClientActivated()) {
                MessagesController.getInstance(accountNum).performLogout(0);
            }
            return;
        }
        TheCatServer server = (storedId != null) ? getServerById(storedId) : null;
        if (server == null && storedId == null) {
            // Never bound (fresh install or a pre-binding account): fall back to
            // the built-in server so the native layer always gets applyServerConfig
            // instead of being left on whatever addresses it booted with. A non-null
            // id that no longer resolves is a deleted custom server whose saved
            // endpoint keeps working as-is.
            server = thecatServer();
        }
        if (server != null) {
            applyServerToAccount(server, accountNum, false);
        }
    }

    /**
     * Kick off catnet discovery of a reachable Cat server endpoint. When it finds a
     * new one (e.g. the seed is blocked), re-applies the server to every account so
     * live connections re-point. No-op for dev (its server is not in the catnet
     * registry). Seed-first and safe to call always.
     */
    public static void startCatNetResolution() {
        // Address discovery is an enhancement, never a prerequisite: the
        // compiled-in seed below is a working server on its own. Anything that
        // throws in here — a preferences failure, the native library, thread
        // creation — would otherwise propagate into ApplicationLoader and kill
        // startup, which is exactly what "cat stopped on open" looks like.
        try {
            TheCatServer s = thecatServer();
            if (s == null || !DEFAULT_HOST.equals(s.host) || s.port != DEFAULT_PORT) {
                return;
            }
            CatNetResolver.getInstance().start(DEFAULT_HOST, DEFAULT_PORT, TheCatServers::reapplyAllAccounts);
        } catch (Throwable t) {
            FileLog.d("TheCatServers: catnet start skipped: " + t);
        }
    }

    /**
     * Re-runs the discovery above on demand — the Cat's replacement for stock
     * Telegram's DNS address book: called when the connection stalls long enough
     * for native to ask for a new endpoint, and when connectivity returns. Unlike
     * the startup pass this discards the cached registry document first, so a
     * dead endpoint is replaced immediately instead of at cache expiry. Throttled
     * and single-flight inside the resolver; safe from any thread.
     */
    public static void refreshCatNetResolution() {
        try {
            TheCatServer s = thecatServer();
            if (s == null || !DEFAULT_HOST.equals(s.host) || s.port != DEFAULT_PORT) {
                return;
            }
            CatNetResolver.getInstance().refresh(DEFAULT_HOST, DEFAULT_PORT, TheCatServers::reapplyAllAccounts);
        } catch (Throwable t) {
            // Called from a broadcast receiver and from the connection-stall
            // path; a failure to re-discover must not take down either.
            FileLog.d("TheCatServers: catnet refresh skipped: " + t);
        }
    }

    private static void reapplyAllAccounts() {
        // Only accounts that are actually signed in. Applying to every slot
        // wakes a ConnectionsManager per slot, and each one opens its own
        // socket: through the relay that is MAX_ACCOUNT_COUNT simultaneous WS
        // sessions for one user, which the server and the device both treat as
        // a flood.
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            applyStoredServerToAccount(a);
        }
    }

    // --- Helpers ---

    private static SharedPreferences getPrefs() {
        return ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Every activated account whose current server resolves to serverId --
     * used to warn before deleting a custom server that doing so will orphan
     * those accounts (see ServerInfoFragment.confirmDelete), since nothing
     * else keeps an account pointed at a server that no longer exists in the
     * list from silently breaking.
     */
    public static List<Integer> accountsUsingServer(String serverId) {
        List<Integer> result = new ArrayList<>();
        if (TextUtils.isEmpty(serverId)) {
            return result;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()
                    && serverId.equals(getServerIdForAccount(a))) {
                result.add(a);
            }
        }
        return result;
    }

    /**
     * Self-hosted invite/username link routing (thecat scheme). Finds an activated
     * account that owns the given link host, i.e. whose me_url_prefix host
     * (MessagesController.linkPrefix) equals {@code host} AND whose server explicitly
     * advertises thecat=true in help.getAppConfig (so the official Telegram network
     * and other forks on a shared host are excluded). Prefers the currently
     * selected account when it matches. Returns the account index, or -1 if none.
     * Mirrors the desktop TheCatHostForUrl / TheCatAccountHost.
     */
    public static int findTheCatAccountForHost(String host) {
        if (TextUtils.isEmpty(host)) {
            return -1;
        }
        host = host.toLowerCase();
        // Prefer the active account so a link is opened on the account the user is on.
        int selected = UserConfig.selectedAccount;
        if (accountOwnsHost(selected, host)) {
            return selected;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (a != selected && accountOwnsHost(a, host)) {
                return a;
            }
        }
        return -1;
    }

    private static boolean accountOwnsHost(int accountNum, String host) {
        if (!UserConfig.getInstance(accountNum).isClientActivated()) {
            return false;
        }
        MessagesController controller = MessagesController.getInstance(accountNum);
        // Primary: the host matches this account's me_url_prefix (link prefix).
        String prefix = controller.linkPrefix;
        if (prefix != null && host.equalsIgnoreCase(prefix)) {
            return true;
        }
        // Fallback: the host matches the account's actual server endpoint host. Covers
        // thecat://<server-ip-or-domain>/... even before me_url_prefix / the appConfig
        // thecat marker have been refetched (e.g. after the admin changed the prefix).
        TheCatServer server = getServerForAccount(accountNum);
        if (server != null && server.host != null && host.equalsIgnoreCase(server.host)) {
            return true;
        }
        return false;
    }

    /**
     * Display name of the server an account is on, or null if unknown. Used for
     * the main app header so it shows the current server instead of "Telegram".
     */
    public static String serverNameForAccount(int accountNum) {
        TheCatServer s = getServerForAccount(accountNum);
        return (s != null) ? s.name : null;
    }

    // --- Account limits (mirrors desktop: premium cap is Telegram-only) ---

    /** First unused account slot (any server), or -1 if all slots are taken. */
    public static int firstFreeAccountSlot() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                return a;
            }
        }
        return -1;
    }

    public static class ServerInfoFetchResult {
        public final String rsaPublicKeyPem;
        public final int dcId;
        // name/description/hasIcon are admin-edited on the server (Server
        // Settings' identity section) and optional -- empty/false means the
        // operator hasn't set them, not that the server failed to answer.
        public final String name;
        public final String description;
        public final boolean hasIcon;

        public ServerInfoFetchResult(String rsaPublicKeyPem, int dcId, String name, String description, boolean hasIcon) {
            this.rsaPublicKeyPem = rsaPublicKeyPem;
            this.dcId = dcId;
            this.name = name;
            this.description = description;
            this.hasIcon = hasIcon;
        }
    }

    /**
     * Fetches a server's RSA public key, home DC id, and identity
     * (name/description/icon presence) from its well-known same-port HTTP
     * endpoint (GET host:port/thecat/server-info), so "Add Server" can be
     * filled in from just host:port instead of manual PEM copy-paste +
     * guessing the DC id. callback receives the result on success, or null
     * on any failure (offline, unsupported server, malformed response) --
     * always on the UI thread (AsyncTask#onPostExecute).
     */
    public static org.telegram.ui.web.HttpGetTask fetchServerInfo(String host, int port, org.telegram.messenger.Utilities.Callback<ServerInfoFetchResult> callback) {
        if (TextUtils.isEmpty(host) || port <= 0) {
            callback.run(null);
            return null;
        }
        String url = "http://" + host + ":" + port + "/thecat/server-info";
        org.telegram.ui.web.HttpGetTask task = new org.telegram.ui.web.HttpGetTask(body -> {
            if (body == null) {
                callback.run(null);
                return;
            }
            try {
                JSONObject obj = new JSONObject(body);
                String pem = obj.optString("rsa_public_key_pem", "");
                int dcId = obj.optInt("dc_id", 0);
                String name = obj.optString("name", "");
                String description = obj.optString("description", "");
                boolean hasIcon = obj.optBoolean("has_icon", false);
                callback.run(pem.isEmpty() ? null : new ServerInfoFetchResult(pem, dcId, name, description, hasIcon));
            } catch (Exception e) {
                callback.run(null);
            }
        });
        // executeOnExecutor(THREAD_POOL_EXECUTOR, ...) instead of plain execute():
        // AsyncTask#execute() queues onto one shared app-wide SERIAL_EXECUTOR, so a
        // still-in-flight request (e.g. against an address the user hasn't finished
        // typing yet) would otherwise block every later request -- including this
        // very call's own retry with the corrected address -- until it finishes.
        task.executeOnExecutor(android.os.AsyncTask.THREAD_POOL_EXECUTOR, url);
        return task;
    }

    private static final String SERVER_LOGOS_DIR = "thecat_server_logos";

    /**
     * Fetches a server's icon (GET host:port/thecat/server-icon) -- only
     * worth calling when a prior fetchServerInfo answered with hasIcon=true.
     * callback receives the decoded bitmap on success, or null on any
     * failure -- always on the UI thread (AsyncTask#onPostExecute).
     */
    public static org.telegram.ui.web.HttpGetBitmapTask fetchServerIcon(String host, int port, org.telegram.messenger.Utilities.Callback<Bitmap> callback) {
        if (TextUtils.isEmpty(host) || port <= 0) {
            callback.run(null);
            return null;
        }
        String url = "http://" + host + ":" + port + "/thecat/server-icon";
        org.telegram.ui.web.HttpGetBitmapTask task = new org.telegram.ui.web.HttpGetBitmapTask(callback::run);
        task.executeOnExecutor(android.os.AsyncTask.THREAD_POOL_EXECUTOR, url);
        return task;
    }

    /**
     * Persists a server icon bitmap -- auto-fetched from the server or
     * picked locally by the user (see AddServerFragment.pickIcon /
     * applyIconBitmap) -- under the app's own files directory (mirrors the
     * desktop client's thecat_server_logos/ convention) and returns the
     * absolute path to store as TheCatServer.logoPath. Unlike a cache-dir
     * temp file, this survives Android reclaiming cache space, since it's
     * the server's permanent logo once saved.
     */
    public static String saveFetchedIcon(Bitmap bitmap) {
        if (bitmap == null) {
            return null;
        }
        File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), SERVER_LOGOS_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            FileLog.e("TheCatServers: failed to create " + dir);
            return null;
        }
        File file = new File(dir, "fetched_" + System.currentTimeMillis() + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
        return file.getAbsolutePath();
    }

    // --- Live server identity (name / description / icon) ---

    // Plain statics rather than atomics: fetchServerInfo/fetchServerIcon both
    // answer on the UI thread (AsyncTask#onPostExecute), so every read and
    // write below happens there too.
    private static boolean refreshRunning = false;
    private static int refreshRemaining = 0;

    /**
     * Re-reads the admin-edited identity (name/description/icon) of every
     * server that serves /thecat/server-info and stores it, so a logo or
     * title the operator changed shows up without the user having to open
     * Edit Server and re-fetch by hand. Call it when a server list becomes
     * visible.
     *
     * Deliberately cosmetic-only: host, port, RSA key, DC id and id are NEVER
     * touched by this. That endpoint is plain HTTP, so anything able to MITM
     * it could otherwise redirect the connection or swap the key the
     * handshake is verified against; a wrong name or icon is merely wrong,
     * not dangerous.
     *
     * Fire-and-forget: one round at a time, and any
     * failure silently keeps the stored values.
     */
    public static void refreshServersInfo() {
        if (refreshRunning) {
            return;
        }
        List<TheCatServer> targets = new ArrayList<>();
        for (TheCatServer s : listServers()) {
            if (TextUtils.isEmpty(s.host) || s.port <= 0) {
                continue;
            }
            targets.add(s);
        }
        if (targets.isEmpty()) {
            return;
        }
        refreshRunning = true;
        refreshRemaining = targets.size();
        for (TheCatServer target : targets) {
            final TheCatServer server = target;
            fetchServerInfo(server.host, server.port, result -> {
                if (result == null) {
                    refreshFinished();
                    return;
                }
                // result.rsaPublicKeyPem and result.dcId are deliberately
                // ignored -- see the security note above.
                final String name = result.name;
                final String description = result.description;
                if (!result.hasIcon) {
                    // Explicit "no icon" -- clears one previously fetched from
                    // this server, so deleting it there deletes it here.
                    applyFetchedIdentity(server, name, description, null, false);
                    refreshFinished();
                    return;
                }
                fetchServerIcon(server.host, server.port, bitmap -> {
                    // hasIcon stays true even when the download failed and the
                    // path is null: the server does have an icon, this round
                    // just did not get it, so keep the stored one.
                    applyFetchedIdentity(
                            server,
                            name,
                            description,
                            saveFetchedIconStable(server.id, bitmap),
                            true);
                    refreshFinished();
                });
            });
        }
    }

    // Decremented on every outcome including failure, so one unreachable
    // server can't wedge the flag and block all later refreshes.
    private static void refreshFinished() {
        if (--refreshRemaining <= 0) {
            refreshRunning = false;
        }
    }

    /**
     * Stores the cosmetic fields a server just reported about itself. An
     * empty name/description/logoPath means the operator has not set that
     * field, so the existing value is kept rather than blanked.
     *
     * Returns without writing when nothing actually differs. That is load
     * bearing, not an optimisation: writing notifies the custom-servers
     * listeners and the visible list rebuilds on that, so an unconditional
     * write would repaint the screen on every single refresh.
     */
    private static void applyFetchedIdentity(
            TheCatServer server,
            String name,
            String description,
            String logoPath,
            boolean hasIcon) {
        String supersededLogo = null;
        boolean changed = false;

        if (server.isOfficial) {
            JSONObject stored = readBuiltinIdentityRoot().optJSONObject(server.id);
            String currentName = stored != null ? stored.optString("name", "") : "";
            String currentDescription = stored != null ? stored.optString("description", "") : "";
            String currentLogo = stored != null ? stored.optString("logoPath", "") : "";
            String nextName = currentName;
            String nextDescription = currentDescription;
            String nextLogo = currentLogo;
            if (!TextUtils.isEmpty(name) && !name.equals(currentName)) {
                nextName = name;
                changed = true;
            }
            if (!TextUtils.isEmpty(description) && !description.equals(currentDescription)) {
                nextDescription = description;
                changed = true;
            }
            if (!TextUtils.isEmpty(logoPath)) {
                if (!logoPath.equals(currentLogo)) {
                    nextLogo = logoPath;
                    changed = true;
                }
            } else if (!hasIcon && isFetchedServerLogo(server.id, currentLogo)) {
                // Emptied here means the key is dropped on write, so
                // thecatServer() falls back to its compiled-in logo.
                // Gated on !hasIcon because an empty path also happens when
                // the server HAS an icon but this round failed to fetch it.
                nextLogo = "";
                changed = true;
            }
            if (!changed) {
                return;
            }
            // Only when the stored path actually moved: a round that changed
            // just the name, while an icon fetch happened to fail, must not
            // delete the logo file the entry still points at.
            if (!TextUtils.equals(nextLogo, currentLogo)) {
                supersededLogo = currentLogo;
            }
            writeBuiltinIdentity(server.id, nextName, nextDescription, nextLogo);
            AndroidUtilities.runOnUIThread(() -> {
                for (Runnable listener : customServersChangedListeners) {
                    listener.run();
                }
            });
        } else {
            if (!TextUtils.isEmpty(name) && !name.equals(server.name)) {
                server.name = name;
                changed = true;
            }
            if (!TextUtils.isEmpty(description) && !description.equals(server.description)) {
                server.description = description;
                changed = true;
            }
            if (!TextUtils.isEmpty(logoPath)) {
                if (!logoPath.equals(server.logoPath)) {
                    supersededLogo = server.logoPath;
                    server.logoPath = logoPath;
                    changed = true;
                }
            } else if (!hasIcon && isFetchedServerLogo(server.id, server.logoPath)) {
                // Cleared rather than left stale, so the row falls back to the
                // coloured letter avatar like a server that never had a logo.
                // Gated on !hasIcon because an empty path also happens when
                // the server HAS an icon but this round failed to fetch it.
                supersededLogo = server.logoPath;
                server.logoPath = "";
                changed = true;
            }
            if (!changed) {
                return;
            }
            // Only the three fields above were touched; host/port/RSA/id ride
            // along unchanged from the same stored object. Notifies listeners.
            updateCustomServer(server);
        }

        // Set only where the stored path actually changed above, so this can
        // never delete a file an entry still points at. deleteServerLogoFile
        // additionally refuses anything outside our own logos directory.
        if (!TextUtils.isEmpty(supersededLogo)) {
            deleteServerLogoFile(supersededLogo);
        }
    }

    /**
     * True only for files saveFetchedIconStable() wrote, which it names
     * "&lt;serverId&gt;_&lt;digest&gt;.png".
     *
     * Note this deliberately does NOT match saveFetchedIcon's
     * "fetched_&lt;timestamp&gt;.png": AddServerFragment stores BOTH a manually
     * picked icon and an auto-fetched one under that name, so they cannot be
     * told apart, and clearing them could throw away an image the user chose
     * from their gallery. Consequence: a logo captured when the server was
     * added is replaced, but not cleared, until one refresh has written a
     * digest-named file over it.
     */
    private static boolean isFetchedServerLogo(String serverId, String logoPath) {
        if (TextUtils.isEmpty(serverId) || TextUtils.isEmpty(logoPath)) {
            return false;
        }
        try {
            File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), SERVER_LOGOS_DIR);
            File file = new File(logoPath);
            return dir.equals(file.getParentFile())
                    && file.getName().startsWith(serverId + "_");
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static JSONObject readBuiltinIdentityRoot() {
        try {
            return new JSONObject(getPrefs().getString(KEY_BUILTIN_IDENTITY, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void writeBuiltinIdentity(
            String serverId,
            String name,
            String description,
            String logoPath) {
        try {
            JSONObject root = readBuiltinIdentityRoot();
            JSONObject object = new JSONObject();
            if (!TextUtils.isEmpty(name)) {
                object.put("name", name);
            }
            if (!TextUtils.isEmpty(description)) {
                object.put("description", description);
            }
            if (!TextUtils.isEmpty(logoPath)) {
                object.put("logoPath", logoPath);
            }
            root.put(serverId, object);
            getPrefs().edit().putString(KEY_BUILTIN_IDENTITY, root.toString()).apply();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    // Overlays the stored identity onto a freshly built built-in server.
    // Empty/missing fields leave the compiled-in defaults in place.
    static void applyBuiltinIdentity(TheCatServer s) {
        JSONObject object = readBuiltinIdentityRoot().optJSONObject(s.id);
        if (object == null) {
            return;
        }
        String name = object.optString("name", "");
        String description = object.optString("description", "");
        String logoPath = object.optString("logoPath", "");
        if (!TextUtils.isEmpty(name)) {
            s.name = name;
        }
        if (!TextUtils.isEmpty(description)) {
            s.description = description;
        }
        if (!TextUtils.isEmpty(logoPath)) {
            s.logoPath = logoPath;
        }
    }

    /**
     * Like saveFetchedIcon, but the file name carries a digest of the encoded
     * bytes instead of a timestamp. Two things depend on that: an unchanged
     * icon resolves to the same path, so a refresh sees "nothing changed" and
     * skips the write entirely; and a changed icon lands on a NEW path, which
     * the previous one's image cache entry cannot be mistaken for -- that is
     * exactly how a stale logo survives a refresh.
     */
    private static String saveFetchedIconStable(String serverId, Bitmap bitmap) {
        if (bitmap == null) {
            return null;
        }
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, buffer);
            byte[] bytes = buffer.toByteArray();
            byte[] hash = MessageDigest.getInstance("MD5").digest(bytes);
            final char[] hex = "0123456789abcdef".toCharArray();
            StringBuilder digest = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                int value = hash[i] & 0xFF;
                digest.append(hex[value >>> 4]).append(hex[value & 0x0F]);
            }
            File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), SERVER_LOGOS_DIR);
            if (!dir.exists() && !dir.mkdirs()) {
                FileLog.e("TheCatServers: failed to create " + dir);
                return null;
            }
            File file = new File(dir, serverId + "_" + digest + ".png");
            if (!file.exists()) {
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(bytes);
                }
            }
            return file.getAbsolutePath();
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    // Only ever deletes inside our own logos directory, so a server pointed
    // at a user-picked image elsewhere on disk is left alone.
    private static void deleteServerLogoFile(String path) {
        if (TextUtils.isEmpty(path)) {
            return;
        }
        try {
            File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), SERVER_LOGOS_DIR);
            File file = new File(path);
            if (dir.equals(file.getParentFile()) && file.exists()) {
                file.delete();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
