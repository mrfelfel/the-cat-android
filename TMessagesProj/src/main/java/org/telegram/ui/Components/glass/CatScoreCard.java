package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.TextViewCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The hero card at the top of the Cat hub: mascot, star score, level pill and a
 * progress bar to the next level. Levels come from Tl_starsRating; with no
 * rating the card renders an explicit empty state.
 *
 * Every left/right decision goes through {@link CatRtl} — the fork forces
 * {@code LocaleController.isRTL} to false for Persian, so framework RTL is dead.
 *
 * The body is inset inside the view's bounds so the freed margin holds a real
 * drop shadow. All drawing objects are pre-allocated; {@code onDraw} is
 * allocation-free.
 */
public class CatScoreCard extends FrameLayout {

    /** The hub's single hot red, echoed here to close the progress bar. */
    private static final int C_HOT = 0xFFFF2D55;

    // ── pre-allocated draw objects ──────────────────────────────────────────
    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path body = new Path();
    private final Path clipPath = new Path();
    private final RectF bodyRect = new RectF();
    private final RectF trackRect = new RectF();
    private final RectF fillRect = new RectF();
    private final Matrix barMatrix = new Matrix();

    private final BlurMaskFilter shadowBlur =
            new BlurMaskFilter(dpf2(11f), BlurMaskFilter.Blur.NORMAL);
    private final BlurMaskFilter accentGlowBlur =
            new BlurMaskFilter(dpf2(20f), BlurMaskFilter.Blur.NORMAL);
    private final BlurMaskFilter barBloom =
            new BlurMaskFilter(dpf2(7f), BlurMaskFilter.Blur.NORMAL);
    private final BlurMaskFilter capBloom =
            new BlurMaskFilter(dpf2(6f), BlurMaskFilter.Blur.NORMAL);

    // shaders rebuilt in onSizeChanged
    private Shader bodyShader;
    private Shader sheenTopShader;
    private Shader sheenCornerShader;
    private Shader rimShader;
    private Shader barShader;

    private float shaderW, shaderH;

    // ── child views ─────────────────────────────────────────────────────────
    private final LinearLayout column;

    private final TextView titleView;
    private final TextView scoreView;
    private final TextView levelView;
    private final TextView hintView;

    private final AnimatedFloat progress = new AnimatedFloat(this, 420,
            CubicBezierInterpolator.EASE_OUT_QUINT);

    private float targetProgress;
    private boolean entered;

    // ────────────────────────────────────────────────────────────────────────

