package org.telegram.ui.Components.glass;

/**
 * One place for the numbers every Cat surface must agree on. dp unless the name
 * says SP.
 *
 * <p>The layout follows a 4dp grid: page margins, gutters, inner padding and row
 * heights are all multiples of four, so two components built at different times
 * still line up.
 */
public final class CatDims {
    private CatDims() {}

    // ── surface ─────────────────────────────────────────────────────────────
    /** Margin from the page edge to a card's rim, on both sides. */
    public static final int PAGE = 14;
    /** Inset of a card's drawn body inside its own bounds. */
    public static final int BODY_INSET = 5;
    /** Room reserved under a card for its shadow. */
    public static final int SHADOW_DROP = 5;
    /** The gap between two adjacent cards in one row. */
    public static final int GAP = 8;
    /** Text distance from a card's rim. */
    public static final int CARD_PAD = 16;
    /** A section label sits just inside the card rim, so it reads as its heading. */
    public static final int LABEL_EDGE = PAGE + 4;

    // ── tiles ───────────────────────────────────────────────────────────────
    /** A square tile's height. Shared by the hub and the market so both match. */
    public static final int TILE_H = 156;
    /** A full-width banner tile. */
    public static final int TILE_WIDE_H = 96;
    /** Inside a tile: artwork size. */
    public static final int ICON_TILE = 46;
    public static final int ICON_WIDE = 48;
    /** Inside a tile: air above the artwork and below the text. */
    public static final int TILE_TOP = 14;
    public static final int TILE_BOTTOM = 14;
    /** Inside a tile: the gap between title and subtitle. */
    public static final int TEXT_GAP = 4;

    // ── rows ────────────────────────────────────────────────────────────────
    /** A list row's full height, including its own vertical gaps. */
    public static final int ROW_H = 80;
    /** A history row is slightly tighter: it carries no action. */
    public static final int ROW_H_HISTORY = 68;
    /** The gap above and below a row's panel. */
    public static final int ROW_VGAP = 3;

    // ── score card ──────────────────────────────────────────────────────────
    public static final int CAT_BOX = 136;
    public static final int SCORE_TOP = 18;
    public static final int SCORE_BAR_ROOM = 44;

    // ── banner ──────────────────────────────────────────────────────────────
    public static final int BANNER_ART_TOP = 44;
    public static final float BANNER_TEXT_MAX = 0.56f;

    // ── radii ───────────────────────────────────────────────────────────────
    public static final float R_CARD = 18f;
    public static final float R_ROW = 16f;
    public static final float R_PLATE = 12f;
    public static final float R_PILL = 99f;

    // ── type scale (SP) ─────────────────────────────────────────────────────
    public static final float SP_HERO = 22f;
    public static final float SP_TITLE = 15f;
    public static final float SP_SUB = 12f;
    public static final float SP_LABEL = 11f;
    public static final float SP_NUM = 20f;
    public static final float SP_SCORE_MAX = 36f;
    public static final float SP_SCORE_MIN = 22f;

    /** Line-height multiplier for every multi-line label. */
    public static final float LINE = 1.15f;
}
