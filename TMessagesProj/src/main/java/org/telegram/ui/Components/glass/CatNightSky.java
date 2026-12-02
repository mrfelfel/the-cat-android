package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.Random;

/**
 * The Cat hub's backdrop: a deep night sky that fades from a lit indigo at the
 * top to near-black violet at the bottom, with a few coloured glows and slowly
 * twinkling stars. Drawn rather than a bitmap so it scales to any screen and
 * costs no APK size; the palette is fixed because the hub's whole point is that
 * it looks like a game world rather than a themed settings list.
 */
public class CatNightSky extends View {

    private static final int STAR_COUNT = 70;

    private final Paint skyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starR = new float[STAR_COUNT];
    private final float[] starPhase = new float[STAR_COUNT];
    private final int[] starColor = new int[STAR_COUNT];

    private static final int C_INDIGO = 0xFF131A4A;
    private static final int C_MID = 0xFF0E1030;
    private static final int C_DEEP = 0xFF07040F;

    private static final int GLOW_BLUE = 0xFF3A6BFF;
    private static final int GLOW_VIOLET = 0xFF8B4FE0;

    private long startTime;

    public CatNightSky(Context context) {
        super(context);
        setWillNotDraw(false);
        seedStars();
        startTime = System.currentTimeMillis();
    }

    private void seedStars() {
        final Random rnd = new Random(20241124L);
        for (int i = 0; i < STAR_COUNT; i++) {
            starX[i] = rnd.nextFloat();
            starY[i] = rnd.nextFloat() * 0.86f;
            starR[i] = 0.6f + rnd.nextFloat() * 1.5f;
            starPhase[i] = rnd.nextFloat() * 6.283f;
            // Mostly white-blue, with an occasional violet or gold star.
            final int pick = rnd.nextInt(10);
            starColor[i] = pick < 7 ? 0xFFFFFFFF
                    : pick < 9 ? 0xFFB9A8FF
                    : 0xFFFFD98A;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        // Sky: a three-stop vertical wash, light enough at the top that the
        // action bar's glow reads against it.
        skyPaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{C_INDIGO, C_MID, C_DEEP},
                new float[]{0f, 0.42f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, skyPaint);
        skyPaint.setShader(null);

        // Two wide coloured glows: one blue from the upper left, one violet from
        // the lower right, so the backdrop is not a flat gradient.
        glowPaint.setShader(new RadialGradient(
                w * 0.14f, h * 0.06f, w * 0.95f,
                new int[]{withAlpha(GLOW_BLUE, 0.30f), 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);
        glowPaint.setShader(null);

        glowPaint.setShader(new RadialGradient(
                w * 0.92f, h * 0.62f, w * 0.85f,
                new int[]{withAlpha(GLOW_VIOLET, 0.22f), 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowPaint);
        glowPaint.setShader(null);

        // Stars, each breathing on its own phase so the field never pulses in
        // unison.
        final float t = (System.currentTimeMillis() - startTime) / 1000f;
        starPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < STAR_COUNT; i++) {
            final float twinkle = 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.sin(
                    t * (0.7f + (i % 5) * 0.23f) + starPhase[i]));
            starPaint.setColor(withAlpha(starColor[i], 0.25f + 0.65f * twinkle));
            canvas.drawCircle(starX[i] * w, starY[i] * h, dpf2(starR[i]), starPaint);
        }

        invalidate();
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0x00FFFFFF) | (((int) (255 * Math.min(1f, alpha))) << 24);
    }
}
