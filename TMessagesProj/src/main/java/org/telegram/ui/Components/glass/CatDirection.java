package org.telegram.ui.Components.glass;

import org.telegram.messenger.LocaleController;

import java.util.Locale;

/**
 * Direction for the Cat hub only.
 *
 * <p>{@link LocaleController#isRTL} is forced to false for Persian in this app, so the
 * hub cannot read it: every hub card would mirror to LTR while its Persian text reads
 * right-to-left. The hub asks the real language instead, which keeps the hub correct
 * without turning on RTL mirroring for the rest of the app.
 */
public final class CatDirection {

    private CatDirection() {
    }

    public static boolean isRtl() {
        final Locale locale = LocaleController.getInstance().getCurrentLocale();
        final String lang = locale == null ? null : locale.getLanguage();
        if (lang == null) {
            return false;
        }
        return lang.equals("fa") || lang.equals("ar") || lang.equals("he") || lang.equals("iw");
    }
}
