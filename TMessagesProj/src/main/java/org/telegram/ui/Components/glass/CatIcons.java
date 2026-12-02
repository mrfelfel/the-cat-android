package org.telegram.ui.Components.glass;

import org.telegram.messenger.R;

/**
 * The icon for every Cat concept, taken from the app's own set.
 *
 * <p>Nothing here is drawn for The Cat: each concept borrows the glyph Telegram
 * already uses for the same idea, so a tile in the hub and a menu entry
 * elsewhere in the app speak the same visual language. The icons are
 * monochrome and are tinted at draw time, which is how the rest of the app uses
 * them.
 */
public final class CatIcons {

    private CatIcons() {
    }

    // ── hub tiles ───────────────────────────────────────────────────────────
    public static final int GAMES = R.drawable.msg_emoji_activities;
    public static final int ANON = R.drawable.msg_mask;
    public static final int CITY = R.drawable.msg_location;
    public static final int SHOP = R.drawable.msg_input_gift;
    public static final int SUPPORT = R.drawable.msg_help;

    // ── market ──────────────────────────────────────────────────────────────
    /** The @ sign is what a username is, everywhere in this app. */
    public static final int USERNAME = R.drawable.msg_mention;
    public static final int NUMBER = R.drawable.msg_calls_regular;
    /** A collectible is a gift on this platform, and wears the gift's glyph. */
    public static final int COLLECTIBLE = R.drawable.msg_input_gift;

    // ── other pages ─────────────────────────────────────────────────────────
    public static final int LEADERBOARD = R.drawable.msg_stats;
    public static final int INVITE = R.drawable.msg_invited;
    public static final int HISTORY = R.drawable.msg_recent;
    public static final int OWNER = R.drawable.msg_contact;
    public static final int AUCTION = R.drawable.msg_speed_fast;
    public static final int PRICE = R.drawable.msg_stats;
    public static final int OFFERS = R.drawable.msg_reactions;

    // ── support rows ────────────────────────────────────────────────────────
    public static final int SUPPORT_BOT = R.drawable.msg_bot;
    public static final int SUPPORT_CHANNEL = R.drawable.msg_channel;
    public static final int SUPPORT_EMAIL = R.drawable.msg_mention;

    // ── city districts ──────────────────────────────────────────────────────
    public static final int CITY_SQUARE = R.drawable.msg_location;
    public static final int CITY_MARKET = R.drawable.msg_input_gift;
    public static final int CITY_HARBOR = R.drawable.msg_satellite;
    public static final int CITY_TOWER = R.drawable.msg_stats;

    /** The glyph for a market kind, for a leading slot or a section header. */
    public static int forKind(int kind) {
        switch (kind) {
            case CatModels.KIND_NUMBER:
                return NUMBER;
            case CatModels.KIND_COLLECTIBLE:
                return COLLECTIBLE;
            default:
                return USERNAME;
        }
    }
}
