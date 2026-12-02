package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import android.graphics.drawable.Drawable;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The hub's featured banner: a text strip at the top, artwork filling the rest.
 * The text is never wider than {@link CatDims#BANNER_TEXT_MAX} of the body so it
 * cannot collide with the cat regardless of translation or screen width.
 *
 * Every left/right decision goes through {@link CatRtl}. Children are clipped to
 * the round-rect body so no art spills outside the rim.
 */
public class CatWheelBanner extends FrameLayout {

    private static final int C_PINK = 0xFFF02BD8;
    private static final int C_VIOLET = 0xFF6C1BD9;
    private static final int C_HOT = 0xFFFF2D55;

    /** The artwork is 640x384; keeping that ratio is what stops the wheel cropping. */
    private static final float ART_RATIO = 640f / 384f;

    /**
     * Vertical room outside the art: the text strip at the top
     * ({@link CatDims#BANNER_ART_TOP}) plus the body inset and shadow drop at
     * the bottom. CatHubFragment adds this to the art's natural height to get
     * the row height.
     */
    public static final float TEXT_BAND_DP = CatDims.BANNER_ART_TOP
            + CatDims.BODY_INSET + CatDims.SHADOW_DROP;

    // ── pre-allocated draw objects ──────────────────────────────────────────
    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path();
    private final Path clipPath = new Path();
    private final RectF rect = new RectF();

    private final BlurMaskFilter shadowBlur =
            new BlurMaskFilter(dpf2(12f), BlurMaskFilter.Blur.NORMAL);
    private final BlurMaskFilter pinkGlowBlur =
            new BlurMaskFilter(dpf2(22f), BlurMaskFilter.Blur.NORMAL);

    private Shader bedShader;
    private Shader topBandShader;
    private Shader pinkCornerShader;
    private Shader violetCornerShader;
    private Shader rimShader;
    private float shaderW, shaderH;

    // ── child views ─────────────────────────────────────────────────────────
    private final TextView titleView;
    private final TextView subView;
    private final ImageView artView;
    private final LinearLayout column;

    private final AnimatedFloat press = new AnimatedFloat(this, 140, CubicBezierInterpolator.EASE_OUT);
    private float pressTarget;
    private boolean entered;
    private long pendingEnterDelay = -1;

    // ────────────────────────────────────────────────────────────────────────

    public CatWheelBanner(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);

        // The art is cropped to the cat and the wheel only; its own baked
        // lettering was removed so the title can be localised text.
        artView = new ImageView(context);
        artView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final Drawable d = ContextCompat.getDrawable(context, R.drawable.cat_wheel);
        if (d != null) {
            artView.setImageDrawable(d);
        }
        // Art first (so text draws over it), pushed down to leave the text strip free.
        addView(artView, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, 0, Gravity.TOP,
                (int) CatDims.BODY_INSET, CatDims.BANNER_ART_TOP,
                (int) CatDims.BODY_INSET, 0));

        // Real text in a strip at the top, so the banner works in every language.
        titleView = new TextView(context);
        titleView.setText(CatText.get(R.string.CatHubWheelTitle));
        titleView.setTextSize(CatDims.SP_HERO);
        titleView.setTextColor(0xFFFFF3A8);
        titleView.setTypeface(AndroidUtilities.getTypeface("fonts/rmedium.ttf"));
        titleView.setShadowLayer(dpf2(10f), 0f, dpf2(2f), 0xD9FF2D9E);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        CatRtl.alignStart(titleView, Gravity.CENTER_VERTICAL);

        subView = new TextView(context);
        subView.setText(CatText.get(R.string.CatHubWheelSub));
        subView.setTextSize(CatDims.SP_SUB);
        subView.setTextColor(0xE6FFFFFF);
        subView.setShadowLayer(dpf2(6f), 0f, dpf2(1f), 0xB3000000);
        subView.setMaxLines(1);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        CatRtl.alignStart(subView, Gravity.CENTER_VERTICAL);

        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(CatRtl.start() | Gravity.CENTER_VERTICAL);
        column.addView(titleView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        column.addView(subView, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        // Text strip at the top; art fills everything below it.
        addView(column, CatRtl.frame(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP, true,
                (int) CatDims.BODY_INSET + 18, 0,
                (int) CatDims.BODY_INSET + 14, 0));
    }

    // ── measurement ─────────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.UNSPECIFIED) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    Math.round(MeasureSpec.getSize(widthMeasureSpec) / ART_RATIO
                            + dpf2(TEXT_BAND_DP)),
                    MeasureSpec.EXACTLY);
        } else if (mode == MeasureSpec.AT_MOST) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY);
        }

        final int width = MeasureSpec.getSize(widthMeasureSpec);
        final int inner = Math.max(0, width - (int) dpf2(CatDims.BODY_INSET * 2f));

        // The art keeps its full aspect: width is the whole inner width, height
        // follows from ART_RATIO. Nothing is cropped.
        final int artH = Math.round(inner / ART_RATIO);
        final int artTop = dp(CatDims.BANNER_ART_TOP);
        final FrameLayout.LayoutParams artLp = (FrameLayout.LayoutParams) artView.getLayoutParams();
        if (artLp != null && artLp.height != artH) {
            artLp.height = artH;
            artLp.topMargin = artTop;
            artView.setLayoutParams(artLp);
        }

        // Limit text width so it can never run across the cat.
        final int maxText = (int) (inner * CatDims.BANNER_TEXT_MAX);
        if (titleView.getMaxWidth() != maxText) {
            titleView.setMaxWidth(maxText);
            subView.setMaxWidth(maxText);
        }

        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) return;
        shaderW = w;
        shaderH = h;

        final float inset = dpf2(CatDims.BODY_INSET);
        final float left = inset, top = inset;
        final float right = w - inset;
        final float bottom = h - dpf2(CatDims.BODY_INSET + CatDims.SHADOW_DROP);

        bedShader = new LinearGradient(left, top, right * 0.7f, bottom,
                new int[]{0xFF8E1BC4, 0xFF4A1160, 0xFF1A0722},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);

        topBandShader = new LinearGradient(0f, top, 0f, top + (bottom - top) * 0.55f,
                new int[]{0x30FFFFFF, 0x08FFFFFF, 0x00000000},
                new float[]{0f, 0.34f, 1f}, Shader.TileMode.CLAMP);

        pinkCornerShader = new RadialGradient(
                left + (right - left) * 0.18f, top - (bottom - top) * 0.25f, w * 0.9f,
                new int[]{Theme.multAlpha(C_PINK, 0.42f), 0x00000000},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP);

        violetCornerShader = new RadialGradient(
                right + (left - right) * 0.10f, bottom, w * 0.75f,
                new int[]{Theme.multAlpha(C_VIOLET, 0.34f), 0x00000000},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP);

        rimShader = new LinearGradient(left, top, right, bottom,
                new int[]{
                        Theme.multAlpha(C_PINK, 0.95f),
                        0x9AFF7BE8,
                        Theme.multAlpha(C_HOT, 0.55f)
                },
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);

        // Clip path for dispatchDraw.
        rect.set(left, top, right, bottom);
        clipPath.reset();
        clipPath.addRoundRect(rect, dpf2(24f), dpf2(24f), Path.Direction.CW);
    }

    // ── clipping ────────────────────────────────────────────────────────────

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        canvas.save();
        canvas.clipPath(clipPath);
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    // ── entrance ────────────────────────────────────────────────────────────

    public void animateEnter(long delay) {
        if (entered) return;
        pendingEnterDelay = delay;
        if (isAttachedToWindow()) startEnter();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (pendingEnterDelay >= 0 && !entered) startEnter();
    }

    private void startEnter() {
        if (entered) return;
        entered = true;
        final long delay = Math.max(0, pendingEnterDelay);
        pendingEnterDelay = -1;
        setAlpha(0f);
        setScaleX(0.95f);
        setScaleY(0.95f);
        setTranslationY(dp(10));
        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(420)
                .setInterpolator(new OvershootInterpolator(0.6f))
                .start();
    }

    // ── press ───────────────────────────────────────────────────────────────

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        pressTarget = pressed ? 1f : 0f;
        invalidate();
    }

    // ── draw ────────────────────────────────────────────────────────────────

    private void buildBody(float l, float t, float r, float b, float radius) {
        rect.set(l, t, r, b);
        body.reset();
        body.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) return;

        if (w != shaderW || h != shaderH || bedShader == null) {
            onSizeChanged((int) w, (int) h, (int) shaderW, (int) shaderH);
        }

        final float pressed = press.set(pressTarget);
        final float inset = dpf2(CatDims.BODY_INSET);
        final float left = inset, top = inset;
        final float right = w - inset;
        final float bottom = h - dpf2(CatDims.BODY_INSET + CatDims.SHADOW_DROP);
        final float radius = dpf2(24f);

        // 0. Shadow and a magenta bloom under the banner.
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0xB8000000);
        shadowPaint.setMaskFilter(shadowBlur);
        buildBody(left, top + dpf2(CatDims.SHADOW_DROP), right, bottom + dpf2(CatDims.SHADOW_DROP), radius);
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setColor(Theme.multAlpha(C_PINK, lerp(0.30f, 0.48f, pressed)));
        shadowPaint.setMaskFilter(pinkGlowBlur);
        buildBody(left, top + dpf2(CatDims.SHADOW_DROP), right, bottom, radius);
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setMaskFilter(null);

        buildBody(left, top, right, bottom, radius);

        // 1. Bed: magenta to violet, matching the art's dominant hues.
        bodyPaint.setShader(bedShader);
        canvas.drawPath(body, bodyPaint);
        bodyPaint.setShader(null);

        // 2. Lit upper face.
        glowPaint.setShader(topBandShader);
        canvas.drawPath(body, glowPaint);
        glowPaint.setShader(null);

        // 3. Two accent glows.
        glowPaint.setShader(pinkCornerShader);
        canvas.drawPath(body, glowPaint);
        glowPaint.setShader(null);

        glowPaint.setShader(violetCornerShader);
        canvas.drawPath(body, glowPaint);
        glowPaint.setShader(null);

        // 4. Neon rim plus the dim inner hairline.
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(2.0f));
        rimPaint.setShader(rimShader);
        rect.set(left + dpf2(1f), top + dpf2(1f), right - dpf2(1f), bottom - dpf2(1f));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
        rimPaint.setShader(null);
        rimPaint.setStrokeWidth(dpf2(0.9f));
        rimPaint.setColor(0x26FFFFFF);
        rect.set(left + dpf2(5f), top + dpf2(5f), right - dpf2(5f), bottom - dpf2(5f));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
    }
}