package org.telegram.ui.Components.glass;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import androidx.annotation.StringRes;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;

import java.util.Locale;

/**
 * Cat UI text, always in the language the user is reading.
 *
 * <p>{@link LocaleController#getString(int)} consults the downloaded language
 * pack first and only then the app's resources. A pack ships the strings the
 * server knows about, so it covers the app's own screens but not The Cat's —
 * and the resource fallback resolves against whatever locale the application
 * configuration happens to carry, which in this app is not necessarily Persian.
 * The result was a hub that read English while the tab bar under it read
 * Persian.
 *
 * <p>So Cat strings resolve against a context configured for the Cat UI's own
 * language: Persian when the hub is right-to-left, the app's locale otherwise.
 * Nothing outside The Cat changes.
 */
public final class CatText {

    private CatText() {
    }

    private static Resources fa;
    private static Resources en;

    /** A formatted string, filled from the same resource table as {@link #get}. */
    public static String format(@StringRes int res, Object... args) {
        return String.format(get(res), args);
    }

    public static String get(@StringRes int res) {
        final Resources r = resources();
        if (r != null) {
            try {
                return r.getString(res);
            } catch (Exception ignored) {
                // Fall through to the app's own lookup.
            }
        }
        return LocaleController.getString(res);
    }

    private static Resources resources() {
        final Context app = ApplicationLoader.applicationContext;
        if (app == null) {
            return null;
        }
        if (CatDirection.isRtl()) {
            if (fa == null) {
                fa = configured(app, new Locale("fa"));
            }
            return fa;
        }
        if (en == null) {
            en = configured(app, Locale.US);
        }
        return en;
    }

    private static Resources configured(Context app, Locale locale) {
        final Configuration config = new Configuration(app.getResources().getConfiguration());
        config.setLocale(locale);
        return app.createConfigurationContext(config).getResources();
    }
}
