package org.telegram.ui.Components.glass;

import android.graphics.Color;

import org.telegram.ui.ActionBar.Theme;

/**
 * Every colour on a Cat page, derived from the app's own theme.
 *
 * <p>The pages used to hardcode white ink and a white-ish hairline, which was
 * invisible on a light theme and made the hub a dark island inside a light app.
 * Here the ink follows the theme's actual surface: dark text on a light theme,
 * light text on a dark one. Nothing outside this class decides a Cat colour.
 */
public final class CatColors {

    private CatColors() {
    }

    /** True when the app is drawing on a light surface. */
    public static boolean light() {
        final int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
        final double luminance = (0.299 * Color.red(bg)
                + 0.587 * Color.green(bg)
                + 0.114 * Color.blue(bg)) / 255.0;
        return luminance > 0.5;
    }

    /** Primary text and every numeral. */
    public static int ink() {
        return light() ? 0xFF000000 : 0xFFFFFFFF;
    }

    /** Secondary text: subtitles, captions, empty states. */
    public static int muted() {
        return CatFx.alpha(ink(), 0.62f);
    }

    /** Tertiary text: timestamps, hints. */
    public static int faint() {
        return CatFx.alpha(ink(), 0.38f);
    }

    /** Ink used on top of a filled button. */
    public static int onFill() {
        return light() ? 0xFFFFFFFF : 0xFF000000;
    }

    /** The fill of a primary button. */
    public static int fill() {
        return ink();
    }

    /** The one structural colour: every border, from the app's own divider. */
    public static int hair() {
        return Theme.getColor(Theme.key_divider);
    }

    /** A border under the finger. */
    public static int hairStrong() {
        return CatFx.mix(hair(), ink(), 0.55f);
    }

    /**
     * A section heading, in the app's own header colour. Telegram uses this blue
     * for every group heading; using it here is what makes a list read like a
     * settings screen rather than a custom page.
     */
    public static int header() {
        return Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader);
    }

    /** Faint wash for a selected chip or an inset plate. */
    public static int well() {
        return CatFx.alpha(ink(), 0.07f);
    }

    /**
     * A card body: the app's own card surface, fully opaque.
     *
     * <p>It used to be a 62% tint so a fog effect showed through. Telegram never
     * does that — a card is the plain white surface and the grey page around it
     * does all the separating. Transparency was also what made the rows look
     * smudged over the sky.
     */
    public static int panel() {
        return Theme.getColor(Theme.key_windowBackgroundWhite);
    }

    /** The page underneath the cards. */
    public static int page() {
        return Theme.getColor(Theme.key_windowBackgroundGray);
    }
}
