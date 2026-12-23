package org.telegram.thecat;

import android.graphics.Bitmap;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_cat;
import org.telegram.tgnet.tl.TL_wallet;
import org.telegram.ui.Components.AvatarDrawable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Cat tab's data API: one entry point for every {@code cat.*} and
 * {@code wallet.*} call the panel makes. The page talks to this through
 * {@code CatNative.catCall(callId, method, argsJson)} and receives
 * {@code window.CatResult(callId, ok, json)}.
 *
 * <p>Money is integer nanoton end to end (1 Tomo = 10^9). The page divides for
 * display only; nothing here formats a value that a request could carry back.
 * Stars are whole counts and never mixed with Tomo.
 */
public final class CatApi {

    /** Result callback; on success {@code code}/{@code message} are null. */
    public interface Cb {
        void done(JSONObject data, String code, String message);
    }

    /** A pushed market event; ids only, never a snapshot. */
    public interface MarketListener {
        void onMarketUpdate(JSONObject update);
    }

    private static final CopyOnWriteArrayList<MarketListener> listeners = new CopyOnWriteArrayList<>();

    public static void addMarketListener(MarketListener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public static void removeMarketListener(MarketListener l) {
        listeners.remove(l);
    }

    /** Called from the app module when a cat.marketUpdate arrives. */
    public static void dispatchMarketUpdate(final TL_cat.TL_marketUpdate u) {
        if (u == null) {
            return;
        }
        final JSONObject o;
        try {
            o = new JSONObject();
            o.put("type", u.type);
            o.put("handle", u.handle);
            o.put("listingId", u.listing_id);
            o.put("amount", u.amount);
            o.put("peerId", u.peer_id);
        } catch (JSONException e) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            for (MarketListener l : listeners) {
                l.onMarketUpdate(o);
            }
        });
    }

    private static int account() {
        return UserConfig.selectedAccount;
    }

    /* ── boot snapshot cache ────────────────────────────────────────── */

    /*
     * The page's first screen asks for four reads at once (home document,
     * wallet, app profile, leaderboard). On a cold Cat tab that meant four
     * round-trips before anything rendered, and a 20 s page timeout when the
     * first connection was slow, surfaced to the user as an error.
     *
     * These reads are read-only and safely stale, so the service keeps the
     * last answer per key: a call is answered from memory immediately and, if
     * the entry is older than its TTL, refreshed in the background for the
     * next caller. That is the "prepare data, tell the UI when it is ready"
     * split — the page never waits on a cold round-trip.
     */

    private static final class Snap {
        final JSONObject data;
        final long at;

        Snap(JSONObject data) {
            this.data = data;
            this.at = System.currentTimeMillis();
        }
    }

    private static final HashMap<String, Snap> snaps = new HashMap<>();
    private static int prefetchedAccount = -1;

    /**
     * Snapshots belong to the signed-in user, not the account slot: the slot
     * index is reused after a logout and a login with another number, so
     * keying by it would serve the previous user's wallet and profile.
     */
    private static String snapKey(String key) {
        final TLRPC.User user = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
        final long uid = user != null ? user.id : 0;
        return UserConfig.selectedAccount + ":" + uid + "|" + key;
    }

    private static JSONObject snapGet(String key) {
        synchronized (snaps) {
            final Snap s = snaps.get(snapKey(key));
            return s == null ? null : s.data;
        }
    }

    private static long snapAge(String key) {
        synchronized (snaps) {
            final Snap s = snaps.get(snapKey(key));
            return s == null ? Long.MAX_VALUE : System.currentTimeMillis() - s.at;
        }
    }

    private static void snapPut(String key, JSONObject data) {
        if (key == null || data == null) {
            return;
        }
        synchronized (snaps) {
            snaps.put(snapKey(key), new Snap(data));
        }
    }

    private static void snapDropPrefix(String prefix) {
        final String scopedPrefix = snapKey(prefix);
        synchronized (snaps) {
            final java.util.Iterator<String> it = snaps.keySet().iterator();
            while (it.hasNext()) {
                if (it.next().startsWith(scopedPrefix)) {
                    it.remove();
                }
            }
        }
    }

    /** Drops the reads a money or user action may have changed. */
    private static void invalidateAfterMutation() {
        snapDropPrefix("wallet");
        snapDropPrefix("appProfile:");
        snapDropPrefix("leaderboard:");
    }

    /** Money/user state reads must not survive the action that changed them. */
    private static boolean mutatesBootData(String method) {
        switch (method) {
            case "sell":
            case "cancelListing":
            case "buy":
            case "bid":
            case "withdraw":
            case "acceptBid":
            case "transfer":
            case "callService":
            case "createCheckout":
            case "setGiftPrice":
            case "attachUsername":
            case "detachUsername":
            case "surrender":
                return true;
            default:
                return false;
        }
    }

    /**
     * Answers {@code cb} from the snapshot when one exists. A stale entry also
     * kicks off {@code refresh} (a callback-less read), so the next call and
     * the next tab open see fresh data without this caller waiting for it.
     *
     * @return true when the snapshot answered the call.
     */
    private static boolean fromSnap(String key, long ttlMs, Cb cb, Runnable refresh) {
        final JSONObject data = snapGet(key);
        if (data == null) {
            return false;
        }
        if (snapAge(key) > ttlMs) {
            try {
                refresh.run();
            } catch (Throwable ignored) {
            }
        }
        try {
            // Hand out a copy so a caller can never mutate the snapshot.
            ok(cb, new JSONObject(data.toString()));
        } catch (JSONException e) {
            ok(cb, data);
        }
        return true;
    }

    /**
     * The last wallet snapshot, for the page's first paint. Never blocks and
     * returns null when nothing was read yet.
     */
    public static JSONObject cachedWallet() {
        return snapGet("wallet");
    }

    /** A newer home document landed; never answer a page from an older one. */
    public static void dropHomeSnapshot() {
        snapDropPrefix("homeConfig");
    }

    /**
     * Warms the four reads the Cat tab's first screen needs, in parallel with
     * the WebView's own boot. The network work happens on ConnectionsManager's
     * threads; {@code whenReady} is posted to the UI thread after all four
     * have answered (success or failure), so the host can push the fresh
     * snapshot to a page that is already on screen.
     *
     * <p>Only the first call per account does any work; later calls just run
     * {@code whenReady} immediately on the UI thread.
     */
    public static void prefetchBoot(final Runnable whenReady) {
        final int currentAccount = account();
        if (prefetchedAccount == currentAccount) {
            AndroidUtilities.runOnUIThread(() -> {
                if (whenReady != null) {
                    whenReady.run();
                }
            });
            return;
        }
        prefetchedAccount = currentAccount;
        try {
            final JSONObject profileArgs = new JSONObject();
            profileArgs.put("userId", 0);
            final JSONObject boardArgs = new JSONObject();
            boardArgs.put("kind", 2);
            boardArgs.put("limit", 3);
            final java.util.concurrent.atomic.AtomicInteger left =
                    new java.util.concurrent.atomic.AtomicInteger(4);
            final Cb one = (data, code, message) -> {
                if (left.decrementAndGet() == 0 && whenReady != null) {
                    AndroidUtilities.runOnUIThread(whenReady);
                }
            };
            homeConfig(one);
            wallet(one);
            appProfile(profileArgs, one);
            leaderboard(boardArgs, one);
        } catch (Throwable ignored) {
            if (whenReady != null) {
                AndroidUtilities.runOnUIThread(whenReady);
            }
        }
    }

    private static void send(TLObject req, RequestDelegate cb) {
        ConnectionsManager.getInstance(account()).sendRequest(req, cb);
    }

    private static void post(final Cb cb, final JSONObject data, final String code, final String message) {
        if (cb == null) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> cb.done(data, code, message));
    }

    private static void ok(final Cb cb, final JSONObject data) {
        post(cb, data, null, null);
    }

    private static void fail(final Cb cb, TLRPC.TL_error error) {
        final String code = error != null && error.text != null ? error.text : "UNKNOWN";
        post(cb, null, code, messageFor(code));
    }

    /** Entry point used by the WebView bridge. */
    public static void call(String method, JSONObject args, Cb cb) {
        if (method == null) {
            post(cb, null, "INPUT_REQUEST_INVALID", messageFor("INPUT_REQUEST_INVALID"));
            return;
        }
        if (args == null) {
            args = new JSONObject();
        }
        // The refresh lambdas below capture this; `args` itself is reassigned.
        final JSONObject callArgs = args;
        if (mutatesBootData(method)) {
            invalidateAfterMutation();
        }
        switch (method) {
            // Read-only boot reads answer from the snapshot first; a stale
            // entry refreshes behind the answer instead of blocking the page.
            case "homeConfig":
                if (!fromSnap("homeConfig", 5 * 60_000, cb, () -> homeConfig(null))) {
                    homeConfig(cb);
                }
                break;
            case "wallet":
                if (!fromSnap("wallet", 10_000, cb, () -> wallet(null))) {
                    wallet(cb);
                }
                break;
            case "appProfile": {
                final long uid = callArgs.optLong("userId", 0);
                final String key = "appProfile:" + uid;
                if (!fromSnap(key, 60_000, cb, () -> appProfile(callArgs, null))) {
                    appProfile(callArgs, cb);
                }
                break;
            }
            case "leaderboard": {
                final String key = "leaderboard:" + callArgs.optInt("kind", 0)
                        + ":" + callArgs.optInt("limit", 50);
                if (!fromSnap(key, 45_000, cb, () -> leaderboard(callArgs, null))) {
                    leaderboard(callArgs, cb);
                }
                break;
            }
            case "marketList": marketList(args, cb); break;
            case "marketListing": marketListing(args, cb); break;
            case "sell": sell(args, cb); break;
            case "cancelListing": cancelListing(args, cb); break;
            case "buy": buy(args, cb); break;
            case "bid": bid(args, cb); break;
            case "withdraw": withdraw(args, cb); break;
            case "acceptBid": acceptBid(args, cb); break;
            case "attachUsername": attachUsername(args, cb); break;
            case "myItems": myItems(args, cb); break;
            case "surrender": surrender(args, cb); break;
            case "transactions": transactions(args, cb); break;
            case "transfer": transfer(args, cb); break;
            case "ads": ads(args, cb); break;
            case "myAds": myAds(cb); break;
            case "buyAd": buyAd(args, cb); break;
            case "cancelAd": cancelAd(args, cb); break;
            case "callService": callService(args, cb); break;
            case "createCheckout": createCheckout(args, cb); break;
            case "resolveUser": resolveUser(args, cb); break;
            case "getUsers": getUsers(args, cb); break;
            case "searchPeers": searchPeers(args, cb); break;
            case "avatar": avatar(args, cb); break;
            case "myUsernames": myUsernames(cb); break;
            case "attachTargets": attachTargets(cb); break;
            case "detachUsername": detachUsername(args, cb); break;
            case "takebackQuote": takebackQuote(cb); break;
            case "feeQuote": feeQuote(args, cb); break;
            case "takeback": takeback(args, cb); break;
            case "myGifts": myGifts(args, cb); break;
            case "setGiftPrice": setGiftPrice(args, cb); break;
            case "invite": invite(cb); break;
            case "applyInviteCode": applyInviteCode(args, cb); break;
            default:
                post(cb, null, "METHOD_NOT_FOUND", "این قابلیت روی این نسخه فعال نیست");
        }
    }

    /* ── home ───────────────────────────────────────────────────────── */

    private static void homeConfig(final Cb cb) {
        final TL_cat.TL_cat_getHomeConfig req = new TL_cat.TL_cat_getHomeConfig();
        send(req, (response, error) -> {
            if (error == null && response instanceof TL_cat.TL_homeConfig) {
                final JSONObject cfg = jsonValueToJson(((TL_cat.TL_homeConfig) response).config);
                if (cfg != null) {
                    CatHomeConfig.store(cfg.toString());
                    // The page must see the same document the app pushes: the
                    // server JSON with the flavor policy (features.market,
                    // hideWallet) folded in. Returning the raw config let a
                    // page refresh undo that policy.
                    final JSONObject effective = effectiveConfig(cfg);
                    snapPut("homeConfig", effective);
                    ok(cb, effective);
                    return;
                }
            }
            // The stored appConfig document is the same subtree; a panel read
            // must not go blank just because this one call failed.
            final String stored = CatHomeConfig.effectiveJson();
            if (stored != null) {
                try {
                    final JSONObject doc = new JSONObject(stored);
                    snapPut("homeConfig", doc);
                    ok(cb, doc);
                    return;
                } catch (JSONException ignored) {
                }
            }
            if (error != null) {
                fail(cb, error);
            } else {
                ok(cb, new JSONObject());
            }
        });
    }

    /** The stored document after {@link CatHomeConfig#effectiveJson()} policy. */
    private static JSONObject effectiveConfig(JSONObject fallback) {
        final String effective = CatHomeConfig.effectiveJson();
        if (effective != null) {
            try {
                return new JSONObject(effective);
            } catch (JSONException ignored) {
            }
        }
        return fallback;
    }

    /* ── market ─────────────────────────────────────────────────────── */

    private static void marketList(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getMarketList req = new TL_cat.TL_cat_getMarketList();
        final String q = args.optString("q", "");
        req.q = q.isEmpty() ? null : q;
        req.kind = args.optInt("kind", 0);
        req.sort = args.optInt("sort", 0);
        req.offset = Math.max(0, args.optInt("offset", 0));
        req.limit = args.optInt("limit", 50);
        req.seller_id = args.optLong("sellerId", 0);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_marketListings)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            ok(cb, listingsJson((TL_cat.TL_marketListings) response));
        });
    }

    private static void marketListing(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getMarketListing req = new TL_cat.TL_cat_getMarketListing();
        req.id = args.optLong("id", 0);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_marketListing)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            ok(cb, listingJson((TL_cat.TL_marketListing) response));
        });
    }

    private static void sell(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_sellMarketItem req = new TL_cat.TL_cat_sellMarketItem();
        req.id = args.optLong("id", 0);
        req.price = args.optLong("price", 0);
        req.sale_mode = args.optInt("saleMode", 0);
        req.ends_at = args.optInt("endsAt", 0);
        send(req, listingAction(cb));
    }

    private static void cancelListing(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_cancelMarketItem req = new TL_cat.TL_cat_cancelMarketItem();
        req.id = args.optLong("id", 0);
        send(req, listingAction(cb));
    }

    private static void buy(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_buyMarketItem req = new TL_cat.TL_cat_buyMarketItem();
        req.id = args.optLong("id", 0);
        send(req, listingAction(cb));
    }

    private static void bid(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_bidMarketItem req = new TL_cat.TL_cat_bidMarketItem();
        req.id = args.optLong("id", 0);
        req.amount = args.optLong("amount", 0);
        send(req, listingAction(cb));
    }

    private static void withdraw(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_withdrawBid req = new TL_cat.TL_cat_withdrawBid();
        req.id = args.optLong("id", 0);
        send(req, listingAction(cb));
    }

    private static void acceptBid(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_acceptBid req = new TL_cat.TL_cat_acceptBid();
        req.id = args.optLong("id", 0);
        send(req, listingAction(cb));
    }

    private static void attachUsername(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_attachUsername req = new TL_cat.TL_cat_attachUsername();
        req.username = args.optString("username", "");
        req.target = args.optInt("target", 0);
        req.channel_id = args.optLong("channelId", 0);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_cat_boolResult)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            try {
                final JSONObject o = new JSONObject();
                o.put("ok", ((TL_cat.TL_cat_boolResult) response).value);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void myItems(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getMyMarketItems req = new TL_cat.TL_cat_getMyMarketItems();
        req.offset = Math.max(0, args.optInt("offset", 0));
        req.limit = args.optInt("limit", 50);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_marketListings)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            ok(cb, listingsJson((TL_cat.TL_marketListings) response));
        });
    }

    private static void surrender(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_surrenderUsername req = new TL_cat.TL_cat_surrenderUsername();
        req.username = args.optString("username", "");
        req.price = args.optLong("price", 0);
        send(req, listingAction(cb));
    }

    private static RequestDelegate listingAction(final Cb cb) {
        return (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_marketListing)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            // A trade moved money and items: drop any read that predates it.
            invalidateAfterMutation();
            ok(cb, listingJson((TL_cat.TL_marketListing) response));
        };
    }

    /* ── wallet ─────────────────────────────────────────────────────── */

    private static void wallet(final Cb cb) {
        final TL_cat.TL_cat_getWallet req = new TL_cat.TL_cat_getWallet();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_cat_wallet)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_cat_wallet w = (TL_cat.TL_cat_wallet) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("address", w.address != null ? w.address : "");
                putNano(o, "balance", w.balance);
                putNano(o, "held", w.held);
                snapPut("wallet", o);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void transactions(JSONObject args, final Cb cb) {
        final TL_wallet.TL_wallet_getTransactions req = new TL_wallet.TL_wallet_getTransactions();
        req.inbound = args.optBoolean("inbound", false);
        req.outbound = args.optBoolean("outbound", false);
        req.offset = args.optString("offset", "");
        req.limit = args.optInt("limit", 50);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_wallet.TL_wallet_transactions)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_wallet.TL_wallet_transactions t = (TL_wallet.TL_wallet_transactions) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("balance", t.balance);
                o.put("nextOffset", t.next_offset != null ? t.next_offset : "");
                final JSONArray items = new JSONArray();
                for (TL_wallet.WalletTransaction tx : t.transactions) {
                    items.put(transactionJson(tx, t));
                }
                o.put("items", items);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static JSONObject transactionJson(TL_wallet.WalletTransaction tx, TL_wallet.TL_wallet_transactions all)
            throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("id", tx.id != null ? tx.id : "");
        o.put("incoming", tx.incoming);
        o.put("gasless", tx.gasless);
        o.put("failed", tx.failed);
        o.put("amount", tx.amount);
        o.put("fee", tx.fee);
        o.put("date", tx.date);
        o.put("comment", tx.comment != null ? tx.comment : "");
        o.put("txHash", tx.tx_hash != null ? tx.tx_hash : "");
        long peerId = 0;
        String peerName = "";
        String peerUsername = "";
        String address = "";
        if (tx.peer instanceof TL_wallet.TL_walletTransactionPeerUser) {
            final TL_wallet.TL_walletTransactionPeerUser p = (TL_wallet.TL_walletTransactionPeerUser) tx.peer;
            peerId = p.user_id;
            address = p.address != null ? p.address : "";
            final TLRPC.User u = findUser(all.users, p.user_id);
            peerName = u != null ? UserObject.getUserName(u) : "";
            if (u != null) {
                final String un = UserObject.getPublicUsername(u);
                peerUsername = un != null ? un : "";
            }
        } else if (tx.peer instanceof TL_wallet.TL_walletTransactionPeerAddress) {
            address = ((TL_wallet.TL_walletTransactionPeerAddress) tx.peer).address;
        } else if (tx.peer instanceof TL_wallet.TL_walletTransactionPeerOnramp) {
            final TL_wallet.TL_walletTransactionPeerOnramp p = (TL_wallet.TL_walletTransactionPeerOnramp) tx.peer;
            address = p.address;
            peerName = p.provider_name;
        } else if (tx.peer instanceof TL_wallet.TL_walletTransactionPeerChannel) {
            final TL_wallet.TL_walletTransactionPeerChannel p = (TL_wallet.TL_walletTransactionPeerChannel) tx.peer;
            peerId = p.channel_id;
            address = p.address;
            final TLRPC.Chat c = findChat(all.chats, p.channel_id);
            peerName = c != null ? c.title : "";
        } else if (tx.peer instanceof TL_wallet.TL_walletTransactionPeerTelegramGift) {
            peerName = "هدیه";
        }
        o.put("peerId", peerId);
        o.put("peerName", peerName);
        o.put("peerUsername", peerUsername);
        o.put("address", address != null ? address : "");
        return o;
    }

    private static TLRPC.User findUser(ArrayList<TLRPC.User> users, long id) {
        for (TLRPC.User u : users) {
            if (u.id == id) {
                return u;
            }
        }
        return MessagesController.getInstance(account()).getUser(id);
    }

    private static TLRPC.Chat findChat(ArrayList<TLRPC.Chat> chats, long id) {
        for (TLRPC.Chat c : chats) {
            if (c.id == id) {
                return c;
            }
        }
        return MessagesController.getInstance(account()).getChat(id);
    }

    private static void transfer(JSONObject args, final Cb cb) {
        final long toId = args.optLong("toUserId", 0);
        final String toUsername = args.optString("toUsername", "").trim();
        final long amount = args.optLong("amount", 0);
        final String comment = args.optString("comment", "");
        if (toId != 0) {
            sendTransfer(toId, amount, comment, cb);
            return;
        }
        if (toUsername.isEmpty()) {
            post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
            return;
        }
        final TLRPC.User cached = MessagesController.getInstance(account()).getUser(toUsername);
        if (cached != null) {
            sendTransfer(cached.id, amount, comment, cb);
            return;
        }
        final TLRPC.TL_contacts_resolveUsername req = new TLRPC.TL_contacts_resolveUsername();
        req.username = toUsername.replace("@", "");
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TLRPC.TL_contacts_resolvedPeer)) {
                post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
                return;
            }
            final TLRPC.TL_contacts_resolvedPeer peer = (TLRPC.TL_contacts_resolvedPeer) response;
            if (!(peer.peer instanceof TLRPC.TL_peerUser) || peer.users.isEmpty()) {
                post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
                return;
            }
            final TLRPC.User user = peer.users.get(0);
            MessagesController.getInstance(account()).putUser(user, false);
            sendTransfer(user.id, amount, comment, cb);
        });
    }

    private static void sendTransfer(long toId, long amount, String comment, final Cb cb) {
        final TLRPC.User user = MessagesController.getInstance(account()).getUser(toId);
        if (user == null || user.access_hash == 0) {
            post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
            return;
        }
        final TL_cat.TL_tomo_transferPayload payload = new TL_cat.TL_tomo_transferPayload();
        payload.amount = amount;
        payload.comment = comment != null ? comment : "";
        final SerializedData data = new SerializedData();
        payload.serializeToStream(data);
        final byte[] bytes = data.toByteArray();

        final TL_wallet.TL_wallet_sendTransfer req = new TL_wallet.TL_wallet_sendTransfer();
        req.data_normal = bytes;
        req.user_id = MessagesController.getInstance(account()).getInputUser(user);
        req.random_id = org.telegram.messenger.Utilities.random.nextLong();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            try {
                invalidateAfterMutation();
                final JSONObject o = new JSONObject();
                o.put("ok", true);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /* ── leaderboard and profile ────────────────────────────────────── */

    private static void leaderboard(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getLeaderboard req = new TL_cat.TL_cat_getLeaderboard();
        req.kind = args.optInt("kind", 0);
        req.limit = args.optInt("limit", 50);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_leaderboard)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_leaderboard b = (TL_cat.TL_leaderboard) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("kind", b.kind);
                final JSONArray entries = new JSONArray();
                for (TL_cat.TL_leaderboardEntry e : b.entries) {
                    final JSONObject x = new JSONObject();
                    x.put("rank", e.rank);
                    x.put("userId", e.user_id);
                    x.put("value", e.value);
                    entries.put(x);
                }
                o.put("entries", entries);
                snapPut("leaderboard:" + req.kind + ":" + req.limit, o);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void appProfile(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getAppProfile req = new TL_cat.TL_cat_getAppProfile();
        req.user_id = args.optLong("userId", 0);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_appProfile)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_appProfile p = (TL_cat.TL_appProfile) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("userId", p.user_id);
                o.put("starsBalance", p.stars_balance);
                o.put("score", p.score);
                o.put("wins", p.wins);
                snapPut("appProfile:" + req.user_id, o);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /* ── ads ────────────────────────────────────────────────────────── */

    private static void ads(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getAds req = new TL_cat.TL_cat_getAds();
        req.slot = args.optString("slot", "home_ads");
        req.offset = Math.max(0, args.optInt("offset", 0));
        req.limit = args.optInt("limit", 20);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_ads)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_ads a = (TL_cat.TL_ads) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("slot", a.slot != null ? a.slot : "");
                o.put("total", a.total);
                final JSONArray items = new JSONArray();
                for (TL_cat.TL_ad ad : a.items) {
                    items.put(adJson(ad));
                }
                o.put("items", items);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void myAds(final Cb cb) {
        final TL_cat.TL_cat_getMyAds req = new TL_cat.TL_cat_getMyAds();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_ads)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_ads a = (TL_cat.TL_ads) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("slot", a.slot != null ? a.slot : "");
                o.put("total", a.total);
                final JSONArray items = new JSONArray();
                for (TL_cat.TL_ad ad : a.items) {
                    items.put(adJson(ad));
                }
                o.put("items", items);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void buyAd(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_buyAd req = new TL_cat.TL_cat_buyAd();
        req.kind = args.optInt("kind", 0);
        req.handle = args.optString("handle", "");
        req.listing_id = args.optLong("listingId", 0);
        req.days = args.optInt("days", 1);
        send(req, adAction(cb));
    }

    private static void cancelAd(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_cancelAd req = new TL_cat.TL_cat_cancelAd();
        req.ad_id = args.optLong("adId", 0);
        send(req, adAction(cb));
    }

    private static RequestDelegate adAction(final Cb cb) {
        return (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_ad)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            try {
                ok(cb, adJson((TL_cat.TL_ad) response));
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        };
    }

    private static JSONObject adJson(TL_cat.TL_ad ad) throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("adId", ad.ad_id);
        o.put("kind", ad.kind);
        o.put("ownerId", ad.owner_id);
        o.put("handle", ad.handle != null ? ad.handle : "");
        o.put("link", ad.link != null ? ad.link : "");
        o.put("slot", ad.slot != null ? ad.slot : "");
        o.put("endsAt", ad.ends_at);
        o.put("spendTomo", ad.spend_tomo);
        return o;
    }

    /* ── services ───────────────────────────────────────────────────── */

    /** The server refuses checkout until fulfillment exists; the page shows «به‌زودی». */
    private static void createCheckout(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_createCheckout req = new TL_cat.TL_cat_createCheckout();
        req.service_id = args.optString("serviceId", "");
        req.product = args.optString("product", "");
        req.amount = args.optLong("amount", 0);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_checkout)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_checkout c = (TL_cat.TL_checkout) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("url", c.url != null ? c.url : "");
                o.put("returnUrl", c.return_url != null ? c.return_url : "");
                o.put("ref", c.ref != null ? c.ref : "");
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void callService(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_callService req = new TL_cat.TL_cat_callService();
        req.service = args.optString("service", "");
        req.method = args.optString("method", "");
        try {
            req.payload = jsonToJsonValue(args.isNull("payload") ? null : args.get("payload"));
        } catch (JSONException e) {
            req.payload = new TLRPC.TL_jsonNull();
        }
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_serviceCall)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TLRPC.JSONValue value = ((TL_cat.TL_serviceCall) response).payload;
            try {
                final JSONObject o = new JSONObject();
                o.put("payload", jsonValueToJson(value));
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /* ── users ──────────────────────────────────────────────────────── */

    private static void resolveUser(JSONObject args, final Cb cb) {
        final long id = args.optLong("userId", 0);
        String username = args.optString("username", "").trim();
        if (username.startsWith("@")) {
            username = username.substring(1);
        }
        if (id != 0) {
            final TLRPC.User u = MessagesController.getInstance(account()).getUser(id);
            if (u != null) {
                try {
                    ok(cb, userJson(u));
                } catch (JSONException e) {
                    post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                }
                return;
            }
            fetchUsers(new long[]{id}, (users, error) -> {
                if (error != null) {
                    fail(cb, error);
                    return;
                }
                for (TLRPC.User user : users) {
                    if (user.id == id) {
                        try {
                            ok(cb, userJson(user));
                        } catch (JSONException e) {
                            post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                        }
                        return;
                    }
                }
                post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
            });
            return;
        }
        if (username.isEmpty()) {
            post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
            return;
        }
        final TLRPC.User cached = MessagesController.getInstance(account()).getUser(username);
        if (cached != null) {
            try {
                ok(cb, userJson(cached));
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
            return;
        }
        final TLRPC.TL_contacts_resolveUsername req = new TLRPC.TL_contacts_resolveUsername();
        req.username = username.replace("@", "");
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TLRPC.TL_contacts_resolvedPeer)) {
                post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
                return;
            }
            final TLRPC.TL_contacts_resolvedPeer peer = (TLRPC.TL_contacts_resolvedPeer) response;
            for (TLRPC.User u : peer.users) {
                MessagesController.getInstance(account()).putUser(u, false);
            }
            if (peer.users.isEmpty()) {
                post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
                return;
            }
            try {
                ok(cb, userJson(peer.users.get(0)));
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private interface UsersCb {
        void done(ArrayList<TLRPC.User> users, TLRPC.TL_error error);
    }

    private static void fetchUsers(long[] ids, final UsersCb cb) {
        final TLRPC.TL_users_getUsers req = new TLRPC.TL_users_getUsers();
        final MessagesController mc = MessagesController.getInstance(account());
        for (long id : ids) {
            if (id == 0) {
                continue;
            }
            final TLRPC.User known = mc.getUser(id);
            if (known != null) {
                req.id.add(mc.getInputUser(known));
            } else {
                // The board carries ids only; a bare id (access_hash 0) is the
                // most a client can send, and the server resolves it if it can.
                final TLRPC.TL_inputUser input = new TLRPC.TL_inputUser();
                input.user_id = id;
                input.access_hash = 0;
                req.id.add(input);
            }
        }
        send(req, (response, error) -> {
            if (error != null) {
                cb.done(null, error);
                return;
            }
            // users.getUsers answers with a bare Vector<User>, not TL_users.
            final ArrayList<TLRPC.User> users = new ArrayList<>();
            if (response instanceof TLRPC.TL_users) {
                users.addAll(((TLRPC.TL_users) response).users);
            } else if (response instanceof org.telegram.tgnet.Vector) {
                for (Object o : ((org.telegram.tgnet.Vector<?>) response).objects) {
                    if (o instanceof TLRPC.User) {
                        users.add((TLRPC.User) o);
                    }
                }
            }
            for (TLRPC.User u : users) {
                mc.putUser(u, false);
            }
            cb.done(users, null);
        });
    }

    private static void getUsers(JSONObject args, final Cb cb) {
        final JSONArray ids = args.optJSONArray("ids");
        if (ids == null || ids.length() == 0) {
            ok(cb, new JSONObject());
            return;
        }
        final long[] list = new long[ids.length()];
        for (int i = 0; i < ids.length(); i++) {
            list[i] = ids.optLong(i, 0);
        }
        fetchUsers(list, (users, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            final JSONArray out = new JSONArray();
            for (TLRPC.User u : users) {
                try {
                    out.put(userJson(u));
                } catch (JSONException ignored) {
                }
            }
            try {
                final JSONObject o = new JSONObject();
                o.put("users", out);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static JSONObject userJson(TLRPC.User u) throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("id", u.id);
        o.put("name", UserObject.getUserName(u));
        final String username = UserObject.getPublicUsername(u);
        o.put("username", username != null ? username : "");
        return o;
    }

    /** Recipient autocomplete: the phone's own contacts first, then the server. */
    private static void searchPeers(JSONObject args, final Cb cb) {
        final String raw = args.optString("q", "").trim();
        final int limit = Math.max(1, Math.min(50, args.optInt("limit", 20)));
        final String q = raw.replace("@", "");
        if (q.length() < 2) {
            ok(cb, emptyItems());
            return;
        }
        // Local matches come from the app's own database, so someone you have
        // chatted with shows up without a round trip — including by exact id.
        final JSONArray local = localPeerMatches(q, limit);
        if (q.length() < 3 || !q.matches("[a-zA-Z0-9_]+")) {
            if (local.length() > 0) {
                try {
                    final JSONObject out = new JSONObject();
                    out.put("items", local);
                    ok(cb, out);
                } catch (JSONException ignored) {
                    ok(cb, emptyItems());
                }
                return;
            }
            ok(cb, emptyItems());
            return;
        }
        final TLRPC.TL_contacts_search req = new TLRPC.TL_contacts_search();
        req.q = q;
        req.limit = limit;
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TLRPC.TL_contacts_found)) {
                ok(cb, emptyItems());
                return;
            }
            final TLRPC.TL_contacts_found found = (TLRPC.TL_contacts_found) response;
            final MessagesController mc = MessagesController.getInstance(account());
            try {
                final JSONArray items = new JSONArray();
                final java.util.HashSet<Long> seen = new java.util.HashSet<>();
                final long self = UserConfig.getInstance(account()).getClientUserId();
                for (int i = 0; i < local.length(); i++) {
                    items.put(local.get(i));
                    seen.add(local.getJSONObject(i).optLong("id"));
                }
                for (TLRPC.User u : found.users) {
                    if (u.id == self || seen.contains(u.id)) {
                        continue;
                    }
                    mc.putUser(u, false);
                    items.put(peerJson(u));
                    seen.add(u.id);
                }
                if (items.length() == 0 && q.matches("[a-zA-Z][a-zA-Z0-9_]{2,}")) {
                    resolveUsername(q, cb);
                    return;
                }
                final JSONObject out = new JSONObject();
                out.put("items", items);
                ok(cb, out);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /**
     * localPeerMatches searches what the app already has: contacts, cached
     * users by name/username, and an exact id. It is what makes the list show
     * people you have chatted with even when the server is not queried.
     */
    private static JSONArray localPeerMatches(String q, int limit) {
        final JSONArray items = new JSONArray();
        final MessagesController mc = MessagesController.getInstance(account());
        final long self = UserConfig.getInstance(account()).getClientUserId();
        final java.util.HashSet<Long> seen = new java.util.HashSet<>();
        final String needle = q.toLowerCase();
        try {
            if (q.matches("\\d+")) {
                final TLRPC.User byId = mc.getUser(Long.parseLong(q));
                if (byId != null && byId.id != self) {
                    items.put(peerJson(byId));
                    seen.add(byId.id);
                }
            }
            final TLRPC.User byUsername = mc.getUser(q);
            if (byUsername != null && byUsername.id != self && !seen.contains(byUsername.id)) {
                items.put(peerJson(byUsername));
                seen.add(byUsername.id);
            }
            for (TLRPC.TL_contact contact : ContactsController.getInstance(account()).contacts) {
                if (items.length() >= limit) {
                    break;
                }
                final TLRPC.User user = mc.getUser(contact.user_id);
                if (user == null || user.id == self || seen.contains(user.id)) {
                    continue;
                }
                if (!userMatches(user, needle)) {
                    continue;
                }
                items.put(peerJson(user));
                seen.add(user.id);
            }
        } catch (JSONException ignored) {
        }
        return items;
    }

    private static boolean userMatches(TLRPC.User user, String needle) {
        final String name = UserObject.getUserName(user);
        if (name != null && name.toLowerCase().contains(needle)) {
            return true;
        }
        for (TLRPC.TL_username username : user.usernames) {
            if (username.active && username.username != null && username.username.toLowerCase().contains(needle)) {
                return true;
            }
        }
        final String publicUsername = UserObject.getPublicUsername(user);
        return publicUsername != null && publicUsername.toLowerCase().contains(needle);
    }

    private static JSONObject emptyItems() {
        final JSONObject out = new JSONObject();
        try {
            out.put("items", new JSONArray());
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static void resolveUsername(String username, final Cb cb) {
        final TLRPC.TL_contacts_resolveUsername req = new TLRPC.TL_contacts_resolveUsername();
        req.username = username;
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TLRPC.TL_contacts_resolvedPeer)) {
                ok(cb, emptyItems());
                return;
            }
            final TLRPC.TL_contacts_resolvedPeer peer = (TLRPC.TL_contacts_resolvedPeer) response;
            try {
                final JSONArray items = new JSONArray();
                for (TLRPC.User u : peer.users) {
                    MessagesController.getInstance(account()).putUser(u, false);
                    items.put(peerJson(u));
                }
                final JSONObject out = new JSONObject();
                out.put("items", items);
                ok(cb, out);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static JSONObject peerJson(TLRPC.User u) throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("id", u.id);
        o.put("name", UserObject.getUserName(u));
        String username = null;
        for (TLRPC.TL_username un : u.usernames) {
            if (un.active && un.username != null && !un.username.isEmpty()) {
                username = un.username;
                break;
            }
        }
        if (username == null) {
            username = UserObject.getPublicUsername(u);
        }
        o.put("username", username != null ? username : "");
        o.put("photo", u.photo != null);
        o.put("kind", "user");
        return o;
    }

    private static final HashMap<Long, String> avatarCache = new HashMap<>();

    /** Small profile photo as a data URI; "{}" means no photo (use initials). */
    private static void avatar(JSONObject args, final Cb cb) {
        final long id = args.optLong("userId", 0);
        if (id == 0) {
            post(cb, null, "PEER_ID_INVALID", messageFor("PEER_ID_INVALID"));
            return;
        }
        synchronized (avatarCache) {
            if (avatarCache.containsKey(id)) {
                try {
                    ok(cb, new JSONObject().put("dataUrl", avatarCache.get(id)));
                } catch (JSONException ignored) {
                }
                return;
            }
        }
        final TLRPC.User user = MessagesController.getInstance(account()).getUser(id);
        if (user == null || user.photo == null) {
            synchronized (avatarCache) {
                avatarCache.put(id, "");
            }
            try {
                ok(cb, new JSONObject().put("dataUrl", ""));
            } catch (JSONException ignored) {
            }
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            final ImageReceiver receiver = new ImageReceiver();
            final AtomicBoolean done = new AtomicBoolean(false);
            receiver.setDelegate((r, set, thumb, memCache) -> {
                if (!set || thumb || !done.compareAndSet(false, true)) {
                    return;
                }
                String data = "";
                final Bitmap bitmap = r.getBitmap();
                if (bitmap != null) {
                    final ByteArrayOutputStream os = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, os);
                    data = "data:image/jpeg;base64,"
                            + Base64.encodeToString(os.toByteArray(), Base64.NO_WRAP);
                }
                synchronized (avatarCache) {
                    avatarCache.put(id, data);
                }
                r.clearImage();
                try {
                    ok(cb, new JSONObject().put("dataUrl", data));
                } catch (JSONException ignored) {
                }
            });
            receiver.setImage(ImageLocation.getForUser(user, ImageLocation.TYPE_SMALL), "100_100",
                    new AvatarDrawable(user), null, user, 0);
            AndroidUtilities.runOnUIThread(() -> {
                if (done.compareAndSet(false, true)) {
                    synchronized (avatarCache) {
                        avatarCache.put(id, "");
                    }
                    try {
                        ok(cb, new JSONObject().put("dataUrl", ""));
                    } catch (JSONException ignored) {
                    }
                    receiver.clearImage();
                }
            }, 2500);
        });
    }

    private static void myUsernames(final Cb cb) {
        final TL_cat.TL_cat_getMyUsernames req = new TL_cat.TL_cat_getMyUsernames();
        send(req, (response, error) -> {
            if (error == null && response instanceof TL_cat.TL_myUsernames) {
                final TL_cat.TL_myUsernames list = (TL_cat.TL_myUsernames) response;
                try {
                    final JSONObject o = new JSONObject();
                    final JSONArray names = new JSONArray();
                    for (String n : list.usernames) {
                        names.put(n);
                    }
                    final JSONArray entries = new JSONArray();
                    for (TL_cat.TL_myUsernameEntry e : list.entries) {
                        entries.put(myUsernameEntryJson(e));
                    }
                    o.put("usernames", names);
                    o.put("entries", entries);
                    ok(cb, o);
                    return;
                } catch (JSONException ignored) {
                }
            }
            myUsernamesFromAccount(cb);
        });
    }

    /** Old servers lack cat.getMyUsernames; the account vector still answers. */
    private static void myUsernamesFromAccount(final Cb cb) {
        final TLRPC.User user = UserConfig.getInstance(account()).getCurrentUser();
        try {
            final JSONObject o = new JSONObject();
            final JSONArray list = new JSONArray();
            if (user != null) {
                for (TLRPC.TL_username un : user.usernames) {
                    if (un.active && un.username != null) {
                        list.put(un.username);
                    }
                }
                if (list.length() == 0 && user.username != null && !user.username.isEmpty()) {
                    list.put(user.username);
                }
            }
            o.put("usernames", list);
            o.put("entries", new JSONArray());
            ok(cb, o);
        } catch (JSONException e) {
            post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
        }
    }

    private static JSONObject myUsernameEntryJson(TL_cat.TL_myUsernameEntry e) throws JSONException {
        final JSONObject o = new JSONObject();
        o.put("username", e.username != null ? e.username : "");
        o.put("source", e.source != null ? e.source : "user");
        o.put("peerId", e.peer_id);
        o.put("title", e.title != null ? e.title : "");
        o.put("feePercent", e.fee_percent);
        o.put("canSurrender", e.can_surrender);
        o.put("collectible", e.collectible);
        o.put("reason", e.reason != null ? e.reason : "");
        return o;
    }

    /** Places a collectible name may be attached to; the account comes first. */
    private static void attachTargets(final Cb cb) {
        final TL_cat.TL_cat_getAttachTargets req = new TL_cat.TL_cat_getAttachTargets();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_attachTargets)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            try {
                final JSONArray items = new JSONArray();
                for (TL_cat.TL_attachTarget t : ((TL_cat.TL_attachTargets) response).items) {
                    final JSONObject o = new JSONObject();
                    o.put("kind", t.kind);
                    o.put("id", t.id);
                    o.put("title", t.title != null ? t.title : "");
                    o.put("username", t.username != null ? t.username : "");
                    items.put(o);
                }
                ok(cb, new JSONObject().put("items", items));
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void detachUsername(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_detachUsername req = new TL_cat.TL_cat_detachUsername();
        req.username = args.optString("username", "");
        send(req, boolAction(cb));
    }

    private static void takebackQuote(final Cb cb) {
        final TL_cat.TL_cat_getTakebackQuote req = new TL_cat.TL_cat_getTakebackQuote();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_takebackQuote)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_takebackQuote q = (TL_cat.TL_takebackQuote) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("purchasePrice", q.purchase_price);
                o.put("gasFee", q.gas_fee);
                o.put("total", q.purchase_price + q.gas_fee);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /**
     * The exact network fee a body of the given kind and canonical size would
     * cost if the caller signed it now. The transfer dialog asks this before it
     * submits so the user sees the real fee, not a guess; a ledger with no
     * schedule answers fee=0, active=false and the dialog shows "رایگان".
     */
    private static void feeQuote(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_getTomoFeeQuote req = new TL_cat.TL_cat_getTomoFeeQuote();
        req.kind = args.optString("kind", "transfer");
        req.bytes = args.optInt("bytes", 0);
        // For a transfer, pass the real fields so the server builds and measures
        // the exact body: the fee is then the figure the chain will charge, not
        // an estimate from a byte count the page guessed.
        final String to = args.optString("to", "");
        if (!to.isEmpty()) {
            req.to = to;
            req.flags |= 1;
        }
        if (args.has("amount")) {
            req.amount = args.optLong("amount", 0);
            req.flags |= 2;
        }
        final String comment = args.optString("comment", "");
        if (!comment.isEmpty()) {
            req.comment = comment;
            req.flags |= 4;
        }
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_tomoFeeQuote)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_tomoFeeQuote q = (TL_cat.TL_tomoFeeQuote) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("kind", q.kind != null ? q.kind : "");
                o.put("fee", q.fee);
                o.put("feePayer", q.fee_payer != null ? q.fee_payer : "");
                o.put("schedule", q.schedule);
                o.put("active", q.active);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void takeback(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_takebackUsername req = new TL_cat.TL_cat_takebackUsername();
        req.username = args.optString("username", "");
        send(req, boolAction(cb));
    }

    private static RequestDelegate boolAction(final Cb cb) {
        return (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_cat_boolResult)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            try {
                ok(cb, new JSONObject().put("ok", ((TL_cat.TL_cat_boolResult) response).value));
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        };
    }

    /* ── invite ─────────────────────────────────────────────────────── */

    /* ── gifts ──────────────────────────────────────────────────────── */

    /**
     * The caller's saved gifts (the ones the panel can put on sale). Only the
     * fields the page renders are projected: the saved reference, the gift's
     * identity, its price and which lifecycle actions are unlocked.
     */
    private static void myGifts(JSONObject args, final Cb cb) {
        final TL_stars.getSavedStarGifts req = new TL_stars.getSavedStarGifts();
        req.peer = new TLRPC.TL_inputPeerSelf();
        req.offset = args.optString("offset", "");
        req.limit = args.optInt("limit", 50);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_stars.TL_payments_savedStarGifts)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_stars.TL_payments_savedStarGifts page = (TL_stars.TL_payments_savedStarGifts) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("count", page.count);
                o.put("nextOffset", page.next_offset != null ? page.next_offset : "");
                final JSONArray items = new JSONArray();
                for (TL_stars.SavedStarGift saved : page.gifts) {
                    final JSONObject x = new JSONObject();
                    x.put("savedId", saved.saved_id);
                    x.put("msgId", saved.msg_id);
                    x.put("date", saved.date);
                    x.put("canResell", saved.can_resell_at);
                    x.put("canExport", saved.can_export_at);
                    x.put("canTransfer", saved.can_transfer_at);
                    if (saved.gift != null) {
                        x.put("giftId", saved.gift.id);
                        x.put("title", saved.gift.title != null ? saved.gift.title : "");
                        x.put("stars", saved.gift.stars);
                        x.put("convertStars", saved.gift.convert_stars);
                    }
                    items.put(x);
                }
                o.put("items", items);
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /** Lists a gift for resale at {@code stars}, or delists it when 0. */
    private static void setGiftPrice(JSONObject args, final Cb cb) {
        final int msgId = args.optInt("msgId", 0);
        final long stars = args.optLong("stars", 0);
        if (msgId == 0 || stars < 0) {
            post(cb, null, "INPUT_REQUEST_INVALID", messageFor("INPUT_REQUEST_INVALID"));
            return;
        }
        final TL_stars.updateStarGiftPrice req = new TL_stars.updateStarGiftPrice();
        final TL_stars.TL_inputSavedStarGiftUser ref = new TL_stars.TL_inputSavedStarGiftUser();
        ref.msg_id = msgId;
        req.stargift = ref;
        req.resell_amount = TL_stars.StarsAmount.ofStars(stars);
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            try {
                ok(cb, new JSONObject().put("listed", stars > 0).put("stars", stars));
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void invite(final Cb cb) {
        final TL_cat.TL_cat_getInvite req = new TL_cat.TL_cat_getInvite();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_cat_invite)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_cat_invite inv = (TL_cat.TL_cat_invite) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("code", inv.code != null ? inv.code : "");
                o.put("link", inv.link != null ? inv.link : "");
                o.put("active", inv.active);
                o.put("applied", inv.applied != 0);
                o.put("reward", inv.reward);
                o.put("appliedCode", inv.applied_code != null ? inv.applied_code : "");
                final JSONArray milestones = new JSONArray();
                for (TL_cat.TL_inviteMilestone m : inv.milestones) {
                    final JSONObject x = new JSONObject();
                    x.put("count", m.count);
                    x.put("currency", m.currency != null ? m.currency : "");
                    x.put("amount", m.amount);
                    milestones.put(x);
                }
                o.put("milestones", milestones);
                final JSONArray friends = new JSONArray();
                for (TL_cat.TL_inviteFriend f : inv.friends) {
                    final JSONObject x = new JSONObject();
                    x.put("name", f.name != null ? f.name : "");
                    x.put("active", f.active != 0);
                    x.put("points", f.points);
                    friends.put(x);
                }
                o.put("friends", friends);
                o.put("total", friends.length());
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    private static void applyInviteCode(JSONObject args, final Cb cb) {
        final TL_cat.TL_cat_applyInviteCode req = new TL_cat.TL_cat_applyInviteCode();
        req.code = args.optString("code", "").trim();
        send(req, (response, error) -> {
            if (error != null) {
                fail(cb, error);
                return;
            }
            if (!(response instanceof TL_cat.TL_inviteResult)) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
                return;
            }
            final TL_cat.TL_inviteResult r = (TL_cat.TL_inviteResult) response;
            try {
                final JSONObject o = new JSONObject();
                o.put("ok", r.ok != 0);
                o.put("reward", r.reward);
                o.put("message", r.message != null ? r.message : "");
                ok(cb, o);
            } catch (JSONException e) {
                post(cb, null, "UNKNOWN", messageFor("UNKNOWN"));
            }
        });
    }

    /* ── JSON shapes ────────────────────────────────────────────────── */

    private static JSONObject listingsJson(TL_cat.TL_marketListings list) {
        try {
            final JSONObject o = new JSONObject();
            final JSONArray items = new JSONArray();
            for (TL_cat.TL_marketListing l : list.items) {
                items.put(listingJson(l));
            }
            o.put("items", items);
            o.put("total", list.total);
            return o;
        } catch (JSONException e) {
            return new JSONObject();
        }
    }


    /**
     * A nanoton amount, as a decimal string.
     *
     * <p>Every one of these is past 2^53. Emitting them as a bare JSON number
     * put them through the page's `JSON.parse`, which is a double: a wallet
     * balance of 995555000000000000 arrived as ...000000000, and two bids one
     * nanoton apart arrived as the same value, so the bidders list could not be
     * ordered by the price beside it. The page reads them with BigInt
     * (`nanoOf`), which needs the digits it actually sent.
     */
    private static void putNano(JSONObject o, String key, long value) throws JSONException {
        o.put(key, Long.toString(value));
    }

    private static JSONObject listingJson(TL_cat.TL_marketListing l) {
        try {
            final JSONObject o = new JSONObject();
            o.put("id", l.id);
            o.put("handle", l.handle != null ? l.handle : "");
            o.put("kind", l.kind);
            o.put("state", l.state);
            putNano(o, "price", l.price);
            o.put("owner", l.owner != null ? l.owner : "");
            o.put("ownerId", l.owner_id);
            o.put("tier", l.tier);
            final JSONArray history = new JSONArray();
            for (long v : l.history) {
                history.put(v);
            }
            o.put("history", history);
            final JSONArray offers = new JSONArray();
            for (TL_cat.TL_marketOffer of : l.offers) {
                final JSONObject x = new JSONObject();
                x.put("handle", of.handle != null ? of.handle : "");
                putNano(x, "amount", of.amount);
                x.put("ago", of.ago != null ? of.ago : "");
                x.put("me", of.me);
                offers.put(x);
            }
            o.put("offers", offers);
            putNano(o, "myBid", l.my_bid);
            o.put("saleMode", l.sale_mode);
            o.put("endsAt", l.ends_at);
            putNano(o, "topBid", l.top_bid);
            o.put("bidCount", l.bid_count);
            o.put("feePercent", l.fee_percent);
            o.put("source", l.source != null ? l.source : "");
            o.put("originPeerId", l.origin_peer_id);
            o.put("originTitle", l.origin_title != null ? l.origin_title : "");
            putNano(o, "netAmount", l.net_amount);
            return o;
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static TLRPC.JSONValue jsonToJsonValue(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return new TLRPC.TL_jsonNull();
        }
        if (value instanceof JSONObject) {
            final TLRPC.TL_jsonObject object = new TLRPC.TL_jsonObject();
            final JSONObject json = (JSONObject) value;
            final java.util.Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                final String key = keys.next();
                final TLRPC.TL_jsonObjectValue kv = new TLRPC.TL_jsonObjectValue();
                kv.key = key;
                kv.value = jsonToJsonValue(json.opt(key));
                object.value.add(kv);
            }
            return object;
        }
        if (value instanceof JSONArray) {
            final TLRPC.TL_jsonArray array = new TLRPC.TL_jsonArray();
            final JSONArray json = (JSONArray) value;
            for (int i = 0; i < json.length(); i++) {
                array.value.add(jsonToJsonValue(json.opt(i)));
            }
            return array;
        }
        if (value instanceof Boolean) {
            final TLRPC.TL_jsonBool b = new TLRPC.TL_jsonBool();
            b.value = (Boolean) value;
            return b;
        }
        if (value instanceof Number) {
            final TLRPC.TL_jsonNumber n = new TLRPC.TL_jsonNumber();
            n.value = ((Number) value).doubleValue();
            return n;
        }
        final TLRPC.TL_jsonString s = new TLRPC.TL_jsonString();
        s.value = String.valueOf(value);
        return s;
    }

    private static JSONObject jsonValueToJson(TLRPC.JSONValue value) {
        if (!(value instanceof TLRPC.TL_jsonObject)) {
            return null;
        }
        final Object converted = jsonValueToObject(value);
        if (converted instanceof JSONObject) {
            return (JSONObject) converted;
        }
        return null;
    }

    private static Object jsonValueToObject(TLRPC.JSONValue value) {
        if (value instanceof TLRPC.TL_jsonObject) {
            final JSONObject o = new JSONObject();
            for (TLRPC.TL_jsonObjectValue kv : ((TLRPC.TL_jsonObject) value).value) {
                try {
                    o.put(kv.key, jsonValueToObject(kv.value));
                } catch (JSONException ignored) {
                }
            }
            return o;
        }
        if (value instanceof TLRPC.TL_jsonArray) {
            final JSONArray a = new JSONArray();
            for (TLRPC.JSONValue v : ((TLRPC.TL_jsonArray) value).value) {
                a.put(jsonValueToObject(v));
            }
            return a;
        }
        if (value instanceof TLRPC.TL_jsonString) {
            return ((TLRPC.TL_jsonString) value).value;
        }
        if (value instanceof TLRPC.TL_jsonNumber) {
            return ((TLRPC.TL_jsonNumber) value).value;
        }
        if (value instanceof TLRPC.TL_jsonBool) {
            return ((TLRPC.TL_jsonBool) value).value;
        }
        return JSONObject.NULL;
    }

    /* ── errors ─────────────────────────────────────────────────────── */

    /** Persian message for a server error name. Unknown names get a generic line. */
    public static String messageFor(String code) {
        if (code == null) {
            return "خطای نامشخص";
        }
        switch (code) {
            case "CAT_MARKET_UNAVAILABLE": return "بازار روی این نسخه فعال نیست";
            case "WALLET_UNAVAILABLE": return "کیف پولت هنوز ساخته نشده";
            case "LISTING_NOT_FOUND": return "این آگهی دیگر موجود نیست";
            case "LISTING_IS_AUCTION": return "این آگهی حراج است؛ فقط می‌شود پیشنهاد داد";
            case "LISTING_NOT_AUCTION": return "این آگهی قیمت ثابت دارد؛ فقط می‌شود خرید";
            case "LISTING_EXPIRED": return "زمان این حراج تمام شده";
            case "BID_TOO_LOW": return "پیشنهاد باید از بالاترین پیشنهاد فعلی بیشتر باشد";
            case "BALANCE_TOO_LOW": return "موجودی کافی نداری";
            case "PEER_ID_INVALID": return "گیرندهٔ انتقال معتبر نیست";
            case "PEER_WALLET_UNAVAILABLE":
            case "WALLET_NOT_CREATED":
            case "USER_WALLET_MISSING":
            case "CAT_WALLET_NOT_CREATED":
                return "کیف پول گیرنده هنوز ساخته نشده";
            case "NOT_OWNER": return "این آیتم مال تو نیست";
            case "ALREADY_LISTED": return "این آیتم از قبل در بازار است";
            case "LISTING_HAS_BIDS": return "پیشنهاد باز دارد؛ اول تسویه یا پس بگیرید";
            case "CAT_USERNAME_LISTED": return "آگهی فعال است؛ اول لغو کنید";
            case "CHAT_ADMIN_REQUIRED": return "حق تغییر اطلاعات کانال را ندارید";
            case "USERNAME_OCCUPIED": return "این نام قبلاً گرفته شده";
            case "USERNAME_INVALID": return "نام کاربری نامعتبر است";
            case "CHAT_NOT_MODIFIED": return "تغییری اعمال نشد";
            case "NOT_LISTED": return "این آیتم در بازار نیست";
            case "CAT_MARKET_SELLER_UNAVAILABLE": return "فروشندهٔ این آگهی در دسترس نیست";
            case "CAT_USERNAME_NOT_OWNED": return "این یوزرنیم مال تو نیست";
            case "CAT_SURRENDER_UNAVAILABLE": return "تسلیم یوزرنیم الان ممکن نیست";
            case "CAT_USERNAME_COLLECTIBLE": return "این نام دارایی است؛ از «قطع» استفاده کن";
            case "CAT_USERNAME_ATTACHED": return "این نام به حساب یا کانال وصل است؛ اول قطعش کن";
            case "CAT_CHANNEL_OWNER_REQUIRED": return "فقط سازندهٔ کانال می‌تواند نام را وصل کند";
            case "CAT_CHANNEL_NOT_PUBLIC": return "کانال باید از قبل عمومی با یوزرنیم باشد";
            case "USERNAMES_TOO_MANY": return "سقف نام‌های کلکسیونی این حساب پر است";
            case "CAT_USERNAME_TAKEBACK_REQUIRED": return "اول باید نام را با خرید بازگشتی بردارید";
            case "CAT_LEADERBOARD_UNAVAILABLE": return "جدول برترین‌ها فعال نیست";
            case "CAT_ADS_UNAVAILABLE": return "خرید تبلیغ در این نسخه فعال نیست";
            case "AD_NOT_FOUND": return "این تبلیغ پیدا نشد";
            case "CAT_SERVICE_UNKNOWN":
            case "CAT_SERVICE_FAILED":
            case "CAT_SERVICE_UNAVAILABLE":
                return "سرویس بازی در دسترس نیست";
            case "INPUT_REQUEST_INVALID": return "مقدار واردشده معتبر نیست";
            case "CAT_CHECKOUT_UNAVAILABLE": return "پرداخت به‌زودی وصل می‌شود";
            case "NO_BID": return "پیشنهاد بازی از تو نیست";
            case "USER_ID_INVALID": return "کاربر پیدا نشد";
            case "INVITE_CODE_INVALID": return "کد دعوت معتبر نیست";
            case "INVITE_CODE_NOT_FOUND": return "این کد دعوت پیدا نشد";
            case "INVITE_CODE_ALREADY_APPLIED": return "قبلاً یک کد دعوت ثبت کرده‌ای";
            case "INVITE_SELF_CODE": return "نمی‌توانی کد خودت را وارد کنی";
            case "INVITE_UNAVAILABLE": return "دعوت فعلاً در دسترس نیست";
            case "METHOD_NOT_FOUND": return "این قابلیت روی این نسخه فعال نیست";
            default: return "خطای نامشخص";
        }
    }

    private CatApi() {
    }
}