    public CatScoreCard(Context context) {
        super(context);
        setWillNotDraw(false);

        // No mascot: the card is a plain surface carrying the number and the
        // progress bar. The artwork was a full-colour illustration and was the
        // one thing on the page that could not follow the theme.

        // ── text labels ────────────────────────────────────────────────────
        titleView = makeText(context, CatDims.SP_LABEL, false, false);
        titleView.setText(CatText.get(R.string.CatHubYourScore));
        titleView.setLetterSpacing(0f);
        titleView.setMaxLines(1);
        CatRtl.alignStart(titleView, Gravity.CENTER_VERTICAL);

        scoreView = makeText(context, CatDims.SP_SCORE_MAX, true, true);
        scoreView.setText(CatText.get(R.string.CatHubNoScore));
        scoreView.setIncludeFontPadding(false);
        scoreView.setMaxLines(1);
        CatRtl.alignStart(scoreView, Gravity.CENTER_VERTICAL);
        // Autosize so long numbers shrink instead of spilling into the mascot.
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(scoreView,
                (int) CatDims.SP_SCORE_MIN, (int) CatDims.SP_SCORE_MAX, 1,
                TypedValue.COMPLEX_UNIT_SP);

        levelView = makeText(context, CatDims.SP_LABEL, true, true);
        levelView.setVisibility(GONE);
        levelView.setMaxLines(1);

        hintView = makeText(context, CatDims.SP_SUB, false, false);
        hintView.setMaxLines(1);
        hintView.setEllipsize(TextUtils.TruncateAt.END);
        CatRtl.alignStart(hintView, Gravity.CENTER_VERTICAL);

        // ── level pill: [crown][text] in reading order ─────────────────────
        final ImageView crownView = new ImageView(context);
        crownView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final Drawable crown = ContextCompat.getDrawable(context, CatIcons.LEADERBOARD);
        if (crown != null) {
            crownView.setImageDrawable(crown);
        }

        final LinearLayout levelRow = new LinearLayout(context);
        levelRow.setOrientation(LinearLayout.HORIZONTAL);
        levelRow.setGravity(Gravity.CENTER_VERTICAL);
        levelRow.setBackground(new LevelPill());
        levelRow.setPadding(dp(10), dp(4), dp(10), dp(4));
        final LinearLayout.LayoutParams crownLp =
                CatRtl.linear(13, 13, Gravity.CENTER_VERTICAL, 0, 0, 4, 0);
        final LinearLayout.LayoutParams levelLp = LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        // LinearLayout does not mirror child order in RTL; reverse manually.
        if (CatRtl.rtl()) {
            levelRow.addView(levelView, levelLp);
            levelRow.addView(crownView, crownLp);
        } else {
            levelRow.addView(crownView, crownLp);
            levelRow.addView(levelView, levelLp);
        }

        // ── meta row: [pill][hint] in reading order ────────────────────────
        final LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(CatRtl.start() | Gravity.CENTER_VERTICAL);
        final LinearLayout.LayoutParams pillLp = CatRtl.linear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL, 0, 0, 10, 0);
        final LinearLayout.LayoutParams hintLp = LayoutHelper.createLinear(
                0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL);
        if (CatRtl.rtl()) {
            metaRow.addView(hintView, hintLp);
            metaRow.addView(levelRow, pillLp);
        } else {
            metaRow.addView(levelRow, pillLp);
            metaRow.addView(hintView, hintLp);
        }

