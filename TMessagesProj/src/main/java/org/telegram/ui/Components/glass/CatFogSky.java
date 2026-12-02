package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.ui.ActionBar.Theme;

import java.util.Random;

/**
 * The hub's backdrop: a night gradient with drifting fog blobs, a light pool and
 * twinkling stars.
 *
 * <p>Shaders are built once in {@link #onSizeChanged} and moved by rewriting their
 * local matrix, so a frame allocates nothing. The frame loop only runs while the
 * view is attached, visible and not in power save.
 */
public class CatFogSky extends View {

    private static final long FRAME_MS = 33L;
    private static final int STAR_COUNT = 40;

    /**
     * The sky is built from the accent the user picked in their theme, so a page
     * carrying the Cat effect matches the app instead of dropping a fixed violet
     * panel into it. The accent is pushed down in value for the base gradient and
     * reused, lifted, for the fog blobs.
     */
    /**
     * The backdrop is the theme's own background darkened toward black, so a Cat
     * page sits on the same surface as the rest of the app. The accent is used
     * only for the faint fog tint, which is what keeps a little of the hub's
     * game atmosphere without fighting the theme.
     */
    private static int backgroundBase() {
        return Theme.getColor(Theme.key_windowBackgroundGray);
    }

    /** The user's accent, via the same key the bottom bar's selected tab uses. */
    private static int accentBase() {
        return Theme.getColor(Theme.key_glass_tabSelected);
    }

    /** Pushes a colour toward black while keeping its hue. */
    private static int shade(int base, float keep) {
        return Color.rgb(
                Math.min(255, Math.round(Color.red(base) * keep)),
                Math.min(255, Math.round(Color.green(base) * keep)),
                Math.min(255, Math.round(Color.blue(base) * keep)));
    }

    /**
     * x, y, radius, alpha, speed, phase — one row per fog blob. Speeds are high
     * enough that a blob crosses a visible share of its travel inside a second or
     * two; at a fifth of this the drift was imperceptible from one frame to the
     * next and the backdrop read as a still image.
     */
    private static final float[][] FOG = {
            {0.22f, 0.16f, 0.62f, 0.30f, 0.50f, 0.0f},
            {0.80f, 0.36f, 0.55f, 0.26f, 0.38f, 1.7f},
            {0.45f, 0.70f, 0.70f, 0.22f, 0.30f, 3.1f},
    };

    /** Travel as a share of the view's width/height, so the drifts are visible. */
    private static final float FOG_DRIFT_X = 0.16f;
    private static final float FOG_DRIFT_Y = 0.11f;

    private final Paint skyPaint = new Paint();
    private final Paint fogPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint poolPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RadialGradient[] fogShaders = new RadialGradient[FOG.length];

    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starR = new float[STAR_COUNT];
    private final float[] starPhase = new float[STAR_COUNT];

    private long lastFrame = SystemClock.uptimeMillis();
    private int builtAccent;
    private float clock;
    private boolean active = true;
    private boolean scheduled;
    private boolean powerSaving;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            scheduled = false;
            invalidate();
        }
    };

    public CatFogSky(Context context) {
        super(context);
        setWillNotDraw(false);

        final Random random = new Random(20251125L);
        for (int i = 0; i < STAR_COUNT; i++) {
            starX[i] = random.nextFloat();
            starY[i] = random.nextFloat();
            starR[i] = dpf2(0.7f + random.nextFloat() * 1.1f);
            starPhase[i] = random.nextFloat() * 6.2832f;
        }
        starPaint.setStyle(Paint.Style.FILL);
    }

    /** Stops the frame loop; call from the host's onPause. */
    public void setActive(boolean active) {
        this.active = active;
        if (!active) {
            removeCallbacks(tick);
            scheduled = false;
        } else {
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        final PowerManager pm = (PowerManager) getContext()
                .getSystemService(Context.POWER_SERVICE);
        powerSaving = pm != null && pm.isPowerSaveMode();
        invalidate();
    }


    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(tick);
        scheduled = false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuild(w, h);
    }

    private void rebuild(int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        final int base = backgroundBase();
        final int accent = accentBase();
        // The theme's background, going darker down the page. Kept legible as a
        // surface, not a black hole.
        skyPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                new int[]{shade(base, 0.75f), shade(base, 0.50f), shade(base, 0.30f)},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));

        // A light pool lifted toward the accent: the one place the theme colour
        // shows through the backdrop.
        final int pool = CatFx.mix(0xFFFFFFFF, accent, 0.28f);
        poolPaint.setShader(new RadialGradient(w * 0.5f, h * 0.20f, w * 0.90f,
                new int[]{CatFx.alpha(pool, 0.10f), CatFx.alpha(pool, 0f)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));

        // Fog carries a trace of the accent so the drift reads as atmosphere
        // rather than grey noise, but stays under 10% alpha.
        for (int i = 0; i < FOG.length; i++) {
            final int tint = CatFx.mix(0xFFFFFFFF, accent, 0.45f);
            final int alpha = Math.round(255f * FOG[i][3] * 0.26f);
            fogShaders[i] = new RadialGradient(0f, 0f, 1f,
                    new int[]{CatFx.alpha(tint, alpha / 255f), CatFx.alpha(tint, 0f)},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        // The shaders carry the theme's accent. One int compare per frame keeps
        // the sky in step with a theme switch without registering a listener.
        final int accent = accentBase();
        if (accent != builtAccent) {
            builtAccent = accent;
            rebuild(w, h);
        }

        final long now = SystemClock.uptimeMillis();
        final float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (!powerSaving) {
            clock += dt;
        }

        canvas.drawRect(0f, 0f, w, h, skyPaint);

        for (int i = 0; i < FOG.length; i++) {
            final float[] blob = FOG[i];
            final float cx = (blob[0] + FOG_DRIFT_X * (float) Math.sin(clock * blob[4] + blob[5])) * w;
            final float cy = (blob[1] + FOG_DRIFT_Y * (float) Math.cos(clock * blob[4] * 0.8f + blob[5])) * h;
            final float radius = blob[2] * w;
            matrix.setScale(radius, radius);
            matrix.postTranslate(cx, cy);
            fogShaders[i].setLocalMatrix(matrix);
            fogPaint.setShader(fogShaders[i]);
            canvas.drawCircle(cx, cy, radius, fogPaint);
        }

        canvas.drawRect(0f, 0f, w, h, poolPaint);

        // No starfield: Telegram has none, and forty twinkling points competed
        // with the content. The drift alone carries the page's life.
        if (active && !powerSaving) {
            schedule();
        }
    }

    private void schedule() {
        if (!scheduled) {
            scheduled = true;
            postDelayed(tick, FRAME_MS);
        }
    }
}
