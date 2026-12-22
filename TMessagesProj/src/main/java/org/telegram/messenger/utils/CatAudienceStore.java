package org.telegram.messenger.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

/**
 * Holds the {@link CatAudience} decision and reads the device signals that lead
 * to it.
 *
 * <p>Two rules shape everything here:
 *
 * <ul>
 *   <li><b>A guess is never final.</b> Before a phone number is known the
 *       audience is only a guess, cached so the first screen already looks
 *       right, and marked as such. The first confirmed phone code replaces it.
 *   <li><b>A confirmed Iranian answer does not flip.</b> Once
 *       {@link CatAudience#fromPhoneCode} has decided IRAN, nothing else may
 *       override it — not a SIM swap, not a network change. A foreign answer is
 *       different: an install can hold a foreign test account and the user's
 *       real +98 account at once, so a conclusive Iranian phone always upgrades
 *       a stale foreign answer.
 * </ul>
 */
public final class CatAudienceStore {

    private static final String PREFS = "cat_audience";
    private static final String KEY_AUDIENCE = "audience";
    private static final String KEY_CONFIRMED = "confirmed";

    private CatAudienceStore() {
    }

    private static SharedPreferences prefs() {
        Context ctx = ApplicationLoader.applicationContext;
        return ctx == null ? null : ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The audience to act on right now. Never returns a stale confirmed value
     * for a different account: callers that have a phone number should prefer
     * {@link #forPhone} so the answer cannot lag behind the account in view.
     */
    public static int current() {
        SharedPreferences p = prefs();
        if (p == null) {
            return CatAudience.UNKNOWN;
        }
        return p.getInt(KEY_AUDIENCE, CatAudience.UNKNOWN);
    }

    /** True when the stored answer came from a phone code, not a guess. */
    public static boolean isConfirmed() {
        SharedPreferences p = prefs();
        return p != null && p.getBoolean(KEY_CONFIRMED, false);
    }

    /**
     * The audience for an account whose phone number is known.
     *
     * <p>Iranian is sticky and outranks a stale foreign answer: an install that
     * has a +888 test account must become Iranian as soon as a +98 account
     * signs in. A confirmed Iranian answer is never downgraded by a second
     * account.
     */
    public static int forPhone(String phone) {
        int decided = CatAudience.fromPhoneCode(phone);
        if (decided == CatAudience.UNKNOWN) {
            return current();
        }
        SharedPreferences p = prefs();
        if (p == null) {
            return decided;
        }
        if (decided == CatAudience.IRAN) {
            p.edit()
                    .putInt(KEY_AUDIENCE, CatAudience.IRAN)
                    .putBoolean(KEY_CONFIRMED, true)
                    .apply();
            return CatAudience.IRAN;
        }
        if (isConfirmed()) {
            // A confirmed foreign answer stays until a +98 phone appears; a
            // confirmed Iranian one must not be taken away by this account.
            return p.getInt(KEY_AUDIENCE, decided);
        }
        p.edit()
                .putInt(KEY_AUDIENCE, decided)
                .putBoolean(KEY_CONFIRMED, true)
                .apply();
        return decided;
    }

    /**
     * Settles the answer for this launch: scans every already-signed-in
     * account first, then falls back to the device guess.
     *
     * <p>The confirmed-account pass is not redundant with the sign-in hook. An
     * existing user who updates the app never passes through
     * {@code LoginActivity.onAuthSuccess} again, so without reading their
     * stored number here they would keep whatever the device signals guessed —
     * and a guessed FOREIGN would hide payments from them permanently.
     *
     * <p>All slots are scanned, not just the first: an install can hold a
     * foreign test account next to the user's real +98 account, and Iran wins
     * over a stale foreign answer.
     */
    public static int refreshGuess() {
        final int fromPhones = audienceFromSignedInPhones();
        if (fromPhones == CatAudience.IRAN) {
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit()
                        .putInt(KEY_AUDIENCE, CatAudience.IRAN)
                        .putBoolean(KEY_CONFIRMED, true)
                        .apply();
            }
            return CatAudience.IRAN;
        }
        if (isConfirmed()) {
            return current();
        }
        if (fromPhones == CatAudience.FOREIGN) {
            SharedPreferences p = prefs();
            if (p != null) {
                p.edit()
                        .putInt(KEY_AUDIENCE, CatAudience.FOREIGN)
                        .putBoolean(KEY_CONFIRMED, true)
                        .apply();
            }
            return CatAudience.FOREIGN;
        }
        int simCountry = CatAudience.fromSimCountry(simCountryIso());
        int operator = CatAudience.fromOperatorCode(operatorCode());
        int region = CatAudience.fromRegion(regionCode());
        int guess = CatAudience.guess(simCountry, operator, region);
        SharedPreferences p = prefs();
        if (p != null && guess != CatAudience.UNKNOWN) {
            p.edit().putInt(KEY_AUDIENCE, guess).apply();
        }
        return guess == CatAudience.UNKNOWN ? current() : guess;
    }

    /**
     * The audience across every signed-in account. Iran wins outright when any
     * slot has a +98 number; otherwise a conclusive foreign number decides.
     *
     * <p>Reads each slot's stored user record from its prefs instead of
     * {@code UserConfig.getClientPhone()}: this runs before the accounts are
     * loaded (see the startup call in {@code ApplicationLoader}), and at that
     * point every {@code UserConfig.currentUser} is still null — the phone
     * scan would answer "no opinion" for an install that has been signed in
     * for months. The serialized user is the same record the account loads a
     * moment later, so the answer matches without touching the controller
     * graph early.
     */
    private static int audienceFromSignedInPhones() {
        boolean foreign = false;
        final Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return CatAudience.UNKNOWN;
        }
        for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
            final String phone = storedPhone(ctx, a);
            if (TextUtils.isEmpty(phone)) {
                continue;
            }
            final int decided = CatAudience.fromPhoneCode(phone);
            if (decided == CatAudience.IRAN) {
                return CatAudience.IRAN;
            }
            if (decided == CatAudience.FOREIGN) {
                foreign = true;
            }
        }
        return foreign ? CatAudience.FOREIGN : CatAudience.UNKNOWN;
    }

    /** The phone saved in an account slot's user blob, or null when the slot is empty. */
    private static String storedPhone(Context ctx, int account) {
        try {
            // Same preference files UserConfig.getPreferences() returns.
            final String name = account == 0 ? "userconfing" : "userconfig" + account;
            final SharedPreferences p = ctx.getSharedPreferences(name, Context.MODE_PRIVATE);
            final String raw = p.getString("user", null);
            if (TextUtils.isEmpty(raw)) {
                return null;
            }
            final byte[] bytes = android.util.Base64.decode(raw, android.util.Base64.DEFAULT);
            if (bytes == null) {
                return null;
            }
            final org.telegram.tgnet.SerializedData data = new org.telegram.tgnet.SerializedData(bytes);
            final org.telegram.tgnet.TLRPC.User user =
                    org.telegram.tgnet.TLRPC.User.TLdeserialize(data, data.readInt32(false), false);
            data.cleanup();
            return user == null ? null : user.phone;
        } catch (Throwable t) {
            FileLog.d("CatAudience: stored phone unreadable for account " + account + ": " + t);
            return null;
        }
    }

    /**
     * True when the user should be told to turn off their VPN for a better
     * connection.
     *
     * <p>Only when three things hold at once: the audience is Iranian, a VPN is
     * actually in the path, and the current link is measurably poor. The last
     * condition is what keeps this from nagging everyone who uses a VPN on
     * purpose — an Iranian who needs one to reach the internet at all would
     * otherwise get the prompt constantly while their connection is fine.
     */
    public static boolean shouldSuggestVpnOff(int networkProfile, boolean vpnActive) {
        return current() == CatAudience.IRAN
                && vpnActive
                && org.telegram.messenger.NetworkProfile.isSlow(networkProfile);
    }

    // --- Device signal readers. Each returns null on any failure: an unreadable
    // signal must degrade to "no opinion", never to a wrong country. ---

    private static TelephonyManager telephony() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return null;
        }
        try {
            return (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String simCountryIso() {
        TelephonyManager tm = telephony();
        if (tm == null) {
            return null;
        }
        try {
            String iso = tm.getSimCountryIso();
            return TextUtils.isEmpty(iso) ? null : iso;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Prefers the SIM's own operator code and falls back to the network's. A
     * foreign SIM roaming in Iran reports its home MCC from the SIM and 432
     * from the network, so consulting both is what catches that case.
     *
     * <p>Both getters need {@code READ_PHONE_STATE} on API 22+ and throw
     * SecurityException without it, so each is guarded on its own: the app
     * never asks for that permission merely to classify the audience, and a
     * signal we are not allowed to read has to degrade to "no opinion" rather
     * than crash a startup path.
     */
    private static String operatorCode() {
        TelephonyManager tm = telephony();
        if (tm == null) {
            return null;
        }
        try {
            String sim = tm.getSimOperator();
            if (!TextUtils.isEmpty(sim)) {
                return sim;
            }
        } catch (Throwable t) {
            FileLog.d("CatAudience: getSimOperator unavailable: " + t);
        }
        try {
            String network = tm.getNetworkOperator();
            return TextUtils.isEmpty(network) ? null : network;
        } catch (Throwable t) {
            FileLog.d("CatAudience: getNetworkOperator unavailable: " + t);
            return null;
        }
    }

    private static String regionCode() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                android.content.res.Configuration c = ApplicationLoader.applicationContext.getResources().getConfiguration();
                return c.getLocales().isEmpty() ? null : c.getLocales().get(0).getCountry();
            }
            return java.util.Locale.getDefault().getCountry();
        } catch (Throwable t) {
            return null;
        }
    }
}
