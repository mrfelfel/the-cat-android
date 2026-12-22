package org.telegram.thecat;

import android.graphics.Typeface;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runtime identity of a branded build.
 *
 * <p>A brand is a build of this app that shares the code, the Cat server, billing
 * and the app's internal identity, but presents its own name and icon. It is not
 * modeled as a Gradle product flavor: one flavor per brand would make AGP emit a
 * full variant per brand (manifest merge, dex, R8), which does not scale past a
 * handful. Instead the brand is a data pack under {@code brands/<name>/} that the
 * build folds into a generated resource directory (see the app module's
 * build.gradle). Branded values reach the code only through resource lookups, so
 * the library itself is never recompiled for a brand and its R8 output and native
 * .so stay shared.
 *
 * <p>What a brand does NOT own: applicationId, launcher component names, deep-link
 * schemes, the contacts account type, push registration, the server host or
 * anywhere the app's name is embedded in a wire/system identity (see
 * {@link #stableAppName()}).
 */
public final class Brand {

    /** Brand packs declare this English name in brand.json. */
    public static final String DEFAULT_NAME = "TheCat";

    private static String cachedName;

    private Brand() {
    }

    /**
     * The brand's own English name.
     *
     * <p>Deliberately NOT a BuildConfig constant read inside the library: the
     * library is minified by its own R8 pass that cannot see the app module, so a
     * compile-time constant woven in here would bake the default brand into every
     * build (the exact trap documented for isDevServerBuild() and the billing
     * bridge in proguard-rules.pro). Reading the overlay resource at runtime
     * sidesteps it and costs one lookup per process.
     */
    public static String name() {
        if (cachedName == null) {
            String n = null;
            try {
                n = ApplicationLoader.applicationContext.getString(R.string.AppName);
            } catch (Throwable t) {
                FileLog.e(t);
            }
            cachedName = TextUtils.isEmpty(n) ? DEFAULT_NAME : n;
        }
        return cachedName;
    }

    /**
     * A name that is safe to put in a place whose value must never change between
     * builds -- the system account type (a value already stored on the device)
     * and server-info hostnames. A brand may rename itself freely; those must not
     * follow, or every existing install loses its account and the server starts
     * rejecting handshakes. Always the default brand name.
     */
    public static String stableAppName() {
        return DEFAULT_NAME;
    }

    private static Boolean customBrand;

    /**
     * Whether this build carries a brand other than the default one.
     *
     * <p>Read from a generated resource, not from {@code AppName}: the name is
     * localized ("کت" in Persian, "The Cat" in most other locales), so comparing
     * it to the default English name marked every localized build as branded --
     * which hid the Tomo wallet and the stock wordmark for all non-English
     * users. {@code brand-assets.py} writes {@code brand_custom=true} only into
     * a pack's generated res; the library's default is false.
     */
    public static boolean isBranded() {
        if (customBrand != null) {
            return customBrand;
        }
        try {
            customBrand = ApplicationLoader.applicationContext.getResources()
                    .getBoolean(R.bool.brand_custom);
            return customBrand;
        } catch (Throwable t) {
            // Context not ready yet: answer for the default build without
            // caching, so a branded build is detected on the next call.
            FileLog.e(t);
            return false;
        }
    }

    /**
     * Stable key for server feature switches ({@code features.*.byBrand}):
     * the default product's name, or a pack's English name. Never the localized
     * display name, so a Persian device still matches "TheCat" or "Vibe"
     * instead of "کت" or "وایب".
     */
    public static String key() {
        if (!isBranded()) {
            return DEFAULT_NAME;
        }
        final String en = readName("en");
        return TextUtils.isEmpty(en) ? DEFAULT_NAME : en;
    }

    /**
     * Whether this build shows the Cat tab in the main tab bar. The tab is the
     * product's own surface, not part of a brand identity, so a pack that is not
     * the Cat product turns it off with {@code "show_cat_tab": false} in
     * brand.json; brand-assets.py writes that into the generated bool resource.
     */
    public static boolean showCatTab() {
        try {
            return ApplicationLoader.applicationContext.getResources()
                    .getBoolean(R.bool.brand_show_cat_tab);
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * The typeface used for the wordmark the launcher shows when the brand has a
     * custom header logo. Null means the caller should draw the plain brand name
     * in the default (bold) font -- which is what every brand without a custom
     * wordmark gets.
     */
    public static Typeface wordmarkTypeface() {
        return null;
    }

    // --- Client-side text rebrand -------------------------------------------
    //
    // A branded build shows its own name everywhere, including strings that come
    // from the server's langpack. The server already rebrands its own copy (see
    // thecat-server branding.UserVisibleText), but a client-only layer is what
    // makes a brand independent of the server: a build served by a server that
    // does not know the brand still renders the brand's name. The strings are
    // rewritten at the single point every string passes through --
    // LocaleController.getStringInternal -- so both the local resources and the
    // cloud langpack get the same treatment.
    //
    // The patterns are the product's own name as it appears in the shipped
    // strings: "The Cat" (English) and "کت" (Persian). They are matched as whole
    // words, so Persian compounds keep their meaning: شرکت (company), کاراکتر
    // (character), حرکت (motion) and مارکت (market) contain کت but are not the
    // product. The server's rules also rename Fragment, TON and Gram; those are
    // product vocabulary rather than the product name and are left to the server
    // so a brand build still reads the same economy terms as The Cat.

    private static final Pattern EN_PRODUCT =
            Pattern.compile("\\bThe\\s+Cat\\b", Pattern.CASE_INSENSITIVE);
    // Persian word boundaries: کت not preceded or followed by a Persian letter.
    // The letter class is the alphabet itself (U+0621-U+063A, U+0641-U+064A), not
    // the whole U+0600-U+06FF block, so Persian punctuation (، U+060C, ؛ U+061B,
    // ؟ U+061F) is a boundary and "کت،" is rewritten. ZWNJ (U+200C) is left out
    // of the letter class on purpose: in کت‌روم the ZWNJ glues the two words and
    // the product name does appear there, so it must match. Compounds that are
    // ordinary words (شرکت, کاراکتر, حرکت, مارکت) are excluded because their
    // neighbouring character is a Persian letter.
    private static final Pattern FA_PRODUCT =
            Pattern.compile("(?<![\\u0621-\\u063A\\u0641-\\u064A\\u200C])کت(?![\\u0621-\\u063A\\u0641-\\u064A])");

    private static String cachedFaName;
    private static boolean faNameRead;

    // getString runs on every text bind -- list rows, bubbles, dialogs -- so a
    // branded build's regex pass would repeat for the same string thousands of
    // times. The map memoises the rewritten value per original string. It is
    // bounded by the app's string table (a few thousand entries), not by how
    // often a row is drawn. Strings are only rewritten when the brand is set at
    // process start and never change afterwards, so the cache cannot go stale.
    private static final java.util.concurrent.ConcurrentHashMap<String, String> rebrandCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Rewrites the product's name to this brand's name in a user-visible string.
     *
     * <p>Called once per string, at the point a string is resolved. For the
     * default build ({@link #isBranded()} false) it returns the value unchanged,
     * so the stock app costs one boolean check and no regex work. A branded
     * build pays a regex pass per string, which is bounded by the string's
     * length and runs only when the string is first looked up.
     *
     * <p>The Persian name is used when the string is Persian and the pack defines
     * one; otherwise the English name replaces the English product name. The
     * decision is made per string by which product-name pattern is present, so a
     * Persian string in an English build still gets the pack's Persian name and
     * vice versa.
     */
    public static String rebrand(String value) {
        if (value == null || value.isEmpty() || !isBranded()) {
            return value;
        }
        String cached = rebrandCache.get(value);
        if (cached != null) {
            return cached;
        }
        String out = value;
        if (FA_PRODUCT.matcher(out).find()) {
            out = FA_PRODUCT.matcher(out).replaceAll(Matcher.quoteReplacement(persianName()));
        }
        if (EN_PRODUCT.matcher(out).find()) {
            out = EN_PRODUCT.matcher(out).replaceAll(Matcher.quoteReplacement(name()));
        }
        if (!out.equals(value)) {
            rebrandCache.put(value, out);
        }
        return out;
    }

    /**
     * The brand's Persian name, or the English name when the pack defines none.
     * Read from the pack's Persian {@code AppName} resource, which the generated
     * res defines for every locale a brand ships.
     */
    public static String persianName() {
        if (!faNameRead) {
            faNameRead = true;
            String n = readName("fa");
            cachedFaName = TextUtils.isEmpty(n) ? null : n;
        }
        return cachedFaName == null ? name() : cachedFaName;
    }

    private static String readName(String languageTag) {
        try {
            android.content.res.Configuration cfg = new android.content.res.Configuration(
                    ApplicationLoader.applicationContext.getResources().getConfiguration());
            cfg.setLocale(new java.util.Locale(languageTag));
            String n = ApplicationLoader.applicationContext.createConfigurationContext(cfg)
                    .getString(R.string.AppName);
            return TextUtils.isEmpty(n) ? null : n;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }
}
