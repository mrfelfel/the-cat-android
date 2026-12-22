package org.telegram.thecat;

import android.content.Context;
import android.os.SystemClock;

import org.telegram.messenger.ApplicationLoader;
import android.text.TextUtils;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.thecat.catnet.mobile.Client;
import org.telegram.thecat.catnet.mobile.Mobile;

import java.io.File;

/**
 * Finds a reachable Cat server address via the-cat-network-base (catnet), so the
 * app is not pinned to a single IP a censor can block. Source: {@code network-base/}.
 *
 * <p>Seed-first: callers keep using the configured host:port until — and unless —
 * this resolves a reachable endpoint. A resolve failure never breaks connectivity;
 * the caller simply falls back to the seed. Resolution runs off the main thread and
 * caches to {@code catnet-servers.json} in the app cache dir, so a second launch
 * resolves from cache before any network layer runs.
 *
 * <p>{@link #start} is the once-per-launch, cache-first entry. {@link #refresh} is
 * the address-finder re-run for when the current endpoint stops answering: it
 * discards the cached registry document first, so Resolve skips its fresh-cache
 * fast-path and actually re-probes the seed / refetches the document instead of
 * returning the address that just failed (the mobile AAR exposes no force flag;
 * the Go cache reads the file from disk on every resolve, so deleting it is the
 * same thing).
 */
public final class CatNetResolver {

    private static final long TIMEOUT_MS = 12000L;
    // Rate-limit re-runs: the native connection-stall callback and the
    // connectivity receiver can both fire in bursts while an outage lasts.
    // A resolve is not free — it deletes the cached document and re-probes
    // DNS/resolvers for up to TIMEOUT_MS — so while it keeps failing the
    // interval doubles up to the cap. On a censored or dead link this used to
    // run a 12 s radio wake every 15 s indefinitely, which was both a battery
    // drain and a data cost with nothing to show for it.
    private static final long REFRESH_MIN_INTERVAL_MS = 60_000L;
    private static final long REFRESH_MAX_INTERVAL_MS = 10 * 60_000L;
    // The native call has its own 12 s deadline; this is the margin after which
    // a call that never returned is treated as wedged (see scheduleWatchdog).
    private static final long ATTEMPT_WATCHDOG_MS = TIMEOUT_MS + 20_000L;
    /**
     * The document this client reads.
     *
     * <p>A separate file from {@code servers.json}, not a new section inside
     * it. The document gained a config block, and a client from before that
     * change refuses any document carrying a field it does not know — with
     * {@code DisallowUnknownFields} the whole parse failed and catnet fell
     * back to the seed. Reading a different path is what lets this build use
     * the new document while the installed base keeps the one it understands.
     *
     * <p>The cache file is derived from this by the AAR, so the two documents
     * can never be served from each other's cache.
     *
     * <p>v3 is v2 plus the multi-transport {@code endpoints} block. Clients
     * that predate WS / long-poll stay on v2 and keep reading it unchanged;
     * this build reads v3 so it can see the transport endpoints. Same
     * version field, same envelope — only the path differs, which is what
     * lets the two client generations share a published repo without either
     * one failing to parse what the other publishes.
     */
    private static final String DOCUMENT = "servers-v5.json";
    // Must match the cache path mobile.NewForFile() builds inside the AAR.
    private static final String CACHE_FILE = "catnet-servers-v5.json.cache";

    private static volatile CatNetResolver instance;