        // ── text column anchored to the START edge ─────────────────────────
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(CatRtl.start());
        column.addView(titleView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        column.addView(scoreView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        column.addView(metaRow, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));

        // The column's far side stops short of the cat but may overlap the
        // cloak's soft fringe by CAT_FADE_OVERLAP.
        final int catBand = CatDims.BODY_INSET + 4 + CatDims.CAT_BOX - 0;
        addView(column, CatRtl.frame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP, true,
                CatDims.BODY_INSET + CatDims.CARD_PAD,
                catBand,
                CatDims.BODY_INSET + CatDims.SCORE_TOP,
                CatDims.SCORE_BAR_ROOM));
    }

    // ────────────────────────────────────────────────────────────────────────

    private TextView makeText(Context context, float size, boolean bright, boolean bold) {
        final TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(bright ? 0xFFFBF8FF : Theme.multAlpha(0xFFFFFFFF, 0.66f));
        view.setTypeface(bold
                ? AndroidUtilities.getTypeface("fonts/rmedium.ttf")
                : Typeface.DEFAULT);
        return view;
    }

    /** The small gold-edged capsule behind the level text. */
    private static class LevelPill extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private Shader shader;

        @Override
        public void draw(@NonNull Canvas canvas) {
            final android.graphics.Rect b = getBounds();
            r.set(b.left, b.top, b.right, b.bottom);
            if (shader == null) {
                shader = new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{0x38FFD166, 0x14FFD166},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(shader);
            canvas.drawRoundRect(r, b.height() / 2f, b.height() / 2f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf2(1f));
            paint.setColor(0x8CFFD166);
            r.inset(dpf2(0.5f), dpf2(0.5f));
            canvas.drawRoundRect(r, b.height() / 2f, b.height() / 2f, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    // ── entrance ────────────────────────────────────────────────────────────

    private long pendingEnterDelay = -1;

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
        progress.set(0f, true);
        setAlpha(0f);
        setTranslationY(dp(10));
        animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(360)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    // ── rating ──────────────────────────────────────────────────────────────

    /** Null rating is the empty state the hub shows before a server reports one. */
    public void setRating(TL_stars.Tl_starsRating rating) {
        if (rating == null) {
            scoreView.setText(CatText.get(R.string.CatHubNoScore));
            levelView.setVisibility(GONE);
            hintView.setVisibility(GONE);
            targetProgress = 0;
            progress.set(0f, true);
            invalidate();
            return;
        }

        scoreView.setText(CatRtl.number(rating.stars));
        levelView.setVisibility(VISIBLE);
        levelView.setText(LocaleController.formatString(
                R.string.CatHubLevel,
                CatRtl.number(rating.level)));

        final long span = rating.next_level_stars - rating.current_level_stars;
        if (rating.next_level_stars > 0 && span > 0) {
            final long done = Math.max(0, rating.stars - rating.current_level_stars);
            final long left = Math.max(0, rating.next_level_stars - rating.stars);
            targetProgress = Math.min(1f, done / (float) span);
            hintView.setVisibility(VISIBLE);
            hintView.setText(LocaleController.formatString(
                    R.string.CatHubToNextLevel,
                    CatRtl.number(left),
                    CatRtl.number(rating.level + 1)));
        } else {
            targetProgress = 1f;
            hintView.setVisibility(VISIBLE);
            hintView.setText(CatText.get(R.string.CatHubMaxLevel));
        }
        progress.set(targetProgress);
        invalidate();
    }

    // ── measurement ─────────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode == MeasureSpec.UNSPECIFIED) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(dp(168), MeasureSpec.EXACTLY);
        } else if (mode == MeasureSpec.AT_MOST) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                    MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    // ── shaders ─────────────────────────────────────────────────────────────

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w <= 0 || h <= 0) return;
        shaderW = w;
        shaderH = h;

        final int accent = Theme.getColor(Theme.key_switchTrackBlue);
        final float inset = dpf2(CatDims.BODY_INSET);
        final float left = inset, top = inset;
        final float right = w - inset;
        final float bottom = h - dpf2(CatDims.BODY_INSET + CatDims.SHADOW_DROP);

        bodyShader = new LinearGradient(left, top, right * 0.8f, bottom,
                new int[]{
                        ColorUtils.blendARGB(accent, 0xFF3B2A8C, 0.30f),
                        ColorUtils.blendARGB(accent, 0xFF1B1046, 0.58f),
                        ColorUtils.blendARGB(accent, 0xFF08040F, 0.86f)
                },
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);

        sheenTopShader = new LinearGradient(0f, top, 0f, top + (bottom - top) * 0.62f,
                new int[]{0x36FFFFFF, 0x0CFFFFFF, 0x00000000},
                new float[]{0f, 0.32f, 1f}, Shader.TileMode.CLAMP);

        sheenCornerShader = new RadialGradient(
                left + (right - left) * 0.16f, top - (bottom - top) * 0.15f, w * 0.95f,
                new int[]{Theme.multAlpha(accent, 0.48f), Theme.multAlpha(accent, 0.12f), 0x00000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);

        rimShader = new LinearGradient(left, top, right, bottom,
                new int[]{Theme.multAlpha(accent, 1f), Theme.multAlpha(accent, 0.45f)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP);

        // Unit-length gradient 0..1; positioned per frame via barMatrix.
        barShader = new LinearGradient(0f, 0f, 1f, 0f,
                new int[]{accent, 0xFFB44BFF, C_HOT},
                new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP);

        buildBody(left, top, right, bottom);
        clipPath.set(body);
    }

    private void buildBody(float l, float t, float r, float b) {
        final float radius = dpf2(22f);
        bodyRect.set(l, t, r, b);
        body.reset();
        body.addRoundRect(bodyRect, radius, radius, Path.Direction.CW);
    }

    // ── draw ────────────────────────────────────────────────────────────────

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        canvas.save();
        canvas.clipPath(clipPath);
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final float w = getMeasuredWidth();
        final float h = getMeasuredHeight();
        if (w <= 0 || h <= 0) return;

        // Rebuild shaders if the size changed since onSizeChanged.
        if (w != shaderW || h != shaderH || bodyShader == null) {
            onSizeChanged((int) w, (int) h, (int) shaderW, (int) shaderH);
        }

        final int accent = Theme.getColor(Theme.key_switchTrackBlue);
        final float inset = dpf2(CatDims.BODY_INSET);
        final float left = inset, top = inset;
        final float right = w - inset;
        final float bottom = h - dpf2(CatDims.BODY_INSET + CatDims.SHADOW_DROP);
        final float radius = dpf2(22f);

        // 0. Shadow under the whole card, plus an accent bloom.
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0xB3000000);
        shadowPaint.setMaskFilter(shadowBlur);
        buildBody(left, top + dpf2(CatDims.SHADOW_DROP), right, bottom + dpf2(CatDims.SHADOW_DROP));
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setColor(Theme.multAlpha(accent, 0.40f));
        shadowPaint.setMaskFilter(accentGlowBlur);
        buildBody(left, top + dpf2(CatDims.SHADOW_DROP), right, bottom);
        canvas.drawPath(body, shadowPaint);
        shadowPaint.setMaskFilter(null);

        buildBody(left, top, right, bottom);

        // 1. Body gradient.
        backgroundPaint.setShader(bodyShader);
        canvas.drawPath(body, backgroundPaint);
        backgroundPaint.setShader(null);

        // 2. Lit upper face.
        sheenPaint.setShader(sheenTopShader);
        canvas.drawPath(body, sheenPaint);
        sheenPaint.setShader(null);

        // 3. Corner sheen.
        sheenPaint.setShader(sheenCornerShader);
        canvas.drawPath(body, sheenPaint);
        sheenPaint.setShader(null);

        // 4. Bright neon rim, then a dim hairline just inside it.
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dpf2(1.6f));
        rimPaint.setShader(rimShader);
        bodyRect.set(left + dpf2(0.8f), top + dpf2(0.8f),
                right - dpf2(0.8f), bottom - dpf2(0.8f));
        canvas.drawRoundRect(bodyRect, radius, radius, rimPaint);
        rimPaint.setShader(null);
        rimPaint.setStrokeWidth(dpf2(0.9f));
        rimPaint.setColor(0x24FFFFFF);
        bodyRect.set(left + dpf2(5f), top + dpf2(5f),
                right - dpf2(5f), bottom - dpf2(5f));
        canvas.drawRoundRect(bodyRect, radius, radius, rimPaint);

        // 5. Progress track and fill along the bottom — fills from START edge.
        final float trackH = dpf2(9f);
        final float pad = dpf2(CatDims.CARD_PAD);
        final float barLeft = left + pad;
        final float barRight = right - pad;
        final float barTop = bottom - dpf2(26f);
        trackRect.set(barLeft, barTop, barRight, barTop + trackH);
        trackPaint.setStyle(Paint.Style.FILL);
        trackPaint.setColor(0x2EFFFFFF);
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint);

        final float a = progress.set(targetProgress);
        if (a > 0f) {
            final boolean rtl = CatRtl.rtl();
            final float len = Math.max(trackH, (barRight - barLeft) * a);
            final float s = rtl ? barRight : barLeft;
            final float e = rtl ? barRight - len : barLeft + len;
            fillRect.set(Math.min(s, e), barTop, Math.max(s, e), barTop + trackH);

            progressPaint.setStyle(Paint.Style.FILL);
            progressPaint.setShader(null);
            progressPaint.setMaskFilter(barBloom);
            progressPaint.setColor(Theme.multAlpha(0xFFB44BFF, 0.65f));
            canvas.drawRoundRect(fillRect, trackH / 2f, trackH / 2f, progressPaint);
            progressPaint.setMaskFilter(null);

            barMatrix.setScale(e - s, 1f);
            barMatrix.postTranslate(s, 0f);
            barShader.setLocalMatrix(barMatrix);
            progressPaint.setShader(barShader);
            canvas.drawRoundRect(fillRect, trackH / 2f, trackH / 2f, progressPaint);
            progressPaint.setShader(null);

            // Bloom on the leading edge.
            progressPaint.setMaskFilter(capBloom);
            progressPaint.setColor(Theme.multAlpha(C_HOT, 0.60f));
            canvas.drawCircle(e, barTop + trackH / 2f, trackH * 0.95f, progressPaint);
            progressPaint.setMaskFilter(null);
            progressPaint.setColor(0xFFFFFFFF);
            canvas.drawCircle(e, barTop + trackH / 2f, trackH * 0.28f, progressPaint);
        }
    }
}