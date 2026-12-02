package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * The wheel-of-fortune disc: eight sectors, chasing rim bulbs, a fixed lighting pass
 * over the spinning disc, and a pointer that ticks as sectors pass it.
 *
 * <p>The winning index is never chosen here. Call {@link #spinTo(int)} with the index
 * the server returned; this view only animates to it.
 */
public class CatWheelView extends View {

    public interface Listener {
        void onSpinEnd(int index, int value);
    }

    public static final int PRIZE_BOX = -1;

    private static final int[] VALUE = {50, 100, 0, 200, PRIZE_BOX, 500, 150, 25};
    private static final int[] SECTOR_COLOR = {
            0xFF8E1BC4, 0xFFC0268F, 0xFF2A2F5C, 0xFF9B2BC4,
            0xFFC0268F, 0xFFE5A223, 0xFF7A28C8, 0xFFB02AA8,
    };

    private static final float SECTOR_DEG = 360f / VALUE.length;
    private static final int BULBS = 24;
    private static final long FRAME_MS = 33L;

    private static final int C_PINK = 0xFFFF4FD8;
    private static final int C_HOT = 0xFFFF2D55;
    private static final int C_DEEP = 0xFF1A0722;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path wedgePath = new Path();
    private final Path discClip = new Path();
    private final Path catFace = new Path();
    private final Path starPath = new Path();
    private final Path pointerPath = new Path();
    private final RectF viewBox = new RectF();
    private final RectF catHead = new RectF();

    private CatLightRays rays;
    private CatConfettiView.Sink confettiSink;
    private Listener listener;

    private Shader discLight;
    private Shader discShade;
    private Shader hubGlow;

    private float unit = 1f;
    private float centerX;
    private float centerY;

    private float rotation;
    private float clock;
    private float rayAngle;
    private float tickAmp;
    private int lastSector;
    private int winIndex = -1;
    private long winStart;
    private boolean spinning;
    private boolean active = true;
    private boolean scheduled;
    private boolean powerSaving;
    private long lastFrame = SystemClock.uptimeMillis();
    private ValueAnimator spinAnimator;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            scheduled = false;
            invalidate();
        }
    };

    public CatWheelView(Context context) {
        super(context);
        setWillNotDraw(false);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFFFFFFF);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        // One sector, centred on 12 o'clock, reused for every slot by rotating.
        wedgePath.moveTo(0f, 0f);
        wedgePath.arcTo(viewBox, -90f - SECTOR_DEG / 2f, SECTOR_DEG);
        wedgePath.close();

        buildCatFace();

        rays = new CatLightRays(0xFFFF8CE6, 12, 0.16f);
    }

    public void setConfettiSink(CatConfettiView.Sink sink) {
        confettiSink = sink;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private void buildCatFace() {
        // A simple cat head for the hub: two ears and a rounded face.
        catFace.reset();
        catFace.moveTo(-0.34f, 0.02f);
        catFace.lineTo(-0.26f, -0.30f);
        catFace.lineTo(-0.05f, -0.12f);
        catFace.lineTo(0.05f, -0.12f);
        catFace.lineTo(0.26f, -0.30f);
        catFace.lineTo(0.34f, 0.02f);
        catFace.lineTo(0.26f, 0.22f);
        catFace.lineTo(-0.26f, 0.22f);
        catFace.close();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        unit = Math.min(w, h) / 280f;
        centerX = w / 2f;
        centerY = h / 2f + 4f * unit;

        final float radius = 110f * unit;
        viewBox.set(-radius, -radius, radius, radius);

        discLight = new RadialGradient(-radius * 0.40f, -radius * 0.50f, radius * 1.5f,
                new int[]{0x4DFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.65f}, Shader.TileMode.CLAMP);
        discShade = new RadialGradient(radius * 0.50f, radius * 0.60f, radius * 1.3f,
                new int[]{0x7F05020F, 0x0005020F},
                new float[]{0f, 0.72f}, Shader.TileMode.CLAMP);
        hubGlow = new RadialGradient(0f, 0f, radius * 0.22f,
                new int[]{CatFx.alpha(C_PINK, 0.55f), 0x00000000},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP);

        textPaint.setTextSize(16f * unit);

        discClip.reset();
        discClip.addCircle(0f, 0f, 110f, Path.Direction.CW);
        catFace.reset();
        buildCatFace();

        if (rays != null) {
            rays.recycle();
            rays = null;
        }
        rays = new CatLightRays(0xFFFF8CE6, 12, 0.16f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        final android.os.PowerManager pm = (android.os.PowerManager) getContext()
                .getSystemService(Context.POWER_SERVICE);
        powerSaving = pm != null && pm.isPowerSaveMode();
        lastFrame = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Stops the idle frame loop; call from the host's onPause. */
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
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(tick);
        scheduled = false;
        if (spinAnimator != null) {
            spinAnimator.cancel();
        }
        if (rays != null) {
            rays.recycle();
            rays = null;
        }
    }

    /** Animates the disc to rest on {@code index}; the index itself comes from the server. */
    public void spinTo(int index) {
        if (spinning || index < 0 || index >= VALUE.length) {
            return;
        }
        spinning = true;
        winIndex = -1;

        final float from = rotation;
        final float current = ((rotation % 360f) + 360f) % 360f;
        final float target = ((-index * SECTOR_DEG) % 360f + 360f) % 360f;
        final float to = rotation + 360f * 5f + ((target - current + 360f) % 360f);
        lastSector = sectorOf(rotation);

        spinAnimator = ValueAnimator.ofFloat(0f, 1f);
        spinAnimator.setDuration(4200L);
        spinAnimator.setInterpolator(new CubicBezierInterpolator(0.12, 0.62, 0.08, 1.0));
        spinAnimator.addUpdateListener(a -> {
            rotation = from + (to - from) * (float) a.getAnimatedValue();
            final int sector = sectorOf(rotation);
            if (sector != lastSector) {
                lastSector = sector;
                tickAmp = 1f;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            invalidate();
        });
        spinAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                spinning = false;
                if (cancelled) {
                    return;
                }
                rotation = to;
                winIndex = index;
                winStart = SystemClock.uptimeMillis();
                if (confettiSink != null && VALUE[index] != 0) {
                    confettiSink.burst(centerX, getTop() + centerY);
                }
                if (listener != null) {
                    listener.onSpinEnd(index, VALUE[index]);
                }
            }
        });
        spinAnimator.start();
    }

    public boolean isSpinning() {
        return spinning;
    }

    private static int sectorOf(float deg) {
        return (int) Math.floor(((((deg + SECTOR_DEG / 2f) % 360f) + 360f) % 360f) / SECTOR_DEG);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (unit <= 0f) {
            return;
        }

        final long now = SystemClock.uptimeMillis();
        final float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        clock += dt;
        rayAngle = (rayAngle + dt * (spinning ? 90f : 12f)) % 360f;
        tickAmp = Math.max(0f, tickAmp - dt * 4f);

        if (rays != null) {
            rays.draw(canvas, centerX, centerY, 150f * unit, rayAngle, spinning ? 0.9f : 0.55f);
        }

        canvas.save();
        canvas.translate(centerX, centerY);
        canvas.scale(unit, unit);

        drawRim(canvas);
        drawSectors(canvas);
        drawLighting(canvas);
        drawHub(canvas);

        canvas.restore();

        drawPointer(canvas);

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

    private void drawRim(Canvas canvas) {
        fillPaint.setShader(null);
        fillPaint.setColor(C_DEEP);
        canvas.drawCircle(0f, 0f, 124f, fillPaint);

        strokePaint.setShader(null);
        strokePaint.setStrokeWidth(3f);
        strokePaint.setColor(C_PINK);
        canvas.drawCircle(0f, 0f, 124f, strokePaint);

        strokePaint.setStrokeWidth(1f);
        strokePaint.setColor(0x33FFFFFF);
        canvas.drawCircle(0f, 0f, 118f, strokePaint);

        fillPaint.setColor(0xFFFFFFFF);
        for (int i = 0; i < BULBS; i++) {
            final float angle = (float) Math.toRadians(i * (360.0 / BULBS));
            final float chase = 0.5f + 0.5f * (float) Math.cos(
                    2.0 * Math.PI * (clock * 1.1f - i / (float) BULBS));
            final float x = (float) Math.cos(angle) * 119.5f;
            final float y = (float) Math.sin(angle) * 119.5f;
            fillPaint.setColor(CatFx.alpha(0xFFFFFFFF, 0.20f + 0.80f * chase));
            canvas.drawCircle(x, y, 2.2f, fillPaint);
        }
        fillPaint.setColor(0xFFFFFFFF);
    }

    private void drawSectors(Canvas canvas) {
        canvas.save();
        canvas.rotate(rotation);

        for (int i = 0; i < VALUE.length; i++) {
            canvas.save();
            canvas.rotate(i * SECTOR_DEG);

            fillPaint.setShader(null);
            fillPaint.setColor(SECTOR_COLOR[i]);
            canvas.drawPath(wedgePath, fillPaint);

            strokePaint.setStrokeWidth(1.4f);
            strokePaint.setColor(0x40000000);
            canvas.drawPath(wedgePath, strokePaint);

            drawSectorLabel(canvas, i);
            canvas.restore();
        }

        if (winIndex >= 0) {
            final float elapsed = (now() - winStart) / 1000f;
            if (elapsed < 3.2f) {
                canvas.save();
                canvas.rotate(winIndex * SECTOR_DEG);
                fillPaint.setColor(CatFx.alpha(0xFFFFFFFF,
                        0.34f * (0.5f + 0.5f * (float) Math.sin(elapsed * 12f))));
                canvas.drawPath(wedgePath, fillPaint);
                canvas.restore();
            }
        }

        canvas.restore();
    }

    private void drawSectorLabel(Canvas canvas, int index) {
        final int value = VALUE[index];
        if (value == PRIZE_BOX) {
            drawGift(canvas);
        } else if (value == 0) {
            drawCross(canvas);
        } else {
            final float y = -74f;
            canvas.drawText(String.valueOf(value), 0f, y, textPaint);
            drawStar(canvas, y - 16f);
        }
    }

    private void drawStar(Canvas canvas, float y) {
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(0xCCFFFFFF);
        final float r = 4.5f;
        starPath.reset();
        for (int i = 0; i < 10; i++) {
            final double angle = Math.toRadians(-90 + i * 36);
            final float radius = (i % 2 == 0) ? r : r * 0.45f;
            final float px = (float) Math.cos(angle) * radius;
            final float py = y + (float) Math.sin(angle) * radius;
            if (i == 0) {
                starPath.moveTo(px, py);
            } else {
                starPath.lineTo(px, py);
            }
        }
        starPath.close();
        canvas.drawPath(starPath, strokePaint);
    }

    private void drawGift(Canvas canvas) {
        strokePaint.setStrokeWidth(1.6f);
        strokePaint.setColor(0xE6FFFFFF);
        final float top = -84f;
        canvas.drawRect(-7f, top + 6f, 7f, top + 18f, strokePaint);
        canvas.drawRect(-9f, top, 9f, top + 6f, strokePaint);
        canvas.drawLine(0f, top, 0f, top + 18f, strokePaint);
        canvas.drawLine(-5f, top - 4f, 0f, top, strokePaint);
        canvas.drawLine(5f, top - 4f, 0f, top, strokePaint);
    }

    private void drawCross(Canvas canvas) {
        strokePaint.setStrokeWidth(1.6f);
        strokePaint.setColor(0x99FFFFFF);
        final float c = -74f;
        canvas.drawLine(-5f, c - 5f, 5f, c + 5f, strokePaint);
        canvas.drawLine(5f, c - 5f, -5f, c + 5f, strokePaint);
    }

    private void drawLighting(Canvas canvas) {
        fillPaint.setShader(discShade);
        canvas.drawCircle(0f, 0f, 110f, fillPaint);
        fillPaint.setShader(discLight);
        canvas.drawCircle(0f, 0f, 110f, fillPaint);
        fillPaint.setShader(null);
    }

    private void drawHub(Canvas canvas) {
        fillPaint.setColor(C_DEEP);
        canvas.drawCircle(0f, 0f, 21f, fillPaint);

        fillPaint.setShader(hubGlow);
        canvas.drawCircle(0f, 0f, 21f, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setStrokeWidth(2.4f);
        strokePaint.setColor(C_PINK);
        canvas.drawCircle(0f, 0f, 21f, strokePaint);

        canvas.save();
        canvas.scale(46f, 46f);
        fillPaint.setColor(C_PINK);
        canvas.drawPath(catFace, fillPaint);
        canvas.restore();

        fillPaint.setColor(C_DEEP);
        canvas.drawCircle(-3.4f, 1.5f, 1.5f, fillPaint);
        canvas.drawCircle(3.4f, 1.5f, 1.5f, fillPaint);
    }

    private void drawPointer(Canvas canvas) {
        canvas.save();
        canvas.translate(centerX, centerY);
        canvas.scale(unit, unit);

        final float wobble = tickAmp > 0f
                ? 10f * (float) Math.sin(Math.PI * (1f - tickAmp)) : 0f;

        canvas.rotate(wobble, 0f, -118f);

        pointerPath.reset();
        pointerPath.moveTo(0f, -96f);
        pointerPath.lineTo(-11f, -128f);
        pointerPath.lineTo(0f, -120f);
        pointerPath.lineTo(11f, -128f);
        pointerPath.close();

        glowPaint.setShader(null);
        glowPaint.setColor(C_HOT);
        canvas.drawPath(pointerPath, glowPaint);

        strokePaint.setStrokeWidth(1.2f);
        strokePaint.setColor(0xE6FFFFFF);
        canvas.drawPath(pointerPath, strokePaint);

        canvas.restore();
    }

    private static long now() {
        return SystemClock.uptimeMillis();
    }
}
