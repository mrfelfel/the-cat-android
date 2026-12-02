package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * A price chart for one collectible.
 *
 * <p>Monochrome like the rest of The Cat: a white line over a fill that fades
 * to nothing, one hairline baseline and one dot on the latest price. No axes,
 * no legend, no gridlines — the shape is the information, and the numbers are
 * written beside it by the hosting page.
 *
 * <p>All paint and path objects are allocated once; a redraw allocates nothing.
 */
public class CatChartView extends View {

    private static final float PAD_TOP_DP = 10f;
    private static final float PAD_BOTTOM_DP = 18f;
    private static final float PAD_SIDE_DP = 2f;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baseline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path linePath = new Path();
    private final Path fillPath = new Path();

    private long[] values = new long[0];

    public CatChartView(Context context) {
        super(context);
        setWillNotDraw(false);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dpf2(2f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(CatColors.ink());

        fill.setStyle(Paint.Style.FILL);

        baseline.setStyle(Paint.Style.STROKE);
        baseline.setStrokeWidth(dpf2(1f));
        baseline.setColor(CatColors.hair());

        dot.setStyle(Paint.Style.FILL);
        dot.setColor(CatColors.ink());
        dotRing.setStyle(Paint.Style.FILL);
        dotRing.setColor(0x33000000);
    }

    public void setValues(long[] history) {
        values = history == null ? new long[0] : history;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(148));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        final float left = dpf2(PAD_SIDE_DP);
        final float right = w - dpf2(PAD_SIDE_DP);
        final float top = dpf2(PAD_TOP_DP);
        final float bottom = h - dpf2(PAD_BOTTOM_DP);

        // The baseline is what turns a floating line into a chart with a floor.
        canvas.drawLine(left, bottom, right, bottom, baseline);

        if (values.length < 2) {
            // A single point has no shape; say so with a flat line at that value
            // rather than an empty box.
            if (values.length == 1) {
                final float y = (top + bottom) / 2f;
                canvas.drawLine(left, y, right, y, line);
            }
            return;
        }

        long min = values[0];
        long max = values[0];
        for (long v : values) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        // A perfectly flat series would divide by zero and draw at y = NaN.
        final float range = Math.max(1f, max - min);
        final float stepX = (right - left) / (values.length - 1);

        linePath.reset();
        for (int i = 0; i < values.length; i++) {
            final float x = left + stepX * i;
            final float y = bottom - ((values[i] - min) / range) * (bottom - top);
            if (i == 0) {
                linePath.moveTo(x, y);
            } else {
                linePath.lineTo(x, y);
            }
        }

        // Fill under the line, fading downward.
        fillPath.set(linePath);
        fillPath.lineTo(right, bottom);
        fillPath.lineTo(left, bottom);
        fillPath.close();
        fill.setShader(new LinearGradient(0f, top, 0f, bottom,
                new int[]{CatFx.alpha(CatColors.ink(), 0.20f), CatFx.alpha(CatColors.ink(), 0f)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(fillPath, fill);
        fill.setShader(null);

        canvas.drawPath(linePath, line);

        // The latest price always gets a dot: it is the number the page shows.
        final float lastY = bottom - ((values[values.length - 1] - min) / range) * (bottom - top);
        canvas.drawCircle(right, lastY, dpf2(5.5f), dotRing);
        canvas.drawCircle(right, lastY, dpf2(3.2f), dot);
    }
}
