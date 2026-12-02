package org.telegram.ui.Components.glass;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

/**
 * A fan of light rays baked once into a small bitmap, then drawn rotated and scaled.
 * Baking keeps the per-frame cost to one {@code drawBitmap}.
 */
public class CatLightRays {

    private static final int BAKE = 256;

    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();

    public CatLightRays(int color, int rays, float peakAlpha) {
        bitmap = Bitmap.createBitmap(BAKE, BAKE, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);

        final int steps = rays * 2;
        final int[] colors = new int[steps];
        final float[] positions = new float[steps];
        for (int i = 0; i < steps; i++) {
            positions[i] = i / (float) steps;
            colors[i] = (i % 2 == 0) ? CatFx.alpha(color, peakAlpha) : 0x00000000;
        }

        final Paint sweep = new Paint(Paint.ANTI_ALIAS_FLAG);
        sweep.setShader(new SweepGradient(BAKE / 2f, BAKE / 2f, colors, positions));
        canvas.drawRect(0f, 0f, BAKE, BAKE, sweep);

        // Fade the rays out toward the centre so they read as light, not a pinwheel.
        final Paint fade = new Paint(Paint.ANTI_ALIAS_FLAG);
        fade.setShader(new RadialGradient(BAKE / 2f, BAKE / 2f, BAKE / 2f,
                new int[]{0x00000000, 0x00000000, 0xFF000000},
                new float[]{0f, 0.28f, 1f}, Shader.TileMode.CLAMP));
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        canvas.drawRect(0f, 0f, BAKE, BAKE, fade);

        paint.setAlpha(Math.round(255f * CatFx.clamp01(peakAlpha)));
    }

    public void draw(Canvas canvas, float cx, float cy, float radius, float rotationDeg, float alpha) {
        if (bitmap.isRecycled()) {
            return;
        }
        paint.setAlpha(Math.round(255f * CatFx.clamp01(alpha)));
        dst.set(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.save();
        canvas.rotate(rotationDeg, cx, cy);
        canvas.drawBitmap(bitmap, null, dst, paint);
        canvas.restore();
    }

    public void recycle() {
        if (!bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }
}
