package org.telegram.thecat;

import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

/**
 * The Cat tab's home document ({@code cat_home_config} in help.getAppConfig).
 *
 * <p>The page renders its home from this JSON. Until a server sends one the
 * page falls back to its bundled default, so nothing here is required for the
 * panel to work — every method degrades to "no config".
 */
public final class CatHomeConfig {

    private static final String KEY = "catHomeConfig";

    private CatHomeConfig() {
    }

    private static SharedPreferences prefs() {
        return MessagesController.getMainSettings(UserConfig.selectedAccount);
    }

    /** The raw document for the current account, or null when none was sent. */
    public static String json() {
        try {
            final SharedPreferences p = prefs();
            return p == null ? null : p.getString(KEY, null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Stored by {@code MessagesController.applyAppConfig} when the key lands. */
    public static void store(String json) {
        try {
            final SharedPreferences p = prefs();
            if (p == null) {
                return;
            }
            if (TextUtils.isEmpty(json)) {
                p.edit().remove(KEY).apply();
            } else {
                p.edit().putString(KEY, json).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean has() {
        return json() != null;
    }

    /**
     * The username market exists only in the direct (standalone) build. Store
     * distributions must not offer it at all — every market trade would route
     * around the store's own billing, which is what gets an app pulled. The
     * server cannot turn it on for a store build either.
     */
    public static boolean marketAllowed() {
        try {
            return ApplicationLoader.isStandaloneBuild();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The document actually pushed to the page: the server's JSON with the
     * flavor policy folded in. Returns null when there is nothing to push
     * (no server document and the bundled default is already correct).
     */
    public static String effectiveJson() {
        final String s = json();
        final boolean market = marketAllowed();
        if (s == null && market) {
            return null;
        }
        try {
            final JSONObject o = s != null ? new JSONObject(s) : new JSONObject();
            JSONObject f = o.optJSONObject("features");
            if (f == null) {
                f = new JSONObject();
                o.put("features", f);
            }
            if (!market) {
                f.put("market", false);
            }
            return o.toString();
        } catch (Throwable t) {
            return s;
        }
    }

    /**
     * Feature switches. The config's {@code features} map wins where present;
     * a {@code byBrand} object may only turn a feature off. Absent keys fall
     * back to {@code def}.
     */
    public static boolean feature(String key, boolean def) {
        if ("market".equals(key) && !marketAllowed()) {
            return false;
        }
        try {
            final String s = json();
            if (s == null) {
                return def;
            }
            final JSONObject f = new JSONObject(s).optJSONObject("features");
            if (f == null || !f.has(key)) {
                return def;
            }
            final Object v = f.get(key);
            if (v instanceof Boolean) {
                return (Boolean) v;
            }
            if (v instanceof JSONObject) {
                final JSONObject by = ((JSONObject) v).optJSONObject("byBrand");
                // A brand may veto; it may not force a feature on.
                if (by != null && by.has(Brand.name()) && !by.optBoolean(Brand.name(), true)) {
                    return false;
                }
                return def;
            }
        } catch (Throwable ignored) {
        }
        return def;
    }
}