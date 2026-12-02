package org.telegram.ui.Components.glass;

import android.graphics.Path;
import android.os.SystemClock;

import androidx.core.graphics.ColorUtils;

final class CatFx {
    private CatFx() {
    }

    private static final long T0 = SystemClock.uptimeMillis();

    /** One shared clock, so every effect on the screen moves in step. */
    static float seconds() {
        return (SystemClock.uptimeMillis() - T0) / 1000f;
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** Replaces the alpha channel, keeping the colour. */
    static int alpha(int color, float alpha) {
        return ColorUtils.setAlphaComponent(color, Math.round(255f * clamp01(alpha)));
    }

    static int mix(int a, int b, float t) {
        return ColorUtils.blendARGB(a, b, clamp01(t));
    }

    /**
     * The rounded-rectangle silhouette every Cat surface is cut with.
     *
     * <p>This used to draw an eight-sided chamfer, which read as a hard game-UI
     * facet and clashed with the app's own rounded panels. The corners now curve
     * on one arc; the signature is unchanged, so every caller keeps working and
     * nothing else has to know the shape changed.
     */
    static void chamfer(Path path, float left, float top, float right, float bottom, float k) {
        path.reset();
        final float r = Math.min(k, Math.min(right - left, bottom - top) / 2f);
        if (r <= 0f) {
            path.addRect(left, top, right, bottom, Path.Direction.CW);
            return;
        }
        path.addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW);
    }
}