    private Client client;
    private String resolvedHost;
    private int resolvedPort;
    private String resolvedSecretHex;
    private String resolvedTransport;
    // transport -> {host, port, secret} from the last document. Lets a manual
    // override pick a different endpoint without re-resolving.
    private final java.util.HashMap<String, String[]> endpoints = new java.util.HashMap<>();
    private boolean started;
    private boolean running;
    private long lastAttemptAt;
    // Consecutive failed resolves. Drives the backoff above and is cleared by a
    // successful resolve or by a network change.
    private int failureStreak;
    // Network state as last reported by ApplicationLoader's connectivity
    // callbacks. False means no attempt is started at all: an offline device
    // cannot answer a probe, and the 12 s radio wake is pure battery cost.
    private volatile boolean online;
    // Identity of the link the last report described (transport + network
    // instance). A broadcast that repeats the same link and state is ignored:
    // some OEMs emit CONNECTIVITY_ACTION on ordinary data activity, and
    // treating those as switches would reset the backoff and delete the cache
    // every few seconds.
    private long lastNetworkIdentity = Long.MIN_VALUE;
    // Bumped on every connectivity change, including a switch between two
    // working links. A resolve must not publish what it learned on the old link
    // (Wi-Fi vs mobile can block different endpoints) onto the new one.
    private int networkGeneration;
    // Token of the attempt allowed to publish a result, 0 when none. The
    // watchdog clears it if the native call never returns, so one wedged
    // gomobile call cannot latch the resolver until process death.
    private int activeAttempt;
    private int attemptSeq;
    // Set by the watchdog when it abandons an in-flight attempt: the token it
    // gave up on, and the client that attempt owned. The attempt thread clears
    // both when it finally returns and closes the client then, which is the
    // only point at which no native call can still be inside it.
    private int abandonedAttempt;
    private Client abandonedClient;
    // Last request, so a stale or abandoned attempt can schedule its own retry
    // without the caller having to notice.
    private String lastSeedHost;
    private int lastSeedPort;
    private Runnable lastOnNewAddress;
    // Force a transport ("tcp", "ws", "http") or null for auto. Persisted so a
    // dev's choice survives the process; production stays on auto.
    private String transportOverride;

    public static CatNetResolver getInstance() {
        if (instance == null) {
            synchronized (CatNetResolver.class) {
                if (instance == null) {
                    instance = new CatNetResolver();
                }
            }
        }
        return instance;
    }

