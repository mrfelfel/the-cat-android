package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * A full-screen, touch-transparent overlay that rains confetti on a win. Add it above
 * the hub's content and call {@link #burst} when a prize lands.
 */
public class CatConfettiView extends View {

    public interface Sink {
        void burst(float x, float y);
    }

    private static final int COUNT = 120;
    private static final int[] COLORS = {
            0xFFFF4FD8, 0xFFC0268F, 0xFFE5A223, 0xFF9B2BC4, 0xFFFFFFFF,
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final float[] x = new float[COUNT];
    private final float[] y = new float[COUNT];
    private final float[] vx = new float[COUNT];
    private final float[] vy = new float[COUNT];
    private final float[] size = new float[COUNT];
    private final int[] color = new int[COUNT];

    private long start;
    private boolean running;
    private long lastFrame;

    public CatConfettiView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    /** Pass to a wheel so it can report a win without knowing about this view. */
    public Sink sink() {
        return this::burst;
    }

    public void burst(float originX, float originY) {
        for (int i = 0; i < COUNT; i++) {
            x[i] = originX + (random.nextFloat() - 0.5f) * dp(80);
            y[i] = originY + (random.nextFloat() - 0.5f) * dp(40);
            final float angle = (float) (random.nextFloat() * Math.PI * 2);
            final float speed = dp(240) + random.nextFloat() * dp(420);
            vx[i] = (float) Math.cos(angle) * speed;
            vy[i] = (float) Math.sin(angle) * speed - dp(260);
            size[i] = dp(3) + random.nextFloat() * dp(4);
            color[i] = COLORS[random.nextInt(COLORS.length)];
        }
        start = SystemClock.uptimeMillis();
        lastFrame = start;
        running = true;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        running = false;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!running) {
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        final float elapsed = (now - start) / 1000f;
        if (elapsed > 2.4f) {
            running = false;
            return;
        }

        final float fade = 1f - CatFx.clamp01((elapsed - 1.6f) / 0.8f);
        final float gravity = dp(900);

        for (int i = 0; i < COUNT; i++) {
            vy[i] += gravity * dt;
            x[i] += vx[i] * dt;
            y[i] += vy[i] * dt;
            paint.setColor(color[i]);
            paint.setAlpha(Math.round(255f * fade));
            canvas.drawCircle(x[i], y[i], size[i], paint);
        }

        postInvalidateOnAnimation();
    }
}
