package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * An invite code drawn as one glowing tile per character.
 *
 * <p>The code is Latin characters and must read left-to-right even in the Persian
 * RTL UI, so the tiles are laid out from the left edge regardless of direction.
 */
public class CatCodeTilesView extends View {

    private static final int GOLD_PREFIX = 3;
    private static final float STAGGER = 0.28f;
    private static final float EACH = 0.75f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tileRect = new RectF();

    private String code = "";
    private float elapsed;
    private ValueAnimator animator;

    public CatCodeTilesView(Context context) {
        super(context);
        setWillNotDraw(false);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dpf2(22f));
        textPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        textPaint.setColor(0xFFFFFFFF);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dpf2(1.6f));

        // Latin invite codes always read LTR.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    public void setCode(String value) {
        code = value == null ? "" : value;
        if (animator != null) {
            animator.cancel();
        }
        final float total = EACH + Math.max(0, code.length() - 1) * STAGGER;
        animator = ValueAnimator.ofFloat(0f, total);
        animator.setDuration((long) (total * 1000f));
        animator.addUpdateListener(a -> {
            elapsed = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) {
            animator.cancel();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(84));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final int n = code.length();
        if (n == 0) {
            return;
        }

        final float tileW = dp(34);
        final float tileH = dp(46);
        final float gap = dp(6);
        final float corner = dpf2(10f);
        final float totalW = n * tileW + (n - 1) * gap;
        // Laid out from the left edge, not the start edge: the code is LTR.
        final float startX = (getWidth() - totalW) / 2f;
        final float top = (getHeight() - tileH) / 2f;

        for (int i = 0; i < n; i++) {
            final float appear = CatFx.clamp01((elapsed - i * STAGGER) / EACH);
            if (appear <= 0f) {
                continue;
            }

            final int accent = i < GOLD_PREFIX ? 0xFFE5A223 : 0xFFFF4FD8;
            final float left = startX + i * (tileW + gap);
            final float alpha = appear;

            tileRect.set(left, top, left + tileW, top + tileH);

            fillPaint.setColor(CatFx.alpha(0xFF1A0722, 0.85f * alpha));
            canvas.drawRoundRect(tileRect, corner, corner, fillPaint);

            fillPaint.setColor(CatFx.alpha(accent, 0.18f * alpha));
            canvas.drawRoundRect(tileRect, corner, corner, fillPaint);

            strokePaint.setColor(CatFx.alpha(accent, 0.9f * alpha));
            canvas.drawRoundRect(tileRect, corner, corner, strokePaint);

            textPaint.setAlpha(Math.round(255f * alpha));
            final float baseline = top + tileH / 2f
                    - (textPaint.descent() + textPaint.ascent()) / 2f;
            canvas.drawText(String.valueOf(code.charAt(i)),
                    left + tileW / 2f, baseline, textPaint);
        }
    }
}
