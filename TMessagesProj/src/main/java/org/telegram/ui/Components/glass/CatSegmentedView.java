package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * Sliding tab strip for the hub's category filters. Drawn rather than composed
 * so the thumb can ride a single animated position and the labels can cross-fade
 * with it. Fixed height; the width comes from the parent.
 */
public class CatSegmentedView extends View {

    public interface Listener {
        void onSelect(int index);
    }

    private final String[] labels;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hair = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF tb = new RectF();
    private final AnimatedFloat pos = new AnimatedFloat(this, 240, CubicBezierInterpolator.EASE_OUT_QUINT);

    private int selected;
    private Listener listener;

    public CatSegmentedView(Context c, String[] labels, int ignoredAccent) {
        super(c);
        this.labels = labels == null ? new String[0] : labels;
        track.setColor(0x00000000);
        // The strip is one hairline pill; the thumb is an empty white outline that
        // slides between the labels, matching the reference's segmented control.
        hair.setStyle(Paint.Style.STROKE);
        hair.setStrokeWidth(dpf2(1f));
        hair.setColor(CatColors.hair());
        thumb.setStyle(Paint.Style.FILL);
        thumb.setColor(CatColors.well());
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(dpf2(CatDims.SP_TITLE));
        text.setTypeface(CatUi.bold());
        pos.set(0f, true);
    }

    private final Paint thumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        thumbStroke.setStyle(Paint.Style.STROKE);
        thumbStroke.setStrokeWidth(dpf2(1f));
        thumbStroke.setColor(0xFFFFFFFF);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void select(int i, boolean animate) {
        if (labels.length == 0) return;
        selected = Math.max(0, Math.min(labels.length - 1, i));
        pos.set(selected, !animate);
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), dp(48));
    }

    private int visualIndex(int logical) {
        return CatRtl.rtl() ? labels.length - 1 - logical : logical;
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (labels.length == 0) return;
        final float l = dpf2(14);
        final float r = getWidth() - l;
        final float t = dpf2(7);
        final float b = getHeight() - dpf2(7);
        final float seg = (r - l) / labels.length;
        box.set(l, t, r, b);
        c.drawRoundRect(box, (b - t) / 2f, (b - t) / 2f, track);
        c.drawRoundRect(box, (b - t) / 2f, (b - t) / 2f, hair);

        final float p = pos.set(selected);
        final float vis = CatRtl.rtl() ? (labels.length - 1) - p : p;
        tb.set(l + seg * vis + dpf2(3), t + dpf2(3),
                l + seg * (vis + 1) - dpf2(3), b - dpf2(3));
        c.drawRoundRect(tb, tb.height() / 2f, tb.height() / 2f, thumb);
        c.drawRoundRect(tb, tb.height() / 2f, tb.height() / 2f, thumbStroke);

        final float base = (t + b) / 2f - (text.descent() + text.ascent()) / 2f;
        for (int i = 0; i < labels.length; i++) {
            final float near = 1f - Math.min(1f, Math.abs(p - i));
            // Selected label goes full white; the rest stay muted, as in the reference.
            text.setColor(CatFx.mix(CatColors.muted(), CatColors.ink(), near));
            c.drawText(labels[i], l + seg * (visualIndex(i) + 0.5f), base, text);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (labels.length == 0) return false;
        final int action = e.getAction();
        if (action == MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            final float l = dpf2(14);
            final float r = getWidth() - l;
            final int vis = (int) Math.max(0, Math.min(labels.length - 1,
                    (e.getX() - l) / ((r - l) / labels.length)));
            final int logical = CatRtl.rtl() ? labels.length - 1 - vis : vis;
            if (logical != selected) {
                select(logical, true);
                if (listener != null) {
                    listener.onSelect(logical);
                }
            }
            return true;
        }
        return super.onTouchEvent(e);
    }
}