package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * Base for every list row on a Cat page: a glass panel inset inside its own
 * bounds so the freed margin holds the drop shadow, with children clipped to
 * the rim. It matches the hub's cards rather than the app's flat list rows, so
 * a pushed page reads as the same world as the tab it came from.
 */
public class CatGlassCell extends FrameLayout {

    /** Side margin outside the panel. */
    public static final int SIDE_DP = 14;
    /**
     * Gap above and below the panel. The list owns its spacing through these
     * gaps rather than a divider, which is how a settings-style list separates
     * its cards.
     */
    public static final int VGAP_DP = 3;
    /** Room under the panel (the monochrome surface draws no shadow). */
    public static final int DROP_DP = 0;

    protected final CatGlassPainter glass = new CatGlassPainter();
    private final AnimatedFloat press = new AnimatedFloat(this, 140, CubicBezierInterpolator.EASE_OUT);
    private float pressTarget;
    protected int accent = 0;
    private final int heightDp;

    /** heightDp includes the vertical gaps, so rows stack without extra spacing. */
    public CatGlassCell(Context context, int heightDp) {
        super(context);
        this.heightDp = heightDp;
        setWillNotDraw(false);
        setClickable(true);
    }

    public void setAccent(int a) {
        if (a == accent) return;
        accent = a;
        relayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(
                org.telegram.messenger.AndroidUtilities.dp(heightDp), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        relayout();
    }

    private void relayout() {
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) return;
        glass.layout(
                dpf2(SIDE_DP), dpf2(VGAP_DP),
                w - dpf2(SIDE_DP), h - dpf2(VGAP_DP + DROP_DP),
                dpf2(CatDims.R_ROW), accent, dpf2(DROP_DP));
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        pressTarget = pressed ? 1f : 0f;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        glass.draw(canvas, press.set(pressTarget));
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        canvas.save();
        canvas.clipPath(glass.getOutline());
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    /** Where content may start, measured from the view edge. */
    public static int contentEdgeDp() {
        return SIDE_DP + 14;
    }
}