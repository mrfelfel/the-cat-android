package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import org.telegram.ui.ActionBar.Theme;

/**
 * Draws the Cat surface: a flat panel derived from the theme's own background,
 * one hairline border, and — the one game-flavoured touch — a faint accent glow
 * along the leading edge.
 *
 * <p>No gradients, no drop shadow, no bloom inside the panel. The reference
 * design's structure comes from the hairline, and that is what makes a Cat page
 * read as part of the app rather than a panel dropped into it.
 *
 * <p>Everything is allocated in {@link #layout}; {@link #draw} builds no objects.
 */
public class CatGlassPainter {

    private static final float INSET_DP = 5f;
    private static final float CORNER_DP = 18f;

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path bodyPath = new Path();
    private final Path glowPath = new Path();

    private float left;
    private float top;
    private float right;
    private float bottom;
    private float radius;
    private float drop;
    private int accent;

    public CatGlassPainter() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dpf2(1f));
        glowPaint.setStyle(Paint.Style.STROKE);
    }


    /** Explicit silhouette in raw pixels, inset so the row keeps its own margins. */
    public void layout(float l, float t, float r, float b, float radiusPx, int accent, float dropPx) {
        this.accent = accent;
        left = l;
        top = t;
        right = r;
        bottom = b;
        radius = radiusPx;
        drop = dropPx;

        if (right <= left || bottom <= top) {
            return;
        }

        CatFx.chamfer(bodyPath, left, top, right, bottom, radius);
        CatFx.chamfer(glowPath, left + dpf2(1f), top + dpf2(1f),
                right - dpf2(1f), bottom - dpf2(1f), radius);
    }

    /** The silhouette, for clipping children so nothing spills past the rim. */
    public Path getOutline() {
        return bodyPath;
    }

    /** Kept for callers that used the old two-pass API. */
    public void resize(int width, int height, int accent) {
        layout(dpf2(INSET_DP), dpf2(INSET_DP),
                width - dpf2(INSET_DP), height - dpf2(INSET_DP) - dpf2(4f),
                dpf2(CORNER_DP), accent, dpf2(4f));
    }

    /** The monochrome surface has no separate sheen pass. */
    public void drawSheen(Canvas canvas, float pressed) {
    }

    /** True once {@link #layout} has produced a usable silhouette. */
    public boolean isReady() {
        return right > left && bottom > top;
    }

    /**
     * @param pressed 0..1 press feedback; brightens the hairline and the accent edge
     */
    public void draw(Canvas canvas, float pressed) {
        if (!isReady()) {
            return;
        }

        bodyPaint.setStyle(Paint.Style.FILL);
        bodyPaint.setColor(CatColors.panel());
        canvas.drawPath(bodyPath, bodyPaint);

        // No accent edge. The panels used to carry a coloured line along the
        // leading edge; at monochrome it was the only hue on the page and read
        // as a leftover. The hairline below is the whole structure now.

        strokePaint.setColor(CatFx.mix(CatColors.hair(), CatColors.hairStrong(), pressed * 0.7f));
        canvas.drawPath(bodyPath, strokePaint);
    }
}