    private CatNetResolver() {
        loadTransportOverride();
        online = ApplicationLoader.isNetworkOnline();
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** Resolved reachable host, or null if not resolved yet / on failure. */
    public synchronized String getResolvedHost() {
        if (transportOverride != null) {
            String[] ep = endpoints.get(transportOverride);
            if (ep != null && ep[0] != null && !ep[0].isEmpty()) {
                return ep[0];
            }
        }
        return resolvedHost;
    }

    public synchronized int getResolvedPort() {
        if (transportOverride != null) {
            String[] ep = endpoints.get(transportOverride);
            if (ep != null && ep[1] != null) {
                try {
                    int p = Integer.parseInt(ep[1]);
                    if (p > 0) return p;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return resolvedPort;
    }

    public synchronized boolean hasResolved() {
        return resolvedHost != null;
    }

    /**
     * Transport secret for the resolved endpoint, hex-encoded in the
     * ConnectionSocket wire layout (\xff/\xfe prefix + flags + pin + shared
     * secret), or null for plain TCP. This is what turns a discovered
     * endpoint into a WS / long-poll connection instead of a bare socket.
     * Honours a manual transport override when one is set.
     */
    public synchronized String getResolvedSecretHex() {
        if (transportOverride != null) {
            // Forcing tcp must hand C++ a null secret — otherwise it still
            // sees the resolved ws/http secret and opens that transport,
            // ignoring the choice the user just made.
            return "tcp".equals(transportOverride) ? null : secretForTransport(transportOverride);
        }
        return resolvedSecretHex;
    }

    /**
     * The transport this connection will use, for the UI: "tcp", "ws",
     * "http", or "auto (ws)" / "auto (http)" / "auto (tcp)" when the
     * document decided.
     */
    public synchronized String getTransportLabel() {
        if (transportOverride != null) {
            return "force " + transportOverride;
        }
        return resolvedTransport == null ? "auto (tcp)" : "auto (" + resolvedTransport + ")";
    }

    /** The raw override, or null when auto. */
    public synchronized String getTransportOverride() {
        return transportOverride;
    }

    /**
     * Force a transport ("tcp", "ws", "http") or pass null to go back to
     * auto. Persisted across launches so a dev flip survives a restart.
     */
    public synchronized void setTransportOverride(String transport) {
        transportOverride = (transport == null || transport.isEmpty() || "auto".equals(transport))
                ? null : transport;
        android.content.Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            ctx.getSharedPreferences("catnet", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putString("transport_override", transportOverride == null ? "" : transportOverride)
                    .apply();
        }
    }

    /** Called once at construction to restore a saved override. */
    private void loadTransportOverride() {
        android.content.Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        String v = ctx.getSharedPreferences("catnet", android.content.Context.MODE_PRIVATE)
                .getString("transport_override", null);
        if (v != null && !v.isEmpty()) {
            transportOverride = v;
        }
    }

    /**
     * Build the wire secret for a named transport out of the last resolved
     * document's endpoint list. Falls back to the auto-resolved secret if the
     * named transport matches, otherwise null (plain TCP).
     */
    private synchronized String secretForTransport(String transport) {
        if (transport == null || "tcp".equals(transport)) {
            return null;
        }
        if (transport.equals(resolvedTransport)) {
            return resolvedSecretHex;
        }
        String[] ep = endpoints.get(transport);
        return (ep != null && ep[2] != null && !ep[2].isEmpty()) ? ep[2] : null;
    }

    /**
     * True while a resolve attempt is in flight. Read by the connection-failure
     * detector: an app that is still looking for an address has not exhausted
     * what it knows how to do, so it must not be told to update yet.
     */
    public synchronized boolean isRunning() {
        return running;
    }

    /**
     * The document's payment switch for this build, or null when no document
     * has been read yet (the caller must then keep its own default).
     *
     * <p>The decision is made in Go against the signed document, not here: the
     * rules live with the data they interpret, so changing a rule does not
     * need a client release.
     */
    /**
     * Which authority the document claims over payments: "server", "config" or
     * "off", or null before any document has been read.
     */
    public synchronized String paymentMode() {
        if (client == null) {
            return null;
        }
        try {
            return client.paymentMode();
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    public synchronized Boolean paymentsEnabled(String build) {
        if (client == null) {
            return null;
        }
        try {
            return client.paymentsEnabled(build);
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    /**
     * The document's configuration as JSON, or null when it carried none.
     * Used for support details and public URLs, each of which falls back to
     * the compiled-in value when absent.
     */
    public synchronized String configJson(String build) {
        if (client == null) {
            return null;
        }
        try {
            // gobind names this configJSON, not configJson: it capitalises an
            // initialism in the Go method name rather than the whole word, so
            // ConfigJSON becomes configJSON. Calling the lower-case spelling
            // compiles against nothing and fails the release build 30 minutes
            // in, in the native build, on a line that looks correct.
            String json = client.configJSON(build);
            return TextUtils.isEmpty(json) ? null : json;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    /**
     * Kick off resolution in the background (idempotent). {@code seedHost:seedPort}
     * is the configured fallback: used as a probe target and kept if resolution
     * fails. {@code onNewAddress} runs (on a background thread) whenever the
     * resolved address CHANGES, so the caller can re-point a live connection.
     */
    public void start(final String seedHost, final int seedPort, final Runnable onNewAddress) {
        synchronized (this) {
            if (started) {
                return;
            }
            started = true;
        }
        int token = reserveAttempt();
        if (token == 0) {
            return;
        }
        runResolve(seedHost, seedPort, onNewAddress, false, token);
    }

    /**
     * Re-run discovery on demand — the connection-stall / network-returned path
     * where stock Telegram refetched its own DNS address book. Same seed-first
     * guarantees and change callback as {@link #start}, but the cached registry
     * document is discarded first so a dead endpoint is replaced now rather than
     * at cache expiry. Throttled and single-flight; safe to call from any thread.
     */
    public void refresh(final String seedHost, final int seedPort, final Runnable onNewAddress) {
        int token = reserveAttempt();
        if (token == 0) {
            FileLog.d("CatNetResolver: refresh skipped (offline, throttled, or already running)");
            return;
        }
        runResolve(seedHost, seedPort, onNewAddress, true, token);
    }

    /**
     * Single-flight + minimum spacing across both start() and refresh().
     * Returns the attempt token to pass to runResolve, or 0 when refused.
     */
    private synchronized int reserveAttempt() {
        if (running) {
            return 0;
        }
        if (!online) {
            return 0;
        }
        long now = SystemClock.elapsedRealtime();
        long minInterval = REFRESH_MIN_INTERVAL_MS;
        for (int i = 0; i < failureStreak && minInterval < REFRESH_MAX_INTERVAL_MS; i++) {
            minInterval <<= 1;
        }
        if (minInterval > REFRESH_MAX_INTERVAL_MS) {
            minInterval = REFRESH_MAX_INTERVAL_MS;
        }
        if (lastAttemptAt != 0 && now - lastAttemptAt < minInterval) {
            FileLog.d("CatNetResolver: refresh skipped, " + (now - lastAttemptAt)
                    + "ms of " + minInterval + "ms (failures=" + failureStreak + ")");
            return 0;
        }
        running = true;
        lastAttemptAt = now;
        activeAttempt = ++attemptSeq;
        return activeAttempt;
    }

    /**
     * Network state after ApplicationLoader has debounced the platform
     * callbacks (Wi-Fi lost, mobile attached, airplane mode, signal returning).
     * Every call is treated as a possible switch even when the online flag did
     * not flip: reachability and blocking differ per link, so a resolve that
     * ran on the old one must not be trusted on the new one.
     */
    /**
     * @return true when this report described a different link or state, so
     * the caller should re-run discovery; false for a repeated broadcast.
     */
    public synchronized boolean onNetworkChanged(boolean value, long identity) {
        if (value == online && identity == lastNetworkIdentity) {
            return false;
        }
        online = value;
        lastNetworkIdentity = identity;
        networkGeneration++;
        if (value) {
            // Whatever the old link taught us about what is blocked does not
            // apply to this one, so the next attempt is immediate and the
            // failure backoff starts over.
            failureStreak = 0;
            lastAttemptAt = 0;
        }
        FileLog.d("CatNetResolver: network " + (value ? "available" : "lost")
                + ", generation=" + networkGeneration);
        return true;
    }

    private synchronized boolean isAttemptLive(int token, int generation) {
        return token != 0 && token == activeAttempt && generation == networkGeneration;
    }

    // A gomobile call has its own deadline, but a wedged one would otherwise
    // leave `running` true for the life of the process and no later network
    // event could ever start another attempt. Abandon it and let the next
    // attempt build a fresh client. The stuck attempt thread notices
    // activeAttempt moved on, publishes nothing, and closes the client itself
    // once it returns (see runResolve's finally) -- closing it here would free
    // an object a native call might still be inside. Because this attempt
    // counted as a failure, the retry below goes through reserveAttempt's
    // backoff instead of spinning a new thread every watchdog period.
    private void scheduleWatchdog(final int token) {
        Utilities.globalQueue.postRunnable(() -> {
            boolean retry;
            synchronized (CatNetResolver.this) {
                retry = running && token == activeAttempt;
                if (retry) {
                    FileLog.d("CatNetResolver: resolve watchdog fired, abandoning attempt");
                    running = false;
                    activeAttempt = 0;
                    abandonedAttempt = token;
                    abandonedClient = client;
                    client = null;
                    if (failureStreak < 8) {
                        failureStreak++;
                    }
                    retry = online;
                }
            }
            if (retry) {
                String host;
                int port;
                Runnable callback;
                synchronized (CatNetResolver.this) {
                    host = lastSeedHost;
                    port = lastSeedPort;
                    callback = lastOnNewAddress;
                }
                if (host != null) {
                    refresh(host, port, callback);
                }
            }
        }, ATTEMPT_WATCHDOG_MS);
    }

    private void runResolve(final String seedHost, final int seedPort, final Runnable onNewAddress, final boolean discardCache, final int token) {
        final Context appCtx = ApplicationLoader.applicationContext;
        final String seeds = seedHost + ":" + seedPort;
        final int attemptGeneration;
        synchronized (this) {
            attemptGeneration = networkGeneration;
            lastSeedHost = seedHost;
            lastSeedPort = seedPort;
            lastOnNewAddress = onNewAddress;
        }
        scheduleWatchdog(token);
        Thread attemptThread = new Thread(() -> {
            boolean resolved = false;
            boolean stale = false;
            boolean abandoned = false;
            Client attemptClient = null;
            try {
                if (discardCache && appCtx != null) {
                    // Force path: without this the Go side returns the fresh
                    // cached document and never re-probes — i.e. it would keep
                    // offering the endpoint that just stopped answering.
                    File cacheFile = new File(appCtx.getCacheDir(), CACHE_FILE);
                    if (cacheFile.exists()) {
                        cacheFile.delete();
                    }
                }
                String cacheDir = appCtx != null ? appCtx.getCacheDir().getAbsolutePath() : "";
                Client c;
                synchronized (this) {
                    c = client;
                }
                attemptClient = c;
                if (c == null) {
                    // Creating the client loads the Go runtime (~12 MB .so) and
                    // must not happen under this lock: getResolvedHost() is
                    // called from TheCatServers.applyServerToAccount, which the
                    // UI can reach, and a monitor held across that load is a
                    // main-thread stall on exactly the slow devices that matter.
                    Client created = Mobile.newForFile(cacheDir, seeds, TIMEOUT_MS, DOCUMENT);
                    attemptClient = created;
                    synchronized (this) {
                        if (client == null) {
                            client = created;
                        }
                        // Use the client this attempt created even if another
                        // attempt installed a newer one: two threads must never
                        // share one gomobile object.
                        c = created;
                    }
                }
                String json = c.resolveJSON(TIMEOUT_MS);
                FileLog.d("CatNetResolver: resolveJSON -> "
                        + (json == null ? "null" : json.length() + "B, endpoints="
                        + json.contains("\"endpoints\"") + ", cache=" + json.contains("62.220.127.238")));
                String host = null;
                int port = 0;
                String secretHex = null;
                String transport = null;
                final java.util.HashMap<String, String[]> newEps = new java.util.HashMap<>();
                if (json != null && !json.isEmpty()) {
                    // Prefer the first server that carries an endpoint with a
                    // secret (WS or long-poll); fall back to the plain address.
                    // Every endpoint is remembered so a manual transport
                    // override can pick a different one without re-resolving.
                    try {
                        org.json.JSONObject root = new org.json.JSONObject(json);
                        org.json.JSONArray servers = root.optJSONArray("servers");
                        if (servers != null) {
                            for (int i = 0; i < servers.length(); i++) {
                                org.json.JSONObject srv = servers.optJSONObject(i);
                                if (srv == null) continue;
                                org.json.JSONArray eps = srv.optJSONArray("endpoints");
                                if (eps != null) {
                                    for (int j = 0; j < eps.length(); j++) {
                                        org.json.JSONObject ep = eps.optJSONObject(j);
                                        if (ep == null) continue;
                                        String t = ep.optString("transport", "tcp");
                                        String sec = ep.optString("secret", "");
                                        String epHost = ep.optString("host", "");
                                        int epPort = ep.optInt("port", 0);
                                        if (epHost.isEmpty()) epHost = srv.optString("host", "");
                                        if (epPort == 0) epPort = srv.optInt("port", 0);
                                        if (epHost.isEmpty() || epPort <= 0) continue;
                                        newEps.put(t, new String[]{epHost, String.valueOf(epPort), sec});
                                        // Preference is by transport kind, not by
                                        // position in the document: anything that
                                        // goes through the relay (a non-tcp endpoint
                                        // carries a secret) beats plain tcp no matter
                                        // where it is listed. Documents list tcp
                                        // first, so taking the first entry would pin
                                        // every client to the direct socket.
                                        boolean better = host == null || ("tcp".equals(transport) && !"tcp".equals(t));
                                        if (better) {
                                            host = epHost;
                                            port = epPort;
                                            if (!sec.isEmpty()) secretHex = sec;
                                            transport = t;
                                        }
                                    }
                                }
                                // No usable endpoint: fall back to plain host:port.
                                if (host == null) {
                                    String h = srv.optString("host", "");
                                    int p = srv.optInt("port", 0);
                                    if (!h.isEmpty() && p > 0) {
                                        host = h;
                                        port = p;
                                        transport = "tcp";
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
                // Fallback: resolveJSON may have been unavailable or empty.
                if (host == null) {
                    String addr = c.firstAddr(TIMEOUT_MS);
                    if (addr != null) {
                        int colon = addr.lastIndexOf(':');
                        if (colon > 0 && colon < addr.length() - 1) {
                            try {
                                int p = Integer.parseInt(addr.substring(colon + 1));
                                if (p > 0 && p <= 65535) {
                                    host = addr.substring(0, colon);
                                    port = p;
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                }
                boolean changed = false;
                // A network switch (or an abandoned attempt) invalidates what
                // this probe learned: the endpoint that answered on the old
                // link may be blocked on the new one.
                boolean live = isAttemptLive(token, attemptGeneration);
                if (!live) {
                    stale = true;
                    FileLog.d("CatNetResolver: discarding result from a superseded attempt");
                }
                // "Resolved" here means learned a better endpoint than the seed,
                // not merely that the call returned. A resolver that keeps
                // handing back the seed has nothing new to offer, and resetting
                // the backoff on that would pay for the same 12 s probe every
                // minute on a link where the seed is the part that is blocked.
                resolved = live && host != null
                        && (secretHex != null || !seedHost.equals(host) || port != seedPort);
                if (live && host != null) {
                    synchronized (this) {
                        if (token != activeAttempt || attemptGeneration != networkGeneration) {
                            // The link changed between the check above and this
                            // lock; publishing now would apply an endpoint
                            // measured on the network we just left.
                            live = false;
                            stale = true;
                            FileLog.d("CatNetResolver: discarding result, network changed mid-apply");
                        } else {
                            String prevSecret = resolvedSecretHex;
                            // A resolve that only reached the seed carries no
                            // endpoints. Replacing the map with an empty one threw
                            // away the relay endpoints learned by an earlier run,
                            // and every later reconcile put the connection back on
                            // the direct socket.
                            if (!newEps.isEmpty()) {
                                endpoints.clear();
                                endpoints.putAll(newEps);
                            }
                            if (!host.equals(resolvedHost) || port != resolvedPort
                                    || !eq(resolvedTransport, transport)) {
                                resolvedHost = host;
                                resolvedPort = port;
                                resolvedSecretHex = secretHex;
                                resolvedTransport = transport;
                                changed = true;
                            } else if (secretHex != null && !secretHex.equals(prevSecret)) {
                                resolvedSecretHex = secretHex;
                                changed = true;
                            }
                        }
                    }
                }
                if (live && changed) {
                    // One line a reader can grep for in logcat: which endpoint
                    // will the next connection actually use?
                    FileLog.d("CatNetResolver: endpoint -> " + getTransportLabel()
                            + " host=" + getResolvedHost() + " port=" + getResolvedPort()
                            + (getResolvedSecretHex() != null ? " (with secret)" : " (plain tcp)"));
                }
                if (live && changed && onNewAddress != null) {
                    onNewAddress.run();
                }
            } catch (Throwable t) {
                // Total failure is fine: the caller keeps using the seed.
                //
                // It is also the expected outcome on a censored or offline
                // link — every layer times out, DNS included — and it used to
                // go out through FileLog.e as an exception, which the
                // diagnostics dashboard reads as an app error: 4,210 of them
                // in a week, none of them a bug. Report the condition with its
                // own kind, and keep the reason short: the Go error lists all
                // twelve attempts and runs to kilobytes.
                String why = String.valueOf(t);
                if (why.length() > 300) {
                    why = why.substring(0, 300);
                }
                FileLog.d("CatNetResolver: resolve failed, keeping seed: " + why);
                io.canalyze.sdk.Diagnostics.event(
                        io.canalyze.sdk.Diagnostics.NETWORK, "catnet_resolve_failed", why);
            } finally {
                Client ownedClient = attemptClient;
                Client orphanedClient = null;
                boolean retry = false;
                synchronized (this) {
                    if (token == activeAttempt) {
                        running = false;
                        activeAttempt = 0;
                        if (!stale) {
                            if (resolved) {
                                failureStreak = 0;
                            } else if (failureStreak < 8) {
                                failureStreak++;
                            }
                        }
                    } else if (token != 0 && token == abandonedAttempt) {
                        // The watchdog gave up on this attempt and already
                        // cleared activeAttempt; it kept the client parked in
                        // abandonedClient because a stuck native call may still
                        // be inside it. We are past the call, so it is ours to
                        // dispose of -- the watchdog must not close it while a
                        // gomobile call could still be using it.
                        abandoned = true;
                        abandonedAttempt = 0;
                        orphanedClient = abandonedClient;
                        abandonedClient = null;
                    }
                    if (ownedClient != null && ownedClient != client && ownedClient != orphanedClient) {
                        // This attempt's client lost the install race (or the
                        // resolver has dropped its own). Nothing will ever use
                        // it again; leaving it alive pins the whole Go runtime
                        // and its goroutines for the life of the process.
                        orphanedClient = ownedClient;
                    }
                }
                closeClient(orphanedClient);
                if (!abandoned) {
                    // Only a superseded attempt schedules its own retry. The
                    // watchdog already scheduled one for an abandoned attempt,
                    // and retrying from both would build a second thread that
                    // the single-flight guard never knew about.
                    synchronized (this) {
                        retry = online && lastSeedHost != null && stale;
                    }
                }
                if (retry) {
                    String host;
                    int port;
                    Runnable callback;
                    synchronized (this) {
                        host = lastSeedHost;
                        port = lastSeedPort;
                        callback = lastOnNewAddress;
                    }
                    // The network changed while this attempt was in flight; the
                    // refresh that change scheduled was refused because
                    // `running` was still true, so schedule it now.
                    refresh(host, port, callback);
                }
            }
        }, "CatNetResolver-" + token);
        attemptThread.setDaemon(true);
        attemptThread.start();
    }

    /**
     * Dispose of a gomobile client we know no live call can still be using.
     * close() releases the Go-side object and its goroutines; swallowing a
     * failure here is safe because the process is only holding memory, not
     * correctness, when it leaks.
     */
    private static void closeClient(Client c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (Throwable t) {
            FileLog.d("CatNetResolver: close failed: " + t);
        }
    }

    /** For logs/support: the gomobile library build id. */
    public static String version() {
        try {
            return Mobile.version();
        } catch (Throwable t) {
            return "unknown";
        }
    }

    // ------------------------------------------------------------------
    // Dev-mode diagnostics: ping, memory/CPU
    // ------------------------------------------------------------------

    /** Human label for the native transport code (see setActiveTransport). */
    public static String activeTransportLabel(int code) {
        switch (code) {
            case 1: return "TCP direct";
            case 2: return "WebSocket (ws)";
            case 3: return "WebSocket over TLS (wss)";
            case 4: return "HTTP long-poll";
            case 5: return "HTTP long-poll (https)";
            default: return "no socket yet";
        }
    }

    /** The transport that will actually be used (after override), or "tcp". */
    public synchronized String getEffectiveTransport() {
        if (transportOverride != null) return transportOverride;
        return resolvedTransport != null ? resolvedTransport : "tcp";
    }

    /**
     * Measure TCP connect time (ms) to the resolved host:port.
     * Blocking — call from a background thread.
     * Returns -1 on failure.
     */
    public long measurePingMs() {
        String host = getResolvedHost();
        int port = getResolvedPort();
        if (host == null || port <= 0) return -1;
        long t0 = android.os.SystemClock.elapsedRealtime();
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress(host, port), 3000);
            return android.os.SystemClock.elapsedRealtime() - t0;
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Formatted memory / thread stats for the dev overlay.
     * Safe to call from any thread.
     */
    public static String getMemoryStats() {
        Runtime rt = Runtime.getRuntime();
        long javaHeap = rt.totalMemory() - rt.freeMemory();
        long javaMax = rt.maxMemory();
        int threads = Thread.activeCount();
        android.app.ActivityManager am = (android.app.ActivityManager)
                ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long availMB = mi.availMem / (1024 * 1024);
        long totalMB = mi.totalMem / (1024 * 1024);
        boolean lowMem = mi.lowMemory;
        return String.format("Java %d/%d MB  ·  threads %d  ·  sys %d/%d MB%s",
                javaHeap / (1024 * 1024), javaMax / (1024 * 1024),
                threads, availMB, totalMB,
                lowMem ? "  ·  LOW" : "");
    }
}
