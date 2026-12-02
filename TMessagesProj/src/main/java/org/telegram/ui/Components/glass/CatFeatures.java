package org.telegram.ui.Components.glass;

/**
 * Central kill switches for the Cat hub's feature entries.
 *
 * When a flag is false the matching UI is not created at all: the user sees a
 * hub without that item, never a greyed-out or "coming soon" placeholder. The
 * feature's code stays compiled and routed, ready to be re-enabled by flipping
 * the flag back to true.
 */
public final class CatFeatures {

    private CatFeatures() {}

    /** Wheel of fortune (CatWheelFragment). */
    public static final boolean WHEEL = false;

    /** The hub's mission card: Vibe Market (CatMarketFragment). */
    public static final boolean MARKET = true;

    /** Games entry. */
    public static final boolean GAMES = true;

    /** Anonymous messages entry. */
    public static final boolean ANON = true;

    /** Virtual city entry. */
    public static final boolean CITY = true;

    /** Shop entry. */
    public static final boolean SHOP = true;

    /** Support entry. */
    public static final boolean SUPPORT = true;
}